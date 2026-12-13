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
    private val numberToken = Regex("\\d+(?:[.,]\\d+)*")
    private val stop = setOf(
        "yang", "dengan", "untuk", "dalam", "adalah", "dari", "pada", "atau", "serta", "agar", "bukan", "sebuah",
        "suatu", "dapat", "tidak", "telah", "akan", "secara", "karena", "sehingga", "tersebut", "merupakan",
        "menjadi", "oleh", "para", "sedang", "antara"
    )

    /** Alasan soal harus dibuang, atau null bila lolos. */
    fun problem(q: Question): String? {
        if (q.text.trim().length < 35) return "soal terlalu pendek (kemungkinan kata pengganti)"
        val opts = q.options.map { it.text.trim().lowercase() }
        if (opts.any { it.isEmpty() } || opts.toSet().size < opts.size) return "opsi kosong atau kembar"

        val keyIdx = AnalysisStats.keyIndex(q)
        if (q.category == QuestionCategory.TIU) {
            if (admission.containsMatchIn(q.explanation)) return "pembahasan mengaku kunci tidak pas"
            if (!keyNumbersInExplanation(q.options[keyIdx].text, q.explanation)) return "angka kunci tidak muncul di pembahasan"
        } else if (explanationPointsElsewhere(q, keyIdx)) {
            return "pembahasan menjelaskan opsi selain kunci"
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

    /** Kemiripan kata pembahasan dengan tiap opsi; true bila jelas lebih mirip opsi lain daripada kunci. */
    internal fun explanationPointsElsewhere(q: Question, keyIdx: Int): Boolean {
        val e = tokens(q.explanation)
        val sc = q.options.map { o ->
            val t = tokens(o.text)
            e.intersect(t).size / (sqrt(t.size.toDouble()).takeIf { it > 0 } ?: 1.0)
        }
        val best = sc.indices.maxByOrNull { sc[it] } ?: return false
        return best != keyIdx && sc[best] >= 1.5 * sc[keyIdx] && sc[best] >= 1.5
    }
}
