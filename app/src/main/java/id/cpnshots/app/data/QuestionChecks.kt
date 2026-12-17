package id.cpnshots.app.data

import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import kotlin.math.sqrt

/**
 * Pemeriksa otomatis (murni Kotlin) yang membuang soal AI yang JELAS cacat sebelum disimpan.
 * Ini jaring pengaman murah; kebenaran kunci tetap diuji oleh verifikator AI (dan generator lokal untuk TIU).
 */
object QuestionChecks {
    private val admission = Regex(
        "(?i)\\b(terdekat|paling mendekati|mendekati opsi|seharusnya|jawaban yang benar adalah|" +
            "tidak ada opsi|tidak tersedia|koreksi|ralat|sebenarnya)\\b"
    )
    private val genericExplanation = Regex("(?i)(jawaban|opsi)( yang)?( paling)?( benar| tepat)?( adalah)?( jawaban| opsi)? ?\\(?[A-E]\\)?\\.?")
    // Opsi TKP yang diawali kata pasif/negatif tidak boleh berskor 4-5 ("Menyalahkan...", "Mengabaikan keamanan...").
    // "Mengabaikan permintaan/provokasi/tekanan..." dikecualikan karena bisa jadi sikap yang benar.
    private val passiveStart = Regex(
        "(?i)^(menyalahkan|membiarkan|memalsukan|berbohong|menyembunyikan|mendiamkan|menghindari|mengeluh|mengeluhkan|" +
            "mengabaikan(?!\\s+(permintaan|provokasi|ajakan|tekanan|bujukan|intimidasi|ancaman|hasutan|tawaran|ujaran|cemoohan)))\\b"
    )
    // Tindakan yang dilakukan secara tersembunyi/sepihak tidak boleh berskor 4-5 di TKP ("memperbaiki data diam-diam").
    private val secretive = Regex("(?i)diam-diam|tanpa (?:memberi ?tahu|sepengetahuan|izin|melapor)")
    private val scoreWord = Regex("(?i)\\bskor\\b|berskor")
    private val numberToken = Regex("\\d+(?:[.,]\\d+)*")
    private val stop = setOf(
        "yang", "dengan", "untuk", "dalam", "adalah", "dari", "pada", "atau", "serta", "agar", "bukan", "sebuah",
        "suatu", "dapat", "tidak", "telah", "akan", "secara", "karena", "sehingga", "tersebut", "merupakan",
        "menjadi", "oleh", "para", "sedang", "antara"
    )

    private val englishWords = setOf(
        "the", "and", "of", "to", "in", "is", "that", "for", "with", "as", "by", "on", "this", "are", "from", "be",
        "an", "it", "at", "which", "or", "can", "was", "have", "has", "its", "their", "reflects", "demonstrates",
        "shows", "through", "embodies", "while", "because", "when", "where", "rather", "than"
    )
    // Kata fungsi/waktu Inggris yang tidak mungkin ada di soal berbahasa Indonesia (satu kemunculan saja sudah cukup).
    private val looseEnglish = Regex(
        "(?i)\\b(months|weeks|hours|minutes|years|because|however|which|would|should|could|about|their|there|using|" +
            "between|during|while|within|without|through|whether|although)\\b"
    )
    private val glued = Regex("[a-z]{2}[A-Z]{2,}\\b")
    private val camel = Regex("\\b[a-z]{3,}[A-Z][a-z]+\\b") // "pesertaRaster", "moralTec"

