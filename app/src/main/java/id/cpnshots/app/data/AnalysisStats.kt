package id.cpnshots.app.data

import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import kotlin.math.sqrt

/**
 * Statistik "mudah ditebak" per kategori untuk salinan analisis batch (murni Kotlin, tanpa Android).
 * Mengukur pola yang membuat soal bisa dijawab tanpa memahami materi: posisi kunci, kunci paling panjang,
 * kata mutlak pada pengecoh, dan (TKP) hubungan antara skor dan panjang opsi.
 */
object AnalysisStats {
    data class CategoryStats(
        val total: Int,
        val keyPosition: Map<String, Int>,
        /** Kunci SATU-SATUNYA yang terpanjang (seri tidak dihitung; opsi angka sama panjang sering seri). */
        val keyLongest: Int,
        /** Kunci terpanjang tetapi seri dengan opsi lain. */
        val keyTied: Int,
        val medianKeyLengthRatio: Double,
        /** Jumlah soal per submateri, untuk memeriksa cakupan kisi-kisi. */
        val subtopicCount: Map<String, Int>,
        /** Jumlah soal per asal (penyedia • model, atau generator lokal). */
        val sourceCount: Map<String, Int>,
        val absoluteWordDistractors: Int,
        val distractorTotal: Int,
        /** Rata-rata korelasi skor~panjang opsi; hanya untuk TKP (null untuk kategori lain). */
        val scoreLengthCorrelation: Double?
    )

    private val absolute = Regex(
        "\\b(semua|seluruh|selalu|pasti|hanya|tidak pernah|wajib|melarang|mencabut|mutlak|sepenuhnya|satu-satunya)\\b",
        RegexOption.IGNORE_CASE
    )

    /** Indeks opsi kunci: satu-satunya skor 5 (TWK/TIU) atau skor tertinggi (TKP). */
    fun keyIndex(q: Question): Int = q.options.indices.maxByOrNull { q.options[it].score } ?: 0

    fun compute(questions: List<Question>): Map<QuestionCategory, CategoryStats> =
        questions.groupBy { it.category }.mapValues { (cat, qs) -> categoryStats(cat, qs) }

    private fun categoryStats(cat: QuestionCategory, qs: List<Question>): CategoryStats {
        val pos = linkedMapOf("A" to 0, "B" to 0, "C" to 0, "D" to 0, "E" to 0)
        var longest = 0
        var tied = 0
        var absoluteCount = 0
        var distractors = 0
        val ratios = mutableListOf<Double>()
        val correlations = mutableListOf<Double>()
        for (q in qs) {
            val k = keyIndex(q)
            val label = q.options[k].label
            pos[label] = (pos[label] ?: 0) + 1
            val lens = q.options.map { it.text.length }
            if (lens[k] == lens.max()) { if (lens.count { it == lens[k] } == 1) longest++ else tied++ }
            val others = lens.filterIndexed { i, _ -> i != k }.average()
            ratios.add(if (others > 0) lens[k] / others else 1.0)
            q.options.forEachIndexed { i, o ->
                if (i != k) {
                    distractors++
                    if (absolute.containsMatchIn(o.text)) absoluteCount++
                }
            }
            if (cat == QuestionCategory.TKP) pearson(q.options.map { it.score.toDouble() }, lens.map { it.toDouble() })?.let { correlations.add(it) }
        }
        return CategoryStats(
            total = qs.size,
            keyPosition = pos,
            keyLongest = longest,
            keyTied = tied,
            medianKeyLengthRatio = median(ratios),
            subtopicCount = qs.groupingBy { it.subtopic.ifBlank { "(tanpa submateri)" } }.eachCount(),
            sourceCount = qs.groupingBy { it.source.ifBlank { "(tidak tercatat)" } }.eachCount(),
            absoluteWordDistractors = absoluteCount,
            distractorTotal = distractors,
            scoreLengthCorrelation = if (cat == QuestionCategory.TKP && correlations.isNotEmpty()) correlations.average() else null
        )
    }

    private fun median(v: List<Double>): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
    }

    private fun pearson(x: List<Double>, y: List<Double>): Double? {
        val mx = x.average(); val my = y.average()
        val sx = sqrt(x.sumOf { (it - mx) * (it - mx) })
        val sy = sqrt(y.sumOf { (it - my) * (it - my) })
        if (sx == 0.0 || sy == 0.0) return null
        return x.indices.sumOf { (x[it] - mx) * (y[it] - my) } / (sx * sy)
    }
}
