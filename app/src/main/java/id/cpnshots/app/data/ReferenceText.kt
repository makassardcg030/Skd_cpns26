package id.cpnshots.app.data

import kotlin.math.ln

/**
 * Acuan tambahan yang ditempel pengguna (kisi-kisi / materi SKD).
 *
 * Teks tempelan bisa panjang, sedangkan kuota token gratis terbatas. Karena itu untuk setiap potongan soal
 * hanya paragraf yang PALING relevan dengan submateri potongan itu yang dikirim ke AI (dibatasi `budget` karakter).
 * Berkas ini murni Kotlin (tanpa Android) supaya mudah diuji.
 */
object ReferenceText {
    const val MAX_CHARS = 60_000
    private const val MAX_UNIT = 500
    private const val MIN_UNIT = 20

    private val stopWords = setOf(
        "dan", "yang", "untuk", "dengan", "dalam", "atau", "dari", "pada", "adalah", "terhadap",
        "perkembangan", "kemampuan", "tujuan", "mampu", "sesuai", "serta", "oleh", "agar", "bagi",
        "sebagai", "antar", "secara", "yaitu", "dapat", "tidak", "melalui", "guna", "bahwa", "soal", "materi"
    )
    private val tagLike = Regex("(?i)</?\\s*acuan\\s*>")
    private val splitWords = Regex("[^\\p{L}\\p{N}]+")

    /** Bersihkan tempelan: buang karakter kontrol & tag pembatas, rapikan spasi/baris, batasi panjang. */
    fun sanitize(raw: String): String {
        var s = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ')
        s = s.filter { it == '\n' || !it.isISOControl() }
        s = tagLike.replace(s, "")
        s = s.replace(Regex("[ \\u00A0]{2,}"), " ")
        s = s.replace(Regex(" *\\n *"), "\n")
        s = s.replace(Regex("\\n{3,}"), "\n\n")
        return s.trim().take(MAX_CHARS)
    }

    /** Pecah teks menjadi unit pendek (paragraf / kalimat) agar bisa dipilih satu per satu. */
    internal fun units(text: String): List<String> {
        val out = mutableListOf<String>()
        for (para in text.split(Regex("\\n\\s*\\n"))) {
            val p = para.trim()
            if (p.isEmpty()) continue
            if (p.length <= MAX_UNIT) {
                if (p.length >= MIN_UNIT) out.add(p.replace('\n', ' ')) // abaikan potongan sangat pendek (nama, nomor halaman)
                continue
            }
            val sentences = p.split(Regex("(?<=[.;:!?])\\s+|\\n")).map { it.trim() }.filter { it.isNotEmpty() }
            val sb = StringBuilder()
            for (sent in sentences) {
                if (sent.length > MAX_UNIT) {
                    if (sb.isNotEmpty()) { out.add(sb.toString()); sb.clear() }
                    sent.chunked(MAX_UNIT).forEach { out.add(it) }
                } else if (sb.length + sent.length + 1 > MAX_UNIT) {
                    if (sb.isNotEmpty()) out.add(sb.toString())
                    sb.clear(); sb.append(sent)
                } else {
                    if (sb.isNotEmpty()) sb.append(' ')
                    sb.append(sent)
                }
            }
            if (sb.isNotEmpty()) out.add(sb.toString())
        }
        return out
    }

    private fun tokens(s: String): List<String> =
        s.lowercase().split(splitWords).filter { it.length >= 4 && it !in stopWords }

    /**
     * Ambil paragraf yang paling relevan dengan [subtopics] (nama submateri) dan [refs] (uraian resmi singkatnya).
     * Kata yang jarang muncul di teks diberi bobot lebih besar daripada kata umum seperti "negara".
     * Hasil diurutkan sesuai urutan asli di teks dan tidak melebihi [budget] karakter. Kosong bila tak ada yang cocok.
     */
    fun select(text: String, subtopics: Collection<String>, refs: String, budget: Int): String {
        if (text.isBlank() || budget <= 0) return ""
        val units = units(text)
        if (units.isEmpty()) return ""
        val lowers = units.map { it.lowercase() }

        val strong = subtopics.flatMap { tokens(it) }.toSet()
        val weak = tokens(refs).filter { it.length >= 6 }.toSet() - strong
        val phrases = subtopics.map { it.lowercase().trim() }.filter { it.length >= 4 }

        // Kata yang muncul di >20% paragraf (mis. "negara" pada dokumen kenegaraan) tidak membedakan apa pun: diabaikan.
        val maxDf = maxOf(3, units.size / 5)
        val weights = HashMap<String, Double>()
        for (t in strong + weak) {
            val df = lowers.count { it.contains(t) }
            if (df in 1..maxDf) weights[t] = ln(1.0 + units.size.toDouble() / df) * (if (t in strong) 3.0 else 1.0)
        }
        if (weights.isEmpty() && phrases.none { p -> lowers.any { it.contains(p) } }) return ""

        val scored = units.indices.map { i ->
            var score = weights.entries.sumOf { (t, w) -> if (lowers[i].contains(t)) w else 0.0 }
            score += phrases.count { lowers[i].contains(it) } * 4.0
            i to score
        }.filter { it.second > 0.0 }
            .sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })

        val chosen = mutableListOf<Int>()
        var used = 0
        for ((i, _) in scored) {
            val len = units[i].length + 1
            if (used + len > budget) continue
            chosen.add(i); used += len
        }
        return chosen.sorted().joinToString("\n") { units[it] }
    }
}