    /**
     * Teks rusak akibat model yang "bocor" bahasa: aksara asing (Mandarin/Kiril/dll), huruf besar menempel di akhir kata
     * ("yangERY"), karakter "|" liar, atau campuran bahasa Inggris. Mengembalikan alasan, atau null bila bersih.
     */
    fun corruption(q: Question): String? {
        val joined = (listOf(q.text) + q.options.map { it.text } + q.explanation).joinToString(" ")
        for (ch in joined) {
            if (!ch.isLetter()) continue
            val sc = Character.UnicodeScript.of(ch.code)
            if (sc != Character.UnicodeScript.LATIN && sc != Character.UnicodeScript.GREEK &&
                sc != Character.UnicodeScript.COMMON && sc != Character.UnicodeScript.INHERITED
            ) return "aksara asing ($sc)"
        }
        if (glued.containsMatchIn(joined) || camel.containsMatchIn(joined)) return "huruf tersambung rusak"
        if (looseEnglish.containsMatchIn(joined)) return "kata Inggris terselip"
        if (q.category != QuestionCategory.TIU && joined.contains('|')) return "karakter | liar"
        val words = Regex("[A-Za-z]+").findAll(joined).map { it.value.lowercase() }.toList()
        val en = words.count { it in englishWords }
        if (words.size >= 20 && en >= 4 && en.toDouble() / words.size >= 0.08) return "bercampur bahasa Inggris"
        return null
    }

    /** Alasan soal harus dibuang, atau null bila lolos. */
    fun problem(q: Question): String? {
        corruption(q)?.let { return "teks rusak: $it" }
        if (q.text.trim().length < 35) return "soal terlalu pendek (kemungkinan kata pengganti)"
        if (q.explanation.trim().length < 20) return "pembahasan terlalu pendek"
        if (genericExplanation.matches(q.explanation.trim())) return "tanpa pembahasan (hanya penunjuk opsi)"
        val opts = q.options.map { it.text.trim().lowercase() }
        if (opts.any { it.isEmpty() } || opts.toSet().size < opts.size) return "opsi kosong atau kembar"

        if (q.category == QuestionCategory.TKP &&
            q.options.any { it.score >= 4 && passiveStart.containsMatchIn(it.text.trim()) }
        ) return "opsi pasif/negatif berskor tinggi (gradasi skor TKP janggal)"
        if (q.category == QuestionCategory.TKP && q.options.any { it.score >= 4 && secretive.containsMatchIn(it.text) }) {
            return "opsi tersembunyi/sepihak berskor tinggi (gradasi skor TKP janggal)"
        }

        if (shortStem(q) && genericAboutOptions(q)) return "soal sederhana dengan pembahasan generik"
        // "Opsi berskor 5 paling ideal..." membocorkan istilah penilaian dan tidak menjelaskan apa pun.
        if (q.category != QuestionCategory.TIU && scoreWord.containsMatchIn(q.explanation)) return "pembahasan menyebut istilah penilaian (skor)"

        val keyIdx = AnalysisStats.keyIndex(q)
        if (q.category == QuestionCategory.TIU) {
            if (admission.containsMatchIn(q.explanation)) return "pembahasan mengaku kunci tidak pas"
            if (!keyNumbersInExplanation(q.options[keyIdx].text, q.explanation)) return "angka kunci tidak muncul di pembahasan"
        } else {
            if (namesOtherLetter(q, keyIdx)) return "pembahasan menyebut huruf opsi yang bukan kunci"
            if (explanationPointsElsewhere(q, keyIdx)) return "pembahasan menjelaskan opsi selain kunci"
        }
        return null
    }

    private fun digits(s: String) = s.filter { it.isDigit() }

    /**
     * Untuk kunci berangka yang singkat ("35.952", "20%", "5 pekerja"): semua angkanya harus disebut di pembahasan
     * (hasil akhir wajib tertulis). Opsi kalimat panjang tidak dinilai karena angkanya hanya bagian dari narasi.
     */
    internal fun keyNumbersInExplanation(key: String, explanation: String): Boolean {
        if (key.trim().length > 30) return true
        val keyNums = numberToken.findAll(key).map { digits(it.value) }.filter { it.isNotEmpty() }.toList()
        if (keyNums.isEmpty()) return true // kunci non-angka (logika, figural): tidak dinilai di sini
        val expl = numberToken.findAll(explanation).map { digits(it.value) }.toSet()
        return keyNums.all { it in expl }
    }

