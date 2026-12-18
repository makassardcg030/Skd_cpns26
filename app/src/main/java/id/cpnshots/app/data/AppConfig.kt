package id.cpnshots.app.data

import android.content.Context
import id.cpnshots.app.model.QuestionCategory
import org.json.JSONArray
import org.json.JSONObject

/** Konfigurasi per penyedia AI. Semua nilai dibaca dari assets/model_config.json (tanpa hardcode di kode). */
data class ProviderConfig(
    val id: String,
    val baseUrl: String,
    val preferOrder: List<String>,
    val exclude: List<String>,
    val deprioritize: List<String>,
    val maxCandidates: Int,
    val seedModels: List<String>,
    val headers: Map<String, String>,
    val parallel: Int,
    /** false = jangan ambil daftar model dari API, pakai seedModels saja (mis. Z.AI: hanya model Flash yang gratis). */
    val discover: Boolean,
    /** Model "ringan" (mis. "lite"): terakhir untuk pembuatan soal, pertama untuk verifikasi. */
    val light: List<String>,
    /** Field JSON tambahan pada body permintaan (mis. {"thinking":{"type":"disabled"}}). */
    val extraBody: String
)

data class AppConfig(
    val chunkSize: Int,
    val avoidCount: Int,
    val staggerMs: Long,
    val requestTimeoutSec: Int,
    val maxBackoffMs: Long,
    val maxRounds: Int,
    val temperature: Double,
    val tokensPerQuestion: Int,
    val maxOutputTokens: Int,
    val disableGeminiThinking: Boolean,
    val modelCacheHours: Long,
    val goneCooldownHours: Long,
    val busyCooldownMinutes: Long,
    val maxRetriesPerModel: Int,
    val backoffBaseMs: Long,
    val verifyTokensPerQuestion: Int,
    val verifyTkp: Boolean,
    val tkpMinScore: Int,
    /** Batas karakter acuan tempelan pengguna yang disisipkan ke prompt tiap potongan soal. */
    val referenceBudgetChars: Int,
    /** Opsi benar lebih panjang dari rata-rata pengecoh x kali ini -> soal dibuang (0 = nonaktif). */
    val maxKeyLengthRatio: Double,
    /** Batas porsi soal (per kategori AI) yang kuncinya satu-satunya opsi terpanjang; 0 = nonaktif. */
    val maxKeyLongestFraction: Double,
    /** Batas waktu total satu penyedia untuk satu panggilan (semua percobaan model) bila ada penyedia lain sebagai cadangan. */
    val providerBudgetSec: Int,
    /** Verifikasi: batas waktu total & batas baca per permintaan (jawabannya pendek, jadi tidak perlu lama). */
    val verifyBudgetSec: Int,
    /** Batas waktu TOTAL satu verifikasi (semua kandidat); lewat itu soal dibiarkan tak terverifikasi. */
    val verifyChainBudgetSec: Int,
    val verifyTimeoutSec: Int,
    /** Pemutus sirkuit: gagal beruntun sekian kali -> penyedia dijeda sekian menit. */
    val breakerThreshold: Int,
    val breakerCooldownMin: Int,
    /** Model dianggap tidak andal bila minimal sekian soal terhitung dan sekian persen cacat; lalu diabaikan. */
    val unreliableMinSamples: Int,
    val unreliableBadRatio: Double,
    val unreliableCooldownHours: Int,
    /** Verifikasi TKP: opsi TERBURUK menurut penjawab harus berskor <= ini (menangkap gradasi skor yang aneh). */
    val tkpMaxWorstScore: Int,
    /** Submateri TIU yang dibuat oleh KODE (kunci pasti benar), bukan AI. Kosongkan untuk memakai AI. */
    val localTiuSubtopics: List<String>,
    val providers: Map<String, ProviderConfig>
) {
    companion object {
        fun load(context: Context): AppConfig {
            val raw = context.assets.open("model_config.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parse(raw)
        }

        fun parse(raw: String): AppConfig {
            val root = JSONObject(raw)
            val pObj = root.getJSONObject("providers")
            val providers = mutableMapOf<String, ProviderConfig>()
            val keys = pObj.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val p = pObj.getJSONObject(id)
                val headersObj = p.optJSONObject("headers")
                val headers = mutableMapOf<String, String>()
                if (headersObj != null) {
                    val hk = headersObj.keys()
                    while (hk.hasNext()) {
                        val k = hk.next()
                        headers[k] = headersObj.getString(k)
                    }
                }
                providers[id] = ProviderConfig(
                    id = id,
                    baseUrl = p.getString("baseUrl").trimEnd('/'),
                    preferOrder = p.optJSONArray("preferOrder").toStringList(),
                    exclude = p.optJSONArray("exclude").toStringList(),
                    deprioritize = p.optJSONArray("deprioritize").toStringList(),
                    maxCandidates = p.optInt("maxCandidates", 5),
                    seedModels = p.optJSONArray("seedModels").toStringList(),
                    headers = headers,
                    parallel = p.optInt("parallel", 2).coerceIn(1, 6),
                    discover = p.optBoolean("discover", true),
                    light = p.optJSONArray("light")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                    extraBody = p.optJSONObject("extraBody")?.toString() ?: "{}"
                )
            }
            return AppConfig(
                chunkSize = root.optInt("chunkSize", 10).coerceIn(3, 20),
                avoidCount = root.optInt("avoidCount", 8),
                staggerMs = root.optLong("staggerMs", 400L),
                requestTimeoutSec = root.optInt("requestTimeoutSec", 100).coerceAtLeast(20),
                maxBackoffMs = root.optLong("maxBackoffMs", 20_000L),
                maxRounds = root.optInt("maxRounds", 4).coerceAtLeast(1),
                temperature = root.optDouble("temperature", 0.9),
                tokensPerQuestion = root.optInt("tokensPerQuestion", 600),
                maxOutputTokens = root.optInt("maxOutputTokens", 8192),
                disableGeminiThinking = root.optBoolean("disableGeminiThinking", true),
                modelCacheHours = root.optLong("modelCacheHours", 12L),
                goneCooldownHours = root.optLong("goneCooldownHours", 24L),
                busyCooldownMinutes = root.optLong("busyCooldownMinutes", 5L),
                maxRetriesPerModel = root.optInt("maxRetriesPerModel", 3).coerceAtLeast(1),
                backoffBaseMs = root.optLong("backoffBaseMs", 2000L),
                verifyTokensPerQuestion = root.optInt("verifyTokensPerQuestion", 160).coerceAtLeast(60),
                verifyTkp = root.optBoolean("verifyTkp", true),
                tkpMinScore = root.optInt("tkpMinScore", 4).coerceIn(1, 5),
                referenceBudgetChars = root.optInt("referenceBudgetChars", 1800).coerceIn(300, 6000),
                maxKeyLengthRatio = root.optDouble("maxKeyLengthRatio", 1.5).coerceIn(0.0, 5.0),
                maxKeyLongestFraction = root.optDouble("maxKeyLongestFraction", 0.3).coerceIn(0.0, 1.0),
                providerBudgetSec = root.optInt("providerBudgetSec", 90).coerceAtLeast(30),
                verifyBudgetSec = root.optInt("verifyBudgetSec", 45).coerceAtLeast(15),
                verifyChainBudgetSec = root.optInt("verifyChainBudgetSec", 75).coerceAtLeast(20),
                verifyTimeoutSec = root.optInt("verifyTimeoutSec", 35).coerceAtLeast(10),
                breakerThreshold = root.optInt("breakerThreshold", 2).coerceAtLeast(1),
                breakerCooldownMin = root.optInt("breakerCooldownMin", 8).coerceAtLeast(1),
                unreliableMinSamples = root.optInt("unreliableMinSamples", 12).coerceAtLeast(4),
                unreliableBadRatio = root.optDouble("unreliableBadRatio", 0.6).coerceIn(0.3, 1.0),
                unreliableCooldownHours = root.optInt("unreliableCooldownHours", 72).coerceAtLeast(1),
                tkpMaxWorstScore = root.optInt("tkpMaxWorstScore", 2).coerceIn(1, 4),
                localTiuSubtopics = root.optJSONArray("localTiuSubtopics")?.let { a -> (0 until a.length()).map { a.getString(it) } }
                    ?: LocalTiu.subtopics,
                providers = providers
            )
        }
    }
}

