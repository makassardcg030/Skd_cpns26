package id.cpnshots.app.data

import id.cpnshots.app.model.AiProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** [fatal] = masalah yang tidak akan hilang dengan mencoba lagi (API Key salah, tanpa internet). */
class AiException(
    message: String,
    val fatal: Boolean = false,
    /** true = kuota/saldo gratis penyedia ini habis; penyedia diistirahatkan dari rotasi sampai sesi selesai. */
    val quota: Boolean = false
) : Exception(message)

data class AiResult(val text: String, val model: String)

/**
 * Klien AI tunggal untuk Gemini / Groq / OpenRouter / Mistral / Z.AI / NVIDIA:
 * - model dipilih otomatis oleh [ModelResolver]
 * - 503/429/5xx: retry singkat dengan exponential backoff + jitter, lalu cepat pindah model
 * - timeout permintaan: model dianggap lambat dan langsung dilewati (tidak diulang)
 * - 404 (model dihapus): model diblokir, lanjut ke model berikutnya
 * - 401/403: berhenti dengan pesan jelas
 * - aman dipakai paralel dan bisa dibatalkan seketika (tombol Jeda)
 */
class AiClient(
    private val config: AppConfig,
    private val resolver: ModelResolver
) {
    private enum class Kind { BUSY, GONE, QUOTA, OTHER }

    private sealed class Attempt {
        data class Ok(val text: String) : Attempt()
        data class Fatal(val message: String) : Attempt()
        data class Skip(val kind: Kind) : Attempt()
    }

    // 0 = thinkingBudget 0, 1 = thinkingLevel minimal, 2 = tanpa pengaturan thinking
    private val thinkingMode = ConcurrentHashMap<String, Int>()
    private val jsonModeRejected = ConcurrentHashMap.newKeySet<String>()

    suspend fun generate(
        provider: AiProvider,
        apiKey: String,
        system: String,
        prompt: String,
        maxTokens: Int,
        excludeModel: String? = null,
        onModel: (String) -> Unit = {},
        /**
         * false = ada penyedia lain sebagai cadangan: jangan menunggu lama saat kena batas laju / server sibuk,
         * tandai model sibuk dan segera menyerah supaya penyedia lain mengambil alih.
         */
        patient: Boolean = true,
        /** > 0 = batas waktu total (detik) untuk semua percobaan model pada penyedia ini. */
        budgetSec: Int = 0,
        /** > 0 = batas baca per permintaan (detik), tidak melebihi requestTimeoutSec. */
        timeoutSec: Int = 0,
        /** true = panggilan verifikasi: pilih model ringan lebih dulu. */
        lightweight: Boolean = false,
        onStatus: (String) -> Unit
    ): AiResult {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            throw AiException("API Key ${provider.displayName} belum diisi. Ketuk ikon kunci untuk mengaturnya.", true)
        }

        var sawBusy = false
        var sawQuota = false
        var sawGone = false
        val startedNs = System.nanoTime()
        fun overBudget() = budgetSec > 0 && (System.nanoTime() - startedNs) / 1_000_000_000L >= budgetSec
        // Batas baca satu percobaan tidak boleh melebihi sisa anggaran waktu (agar total panggilan ~ budgetSec, bukan budgetSec + timeout).
        fun effectiveTimeout(): Int {
            if (budgetSec <= 0) return timeoutSec
            val remaining = (budgetSec - ((System.nanoTime() - startedNs) / 1_000_000_000L).toInt()).coerceAtLeast(5)
            return if (timeoutSec > 0) minOf(timeoutSec, remaining) else remaining
        }

        for (round in 0 until 2) {
            if (overBudget()) { sawBusy = true; break }
            val all = resolver.candidates(provider, key, forceRefresh = round > 0, lightweight = lightweight)
            // Untuk verifikasi: utamakan model BERBEDA dari pembuat soal (lebih independen).
            val candidates = if (excludeModel != null) {
                all.filter { it != excludeModel } + all.filter { it == excludeModel }
            } else {
                all
            }
            if (candidates.isEmpty()) {
                sawGone = true
                continue
            }
            for (model in candidates) {
                currentCoroutineContext().ensureActive()
                if (overBudget()) { sawBusy = true; break }
                onModel(model)
                onStatus("Memakai $model")
                when (val r = tryModel(provider, key, model, system, prompt, maxTokens, patient, effectiveTimeout(), onStatus)) {
                    is Attempt.Ok -> {
                        resolver.markGood(provider, model, lightweight)
                        return AiResult(r.text, model)
                    }
                    is Attempt.Fatal -> throw AiException(r.message, true)
                    is Attempt.Skip -> when (r.kind) {
                        Kind.BUSY -> sawBusy = true
                        Kind.QUOTA -> sawQuota = true
                        Kind.GONE -> sawGone = true
                        Kind.OTHER -> {}
                    }
                }
            }
        }

        val name = provider.displayName
        throw AiException(
            quota = sawQuota && !sawBusy,
            message = when {
                sawBusy -> "Server $name sedang sibuk atau lambat. Progres sudah tersimpan, tekan Lanjutkan beberapa menit lagi."
                sawQuota -> "Kuota $name habis untuk saat ini. Progres tersimpan; coba lagi nanti atau ganti penyedia AI lewat ikon kunci."
                sawGone -> "Tidak ada model $name yang tersedia untuk API Key ini. Coba ganti penyedia AI lewat ikon kunci."
                else -> "Gagal menghubungi $name. Periksa koneksi internet lalu coba lagi."
            }
        )
    }

    private suspend fun tryModel(
        provider: AiProvider,
        key: String,
        model: String,
        system: String,
        prompt: String,
        maxTokens: Int,
        patient: Boolean,
        timeoutSec: Int,
        onStatus: (String) -> Unit
    ): Attempt {
        var attempt = 0
        var useJsonMode = provider != AiProvider.GEMINI && model !in jsonModeRejected

        while (attempt < config.maxRetriesPerModel) {
            currentCoroutineContext().ensureActive()

            val mode = if (provider == AiProvider.GEMINI && config.disableGeminiThinking) {
                thinkingMode[model] ?: 0
            } else {
                2
            }

            val res: HttpResult? = try {
                send(provider, key, model, system, prompt, maxTokens, mode, useJsonMode, timeoutSec)
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnknownHostException) {
                return Attempt.Fatal("Tidak ada koneksi internet. Progres tersimpan, sambungkan internet lalu tekan Lanjutkan.")
            } catch (e: SocketTimeoutException) {
                // Model terlalu lambat: jangan diulang, langsung pindah model.
                resolver.markBusy(provider, model)
                onStatus("$model terlalu lambat (>${config.requestTimeoutSec} dtk), pindah model...")
                return Attempt.Skip(Kind.BUSY)
            } catch (e: IOException) {
                null // koneksi putus: perlakukan sebagai gangguan sementara
            }

            if (res == null) {
                attempt++
                backoff(attempt, null, null, onStatus, "Koneksi terputus")
                continue
            }

            val body = res.body
            val low = body.lowercase()
            val code = res.code

            if (code in 200..299) {
                val text = extractText(provider, body)
                if (text.isNotBlank()) return Attempt.Ok(text)
                attempt++
                backoff(attempt, null, null, onStatus, "Respons kosong")
                continue
            }

            when (code) {
                400 -> {
                    if (provider == AiProvider.GEMINI && mode < 2 && low.contains("thinking")) {
                        thinkingMode[model] = mode + 1
                        continue
                    }
                    if (provider != AiProvider.GEMINI && useJsonMode &&
                        listOf("response_format", "json", "extra inputs", "not permitted", "unsupported", "unrecognized")
                            .any { low.contains(it) }
                    ) {
                        useJsonMode = false
                        jsonModeRejected.add(model)
                        continue
                    }
                    if (low.contains("api key not valid") || low.contains("api_key_invalid")) {
                        return Attempt.Fatal("API Key ${provider.displayName} tidak valid. Periksa kembali lewat ikon kunci.")
                    }
                    resolver.markBusy(provider, model)
                    return Attempt.Skip(Kind.OTHER)
                }
                401 -> return Attempt.Fatal("API Key ${provider.displayName} ditolak (401). Periksa kembali lewat ikon kunci.")
                402 -> { // saldo/kredit habis
                    resolver.markBusy(provider, model)
                    return Attempt.Skip(Kind.QUOTA)
                }
                403 -> {
                    if (provider == AiProvider.OPENROUTER || provider == AiProvider.NVIDIA) {
                        resolver.markBusy(provider, model)
                        return Attempt.Skip(Kind.OTHER)
                    }
                    return Attempt.Fatal("Akses ke ${provider.displayName} ditolak (403). Periksa API Key atau wilayah akun Anda.")
                }
                404 -> {
                    resolver.markGone(provider, model)
                    return Attempt.Skip(Kind.GONE)
                }
                429 -> {
                    if (listOf(
                            "perday", "per day", "per-day", "daily",
                            "insufficient balance", "no resource package", "insufficient credit", "out of credit"
                        ).any { low.contains(it) }
                    ) {
                        resolver.markBusy(provider, model)
                        return Attempt.Skip(Kind.QUOTA)
                    }
                    if (!patient) { // ada penyedia lain: jangan menunggu, serahkan ke mereka
                        resolver.markBusy(provider, model)
                        onStatus("Batas permintaan ($model), pindah penyedia...")
                        return Attempt.Skip(Kind.BUSY)
                    }
                    attempt++
                    backoff(attempt, res.retryAfterSec, body, onStatus, "Batas permintaan ($model)")
                }
                408, 500, 502, 503, 504 -> {
                    if (!patient) {
                        resolver.markBusy(provider, model)
                        onStatus("Server sibuk $code ($model), pindah penyedia...")
                        return Attempt.Skip(Kind.BUSY)
                    }
                    attempt++
                    backoff(attempt, res.retryAfterSec, body, onStatus, "Server sibuk $code ($model)")
                }
                else -> {
                    resolver.markBusy(provider, model)
                    return Attempt.Skip(Kind.OTHER)
                }
            }
        }

        resolver.markBusy(provider, model)
        return Attempt.Skip(Kind.BUSY)
    }

    private suspend fun backoff(
        attempt: Int,
        retryAfterSec: Long?,
        body: String?,
        onStatus: (String) -> Unit,
        reason: String
    ) {
        if (attempt >= config.maxRetriesPerModel) return
        var waitMs = config.backoffBaseMs * (1L shl (attempt - 1)) + Random.nextLong(0, 500)
        val hintedSec = retryAfterSec ?: body?.let { parseRetryDelaySec(it) }
        if (hintedSec != null) waitMs = maxOf(waitMs, hintedSec * 1000L)
        waitMs = waitMs.coerceAtMost(config.maxBackoffMs)
        onStatus("$reason. Coba lagi dalam ${(waitMs + 999) / 1000} dtk...")
        delay(waitMs)
    }

    private fun parseRetryDelaySec(body: String): Long? {
        val m = Regex("\"retryDelay\"\\s*:\\s*\"(\\d+)").find(body) ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    // ---------- Request / response per penyedia ----------

    private suspend fun send(
        provider: AiProvider,
        key: String,
        model: String,
        system: String,
        prompt: String,
        maxTokens: Int,
        thinkingMode: Int,
        jsonMode: Boolean,
        timeoutSec: Int
    ): HttpResult {
        val pc = config.providers.getValue(provider.id)
        val timeoutMs = (if (timeoutSec > 0) minOf(timeoutSec, config.requestTimeoutSec) else config.requestTimeoutSec) * 1000
        return if (provider == AiProvider.GEMINI) {
            val body = JSONObject().apply {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    )
                )
                put("generationConfig", JSONObject().apply {
                    put("temperature", config.temperature)
                    put("maxOutputTokens", maxTokens)
                    put("responseMimeType", "application/json")
                    when (thinkingMode) {
                        0 -> put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                        1 -> put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
                    }
                })
            }
            Http.request(
                "POST",
                "${pc.baseUrl}/models/$model:generateContent",
                mapOf("x-goog-api-key" to key) + pc.headers,
                body.toString(),
                readTimeoutMs = timeoutMs
            )
        } else {
            val body = JSONObject().apply {
                put("model", model)
                put("temperature", config.temperature)
                put("max_tokens", maxTokens)
                if (jsonMode) put("response_format", JSONObject().put("type", "json_object"))
                if (pc.extraBody != "{}") {
                    val extra = JSONObject(pc.extraBody)
                    val ek = extra.keys()
                    while (ek.hasNext()) { val k = ek.next(); put(k, extra.get(k)) }
                }
                put(
                    "messages",
                    JSONArray()
                        .put(JSONObject().put("role", "system").put("content", system))
                        .put(JSONObject().put("role", "user").put("content", prompt))
                )
            }
            Http.request(
                "POST",
                "${pc.baseUrl}/chat/completions",
                mapOf("Authorization" to "Bearer $key") + pc.headers,
                body.toString(),
                readTimeoutMs = timeoutMs
            )
        }
    }

    private fun extractText(provider: AiProvider, raw: String): String {
        return try {
            val root = JSONObject(raw)
            if (provider == AiProvider.GEMINI) {
                val parts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    if (p.optBoolean("thought", false)) continue
                    if (p.has("text") && !p.isNull("text")) sb.append(p.getString("text"))
                }
                sb.toString()
            } else {
                val msg = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return ""
                // Beberapa model penalar (DeepSeek-R1, dll) menyisipkan <think>...</think> di dalam content.
                if (msg.isNull("content")) "" else msg.optString("content", "")
                    .replace(Regex("(?s)<think>.*?</think>"), "")
                    .replace(Regex("(?s)^.*?</think>"), "")
            }
        } catch (_: Exception) {
            ""
        }
    }
}