    private fun tokens(s: String): Set<String> =
        Regex("[a-z]{5,}").findAll(s.lowercase()).map { it.value }.filter { it !in stop }.toSet()

    private val letterMention = Regex("\\b(?:[Oo]psi|[Pp]ilihan|[Jj]awaban) \\(?([A-E])\\)?(?![A-Za-z0-9-])")

    /**
     * Pembahasan yang menyebut TEPAT SATU huruf opsi ("Opsi C menunjukkan...") yang bukan kunci. Huruf sudah dipetakan
     * mengikuti pengacakan, jadi ketidakcocokan berarti model menulis kunci dan pembahasan yang saling bertentangan.
     */
    internal fun namesOtherLetter(q: Question, keyIdx: Int): Boolean {
        val letters = letterMention.findAll(q.explanation).map { it.groupValues[1] }.toSet()
        return letters.size == 1 && letters.first() != q.options[keyIdx].label
    }

    /** Kemiripan kata pembahasan dengan tiap opsi; true bila jelas lebih mirip opsi lain daripada kunci. */
    internal fun explanationPointsElsewhere(q: Question, keyIdx: Int): Boolean {
        val e = tokens(q.explanation)
        val optTokens = q.options.map { tokens(it.text) }
        val sc = optTokens.mapIndexed { i, t ->
            e.intersect(t).size / (sqrt(t.size.toDouble()).takeIf { it > 0 } ?: 1.0)
        }
        val best = sc.indices.maxByOrNull { sc[it] } ?: return false
        if (best != keyIdx && sc[best] >= 1.5 * sc[keyIdx] && sc[best] >= 1.5) return true
        // Kunci sama sekali tidak disebut sementara opsi lain disebut >= 2 kata. Dilewati bila opsi-opsinya sendiri
        // hampir sama (soal Bahasa Indonesia tentang perbaikan kalimat), karena di sana kata pasti terbagi.
        val overlap = optTokens.map { e.intersect(it).size }
        val bestOv = overlap.indices.maxByOrNull { overlap[it] } ?: return false
        return best != keyIdx && overlap[keyIdx] == 0 && overlap[bestOv] >= 2 && bestOv != keyIdx && optionSimilarity(optTokens) < 0.5
    }

    /** Rata-rata kemiripan (Jaccard) antar pasangan opsi; tinggi = opsi hampir sama kata demi kata. */
    internal fun optionSimilarity(sets: List<Set<String>>): Double {
        var sum = 0.0; var n = 0
        for (i in sets.indices) for (j in i + 1 until sets.size) {
            val u = sets[i].union(sets[j]).size
            if (u > 0) { sum += sets[i].intersect(sets[j]).size.toDouble() / u; n++ }
        }
        return if (n == 0) 0.0 else sum / n
    }

    private fun isScenarioType(q: Question) = q.category != QuestionCategory.TIU && q.subtopic != "Bahasa Indonesia"

    /**
     * Soal skenario TKP yang terlalu pendek untuk disebut HOTS (< 150 karakter). Hanya TKP: soal TWK faktual
     * ("check and balances ... tercermin pada mekanisme...") sah walau pendek.
     */
    internal fun shortStem(q: Question) = q.category == QuestionCategory.TKP && q.text.trim().length < 150

    /** Pembahasan yang tidak menyebut isi satu pun opsi (templat generik). */
    internal fun genericAboutOptions(q: Question): Boolean {
        val e = tokens(q.explanation)
        return q.options.none { e.intersect(tokens(it.text)).isNotEmpty() }
    }

    /**
     * Sinyal LUNAK: soal tidak dibuang, tetapi dihitung sebagai cacat pada pelacak mutu model, sehingga model yang
     * terus-menerus menghasilkan soal sederhana/generik akhirnya diabaikan.
     */
    fun softIssue(q: Question): String? = when {
        !isScenarioType(q) -> null
        shortStem(q) -> "soal terlalu sederhana"
        genericAboutOptions(q) -> "pembahasan generik"
        else -> null
    }
}
