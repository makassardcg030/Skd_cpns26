package id.cpnshots.app.data

import id.cpnshots.app.model.AiProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.UnknownHostException
import kotlin.random.Random

class AiException(message: String) : Exception(message)

data class AiResult(val text: String, val model: String)

/**
 * Klien AI tunggal untuk Gemini / Groq / OpenRouter:
 * - model dipilih otomatis oleh [ModelResolver]
 * - 503/429/5xx: retry dengan exponential backoff + jitter (menghormati Retry-After / retryDelay)
 * - 404 (model dihapus): model diblokir, lanjut ke model berikutnya
 * - 401/403: berhenti dengan pesan jelas
 * - bisa dibatalkan seketika (tombol Jeda)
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

    private val thinkingRejected = HashSet<String>()
    private val jsonModeRejected = HashSet<String>()

    suspend fun generate(
        provider: AiProvider,
        apiKey: String,
        system: String,
        prompt: String,
        maxTokens: Int,
        onStatus: (String) -> Unit
    ): AiResult {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            throw AiException("API Key ${provider.displayName} belum diisi. Ketuk ikon kunci untuk mengaturnya.")
        }

        var sawBusy = false
        var sawQuota = false
        var sawGone = false

        for (round in 0 until 2) {
            val candidates = resolver.candidates(provider, key, forceRefresh = round > 0)
            if (candidates.isEmpty()) {
                sawGone = true
                continue
            }
            for (model in candidates) {
                currentCoroutineContext().ensureActive()
                onStatus("${provider.displayName}: memakai $model")
                when (val r = tryModel(provider, key, model, system, prompt, maxTokens, onStatus)) {
                    is Attempt.Ok -> {
                        resolver.markGood(provider, model)
                        return AiResult(r.text, model)
                    }
                    is Attempt.Fatal -> throw AiException(r.message)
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
            when {
                sawBusy -> "Server $name sedang sibuk (permintaan tinggi). Progres sudah tersimpan, tekan Lanjutkan beberapa menit lagi."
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
        onStatus: (String) -> Unit
    ): Attempt {
        var attempt = 0
        var useThinkingCfg = provider == AiProvider.GEMINI && config.disableGeminiThinking && model !in thinkingRejected
        var useJsonMode = provider != AiProvider.GEMINI && model !in jsonModeRejected

        while (attempt < config.maxRetriesPerModel) {
            currentCoroutineContext().ensureActive()

            val res: HttpResult? = try {
                send(provider, key, model, system, prompt, maxTokens, useThinkingCfg, useJsonMode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnknownHostException) {
                return Attempt.Fatal("Tidak ada koneksi internet. Progres tersimpan, sambungkan internet lalu tekan Lanjutkan.")
            } catch (e: IOException) {
                null // timeout / koneksi putus: perlakukan sebagai gangguan sementara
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
                    if (provider == AiProvider.GEMINI && useThinkingCfg && low.contains("thinking")) {
                        useThinkingCfg = false
                        thinkingRejected.add(model)
                        continue
                    }
                    if (provider != AiProvider.GEMINI && useJsonMode &&
                        (low.contains("response_format") || low.contains("json"))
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
                403 -> {
                    if (provider == AiProvider.OPENROUTER) {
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
                    if (low.contains("perday") || low.contains("per day") || low.contains("daily")) {
                        resolver.markBusy(provider, model)
                        return Attempt.Skip(Kind.QUOTA)
                    }
                    attempt++
                    backoff(attempt, res.retryAfterSec, body, onStatus, "Batas permintaan tercapai")
                }
                408, 500, 502, 503, 504 -> {
                    attempt++
                    backoff(attempt, res.retryAfterSec, body, onStatus, "Server sibuk ($code)")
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
        waitMs = waitMs.coerceAtMost(60_000L)
        onStatus("$reason. Mencoba lagi dalam ${(waitMs + 999) / 1000} dtk (percobaan $attempt/${config.maxRetriesPerModel})...")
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
        thinkingCfg: Boolean,
        jsonMode: Boolean
    ): HttpResult {
        val pc = config.providers.getValue(provider.id)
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
                    if (thinkingCfg) put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                })
            }
            Http.request(
                "POST",
                "${pc.baseUrl}/models/$model:generateContent",
                mapOf("x-goog-api-key" to key) + pc.headers,
                body.toString()
            )
        } else {
            val body = JSONObject().apply {
                put("model", model)
                put("temperature", config.temperature)
                put("max_tokens", maxTokens)
                if (jsonMode) put("response_format", JSONObject().put("type", "json_object"))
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
                body.toString()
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
                if (msg.isNull("content")) "" else msg.optString("content", "")
            }
        } catch (_: Exception) {
            ""
        }
    }
}
