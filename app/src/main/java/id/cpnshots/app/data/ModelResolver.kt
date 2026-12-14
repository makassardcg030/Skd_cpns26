package id.cpnshots.app.data

import android.content.SharedPreferences
import id.cpnshots.app.model.AiProvider
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/**
 * Memilih model otomatis TANPA hardcode:
 * 1. Ambil daftar model yang benar-benar tersedia dari API penyedia (di-cache beberapa jam).
 * 2. Saring + urutkan memakai aturan di assets/model_config.json.
 * 3. Model yang terbukti hilang (404) diblokir 24 jam; model yang sibuk (503) dilewati sementara.
 * 4. Model terakhir yang berhasil dicoba lebih dulu.
 * Jika daftar tidak bisa diambil, dipakai cache lama lalu seedModels dari config.
 */
class ModelResolver(
    private val prefs: SharedPreferences,
    private val config: AppConfig
) {
    private val busyUntil = HashMap<String, Long>()

    /** Dipanggil di awal setiap sesi pembuatan: model yang tadinya sibuk boleh dicoba lagi. */
    fun beginSession() {
        busyUntil.clear()
    }

    suspend fun candidates(provider: AiProvider, apiKey: String, forceRefresh: Boolean = false): List<String> {
        val pc = config.providers[provider.id] ?: return emptyList()
        val cached = if (forceRefresh || !pc.discover) null else readCache(provider, allowStale = false)
        val ranked: List<String> = cached ?: fetchOrFallback(provider, pc, apiKey)

        val good = prefs.getString("good_${provider.id}", null)
        val ordered = if (good != null && good in ranked) listOf(good) + ranked.filter { it != good } else ranked
        return ordered.filter { !isUnavailable(provider, it) }.take(pc.maxCandidates)
    }

    fun markGood(provider: AiProvider, model: String) {
        prefs.edit().putString("good_${provider.id}", model).apply()
    }

    /** Model tidak ada / tidak boleh dipakai akun ini (404): blokir lama. */
    fun markGone(provider: AiProvider, model: String, hours: Long = config.goneCooldownHours) {
        val o = goneMap(provider)
        o.put(model, now() + hours * 3_600_000L)
        prefs.edit().putString("gone_${provider.id}", o.toString()).apply()
    }

    // ---------- Kecepatan & mutu (dipelajari dari pemakaian nyata, disimpan lintas sesi) ----------

    /** Detik per soal (rata-rata bergerak) sebuah penyedia, atau null bila belum pernah diukur. */
    fun speedOf(provider: AiProvider): Double? = prefs.getString("speed_${provider.id}", null)?.toDoubleOrNull()

    fun recordSpeed(provider: AiProvider, secPerQuestion: Double) {
        if (secPerQuestion.isNaN() || secPerQuestion <= 0.0) return
        val old = speedOf(provider)
        val v = if (old == null) secPerQuestion else 0.6 * old + 0.4 * secPerQuestion
        prefs.edit().putString("speed_${provider.id}", v.toString()).apply()
    }

    /**
     * Catat berapa soal layak ([good]) dan cacat ([bad]) dari sebuah model. Mengembalikan true bila model baru saja
     * dinyatakan konsisten tidak andal dan diblokir [AppConfig.unreliableCooldownHours] jam.
     */
    fun recordQuality(provider: AiProvider, model: String, good: Int, bad: Int): Boolean {
        if (good == 0 && bad == 0) return false
        val all = try { JSONObject(prefs.getString("quality", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        val key = "${provider.id}|$model"
        val old = all.optJSONArray(key)
        val (g, b) = QualityTracker.update(old?.optInt(0) ?: 0, old?.optInt(1) ?: 0, good, bad)
        val blocked = QualityTracker.unreliable(g, b, config.unreliableMinSamples, config.unreliableBadRatio)
        if (blocked) {
            all.remove(key)
            markGone(provider, model, config.unreliableCooldownHours.toLong())
        } else {
            all.put(key, JSONArray().put(g).put(b))
        }
        prefs.edit().putString("quality", all.toString()).apply()
        return blocked
    }

    /** Model sibuk / error sementara (503, kuota harian): lewati selama sesi ini. */
    fun markBusy(provider: AiProvider, model: String) {
        busyUntil["${provider.id}|$model"] = now() + config.busyCooldownMinutes * 60_000L
    }

    private fun isUnavailable(provider: AiProvider, model: String): Boolean {
        val busy = busyUntil["${provider.id}|$model"] ?: 0L
        if (busy > now()) return true
        return goneMap(provider).optLong(model, 0L) > now()
    }

    private fun goneMap(provider: AiProvider): JSONObject {
        return try {
            JSONObject(prefs.getString("gone_${provider.id}", "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
    }

    private suspend fun fetchOrFallback(provider: AiProvider, pc: ProviderConfig, apiKey: String): List<String> {
        if (!pc.discover) return pc.seedModels
        val discovered: List<String>? = try {
            rank(discover(provider, pc, apiKey), pc).takeIf { it.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (discovered != null) {
            writeCache(provider, discovered)
            return discovered
        }
        return readCache(provider, allowStale = true) ?: pc.seedModels
    }

    // ---------- Discovery ----------

    private suspend fun discover(provider: AiProvider, pc: ProviderConfig, apiKey: String): List<String> {
        val key = apiKey.trim()
        val ids = when (provider) {
            AiProvider.GEMINI -> discoverGemini(pc, key)
            AiProvider.OPENROUTER -> discoverOpenAi(pc, key, freeOnly = true)
            AiProvider.GROQ, AiProvider.MISTRAL, AiProvider.NVIDIA -> discoverOpenAi(pc, key, freeOnly = false)
            AiProvider.ZAI -> pc.seedModels // tanpa discovery: model berbayar bisa terdaftar dan menimbulkan biaya
        }
        return ids.filter { id ->
            val low = id.lowercase()
            pc.exclude.none { low.contains(it.lowercase()) }
        }
    }

    private suspend fun discoverGemini(pc: ProviderConfig, apiKey: String): List<String> {
        val out = mutableListOf<String>()
        var token: String? = null
        for (page in 0 until 3) {
            val url = pc.baseUrl + "/models?pageSize=200" + (token?.let { "&pageToken=$it" } ?: "")
            val res = Http.request("GET", url, mapOf("x-goog-api-key" to apiKey) + pc.headers, readTimeoutMs = 30_000)
            if (res.code !in 200..299) throw IllegalStateException("list models ${res.code}")
            val obj = JSONObject(res.body)
            val arr = obj.optJSONArray("models")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val name = m.optString("name").removePrefix("models/")
                    val methods = m.optJSONArray("supportedGenerationMethods")
                    val canGenerate = methods == null ||
                        (0 until methods.length()).any { methods.getString(it) == "generateContent" }
                    if (canGenerate && name.startsWith("gemini")) out.add(name)
                }
            }
            token = obj.optString("nextPageToken").ifBlank { null }
            if (token == null) break
        }
        return out
    }

    private suspend fun discoverOpenAi(pc: ProviderConfig, apiKey: String, freeOnly: Boolean): List<String> {
        val headers = mapOf("Authorization" to "Bearer $apiKey") + pc.headers
        val res = Http.request("GET", pc.baseUrl + "/models", headers, readTimeoutMs = 30_000)
        if (res.code !in 200..299) throw IllegalStateException("list models ${res.code}")
        val data = JSONObject(res.body).optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until data.length()) {
            val m = data.getJSONObject(i)
            val id = m.optString("id")
            if (id.isBlank()) continue
            if (m.has("active") && !m.optBoolean("active", true)) continue
            if (freeOnly && !id.endsWith(":free")) continue
            // Mistral: lewati model yang bukan untuk chat completion (embedding, OCR, moderasi, dll).
            val caps = m.optJSONObject("capabilities")
            if (caps != null && caps.has("completion_chat") && !caps.optBoolean("completion_chat", true)) continue
            val ctx = m.optInt("context_length", 0)
            if (ctx in 1..15_999) continue
            val outputs = m.optJSONObject("architecture")?.optJSONArray("output_modalities")
            if (outputs != null && (0 until outputs.length()).none { outputs.getString(it) == "text" }) continue
            out.add(id)
        }
        return out
    }

    // ---------- Ranking ----------

    private fun rank(ids: List<String>, pc: ProviderConfig): List<String> {
        return ids.distinct().sortedWith(
            compareBy<String>(
                { id -> if (pc.deprioritize.any { id.lowercase().contains(it.lowercase()) }) 1 else 0 },
                { id -> preferIndex(id, pc) },
                { id -> -version(id) },
                { id -> id }
            )
        )
    }

    private fun preferIndex(id: String, pc: ProviderConfig): Int {
        val low = id.lowercase()
        val idx = pc.preferOrder.indexOfFirst { low.contains(it.lowercase()) }
        return if (idx >= 0) idx else pc.preferOrder.size
    }

    private fun version(id: String): Double {
        val name = id.substringAfterLast('/')
        return Regex("(\\d+(?:\\.\\d+)?)").find(name)?.value?.toDoubleOrNull() ?: 0.0
    }

    // ---------- Cache ----------

    private fun readCache(provider: AiProvider, allowStale: Boolean): List<String>? {
        val raw = prefs.getString("cache_${provider.id}", null) ?: return null
        return try {
            val o = JSONObject(raw)
            val age = now() - o.getLong("t")
            if (!allowStale && age > config.modelCacheHours * 3_600_000L) return null
            val arr = o.getJSONArray("m")
            (0 until arr.length()).map { arr.getString(it) }.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeCache(provider: AiProvider, models: List<String>) {
        val o = JSONObject().put("t", now()).put("m", JSONArray(models))
        prefs.edit().putString("cache_${provider.id}", o.toString()).apply()
    }

    private fun now() = System.currentTimeMillis()
}