private fun JSONArray?.toStringList(): List<String> {
    val arr = this ?: return emptyList()
    return (0 until arr.length()).map { arr.getString(it) }
}

data class SubtopicQuota(val name: String, val count: Int, val ref: String = "")

/** Kisi-kisi soal (assets/syllabus.json): submateri + jumlah per kategori. */
class Syllabus(
    private val subtopics: Map<QuestionCategory, List<SubtopicQuota>>,
    private val rules: Map<QuestionCategory, String>
) {
    /** Daftar datar submateri sepanjang targetCount kategori (mis. TWK = 30 entri). */
    fun plan(category: QuestionCategory): List<String> {
        val flat = subtopics[category].orEmpty().flatMap { q -> List(q.count) { q.name } }.toMutableList()
        val fallback = flat.lastOrNull() ?: category.fullName
        while (flat.size < category.targetCount) flat.add(fallback)
        return flat.take(category.targetCount)
    }

    fun rule(category: QuestionCategory): String = rules[category].orEmpty()

    /** Target soal per submateri (urutan sesuai kisi-kisi): nama -> jumlah. */
    fun targets(category: QuestionCategory): LinkedHashMap<String, Int> {
        val m = LinkedHashMap<String, Int>()
        subtopics[category].orEmpty().forEach { m[it.name] = (m[it.name] ?: 0) + it.count }
        return m
    }

    /** Nama submateri resmi untuk tulisan AI (mis. "Profesionalisme:2" -> "Profesionalisme"), atau null. */
    fun canonical(category: QuestionCategory, raw: String): String? =
        SubtopicNames.canonical(raw, targets(category).keys)

    private val refByName: Map<String, String> =
        subtopics.values.flatten().filter { it.ref.isNotBlank() }.associate { it.name to it.ref }

    /** Acuan resmi ringkas untuk submateri yang dipakai potongan ini ("Nama = uraian; ..."). */
    fun refsFor(names: Collection<String>): String =
        names.mapNotNull { n -> refByName[n]?.let { "$n = $it" } }.joinToString("; ")

    companion object {
        fun load(context: Context): Syllabus {
            val raw = context.assets.open("syllabus.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parse(raw)
        }

        fun parse(raw: String): Syllabus {
            val root = JSONObject(raw)
            val subs = mutableMapOf<QuestionCategory, List<SubtopicQuota>>()
            val rules = mutableMapOf<QuestionCategory, String>()
            for (cat in QuestionCategory.entries) {
                val c = root.optJSONObject(cat.code) ?: continue
                rules[cat] = c.optString("rule", "")
                val arr = c.optJSONArray("subtopics")
                if (arr != null) {
                    subs[cat] = (0 until arr.length()).map {
                        val o = arr.getJSONObject(it)
                        SubtopicQuota(o.getString("name"), o.getInt("count"), o.optString("ref", ""))
                    }
                }
            }
            return Syllabus(subs, rules)
        }
    }
}
