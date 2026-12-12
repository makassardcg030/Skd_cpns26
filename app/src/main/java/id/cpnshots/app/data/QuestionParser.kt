package id.cpnshots.app.data

import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.model.QuestionOption
import org.json.JSONObject

/**
 * Parser toleran untuk JSON ringkas dari AI:
 * {"q":[{"s":"submateri","t":"soal","o":["..",".."],"a":2 | "k":[1,5,3,2,4],"e":"pembahasan"}]}
 * Soal yang tidak valid dibuang; JSON yang terpotong (MAX_TOKENS) tetap diselamatkan soal utuhnya.
 */
object QuestionParser {
    private val labels = listOf("A", "B", "C", "D", "E")

    /** [shuffle] = acak posisi opsi oleh aplikasi (bukan AI); kunci & huruf di pembahasan ikut dipetakan. */
    fun parse(raw: String, category: QuestionCategory, shuffle: Boolean = true): List<Question> {
        return scanObjects(raw).mapNotNull { obj ->
            try {
                toQuestion(obj, category, shuffle)
            } catch (_: Exception) {
                null
            }
        }
    }

    /** Ambil setiap objek { ... } utuh di dalam array soal pertama, tahan terhadap JSON terpotong. */
    internal fun scanObjects(raw: String): List<JSONObject> {
        val s = raw.trim()
        val out = mutableListOf<JSONObject>()
        var i = s.indexOf('[')
        if (i < 0) return out
        i++
        var depth = 0
        var start = -1
        var inStr = false
        var esc = false
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                if (esc) esc = false
                else if (c == '\\') esc = true
                else if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '{' -> {
                        if (depth == 0) start = i
                        depth++
                    }
                    '}' -> if (depth > 0) {
                        depth--
                        if (depth == 0 && start >= 0) {
                            try {
                                out.add(JSONObject(s.substring(start, i + 1)))
                            } catch (_: Exception) {
                            }
                            start = -1
                        }
                    }
                    ']' -> if (depth == 0) return out
                }
            }
            i++
        }
        return out
    }

    private fun str(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (o.has(k) && !o.isNull(k)) {
                val v = o.optString(k, "").trim()
                if (v.isNotEmpty()) return v
            }
        }
        return ""
    }

    private fun toQuestion(obj: JSONObject, cat: QuestionCategory, shuffle: Boolean): Question {
        val text = str(obj, "t", "text", "question")
        require(text.length >= 15) { "soal terlalu pendek" }

        val optsArr = obj.optJSONArray("o") ?: obj.optJSONArray("options") ?: error("tanpa opsi")
        require(optsArr.length() == 5) { "opsi harus 5" }

        val optTexts = (0 until 5).map { idx ->
            val el = optsArr.get(idx)
            val t = if (el is JSONObject) str(el, "text", "t") else el.toString()
            t.replace(Regex("^\\s*[A-Ea-e][.)]\\s+"), "").trim()
        }
        require(optTexts.all { it.isNotEmpty() }) { "opsi kosong" }

        val scores: List<Int> = when {
            obj.optJSONArray("k") != null -> intList(obj.getJSONArray("k"))
            obj.optJSONArray("scores") != null -> intList(obj.getJSONArray("scores"))
            optsArr.get(0) is JSONObject && optsArr.getJSONObject(0).has("score") ->
                (0 until 5).map { optsArr.getJSONObject(it).getInt("score") }
            obj.has("a") || obj.has("answer") -> {
                val idx = answerIndex(obj.opt(if (obj.has("a")) "a" else "answer"))
                List(5) { if (it == idx) 5 else 0 }
            }
            else -> error("tanpa kunci jawaban")
        }
        require(scores.size == 5) { "skor harus 5" }

        val finalScores: List<Int> = if (cat == QuestionCategory.TKP) {
            require(scores.sorted() == listOf(1, 2, 3, 4, 5)) { "skor TKP harus permutasi 1-5" }
            scores
        } else {
            val best = scores.indexOf(5)
            require(best >= 0 && scores.count { it == 5 } == 1) { "harus tepat 1 jawaban benar" }
            List(5) { if (it == best) 5 else 0 }
        }

        val correctLabel = labels[finalScores.indexOf(finalScores.max())]
        var explanation = checkedExplanation(str(obj, "e", "explanation"), cat, finalScores)
            .ifEmpty { "Jawaban paling tepat adalah opsi $correctLabel." }

        // Acak posisi opsi di sini (AI cenderung menaruh kunci di B/C). Pembahasan diperiksa SEBELUM pengacakan.
        val perm = if (shuffle) OptionPolicy.permutation() else (0 until 5).toList()
        if (shuffle) explanation = OptionPolicy.remapLetters(explanation, perm)
        val shuffledTexts = perm.map { optTexts[it] }
        val shuffledScores = perm.map { finalScores[it] }

        return Question(
            id = "",
            number = 0,
            category = cat,
            subtopic = str(obj, "s", "subtopic").ifEmpty { cat.fullName },
            text = text,
            options = (0 until 5).map { QuestionOption(labels[it], shuffledTexts[it], shuffledScores[it]) },
            explanation = explanation
        )
    }

    // Penanda yang diminta di prompt: "Jawaban: B" (TWK/TIU) atau "Terbaik: B; Terburuk: D" (TKP).
    private val answerMarker = Regex("""[Jj]awaban(?:\s+benar)?\s*[:=]\s*\(?([A-E])\)?(?![A-Za-z0-9-])""")
    private val bestMarker = Regex("""[Tt]erbaik\s*[:=]\s*\(?([A-E])\)?(?![A-Za-z0-9-])""")
    private val worstMarker = Regex("""[Tt]erburuk\s*[:=]\s*\(?([A-E])\)?(?![A-Za-z0-9-])""")
    private val proseAnswer = Regex(
        """(?:[Jj]awaban|[Oo]psi)\s+(?:yang\s+)?(?:paling\s+)?(?:benar|tepat)\s+(?:adalah\s+)?(?:opsi\s+)?\(?([A-E])\)?(?![A-Za-z0-9-])"""
    )

    /**
     * Pastikan pembahasan TIDAK menunjuk opsi yang berbeda dari kunci. Jika berbeda, soal dibuang
     * (IllegalArgumentException -> soal dilewati & dibuat ulang), sehingga pembahasan tidak pernah
     * "membenarkan" opsi lain daripada kunci yang dipakai penilaian. Penanda dibuang dari teks akhir.
     */
    private fun checkedExplanation(raw: String, cat: QuestionCategory, scores: List<Int>): String {
        if (raw.isEmpty()) return raw
        val bestLabel = labels[scores.indexOf(scores.max())]
        if (cat == QuestionCategory.TKP) {
            val worstLabel = labels[scores.indexOf(scores.min())]
            bestMarker.findAll(raw).lastOrNull()?.let {
                require(it.groupValues[1] == bestLabel) { "pembahasan TKP menunjuk opsi terbaik yang berbeda dari skor" }
            }
            worstMarker.findAll(raw).lastOrNull()?.let {
                require(it.groupValues[1] == worstLabel) { "pembahasan TKP menunjuk opsi terburuk yang berbeda dari skor" }
            }
        } else {
            answerMarker.findAll(raw).lastOrNull()?.let {
                require(it.groupValues[1] == bestLabel) { "pembahasan menunjuk jawaban yang berbeda dari kunci" }
            }
            proseAnswer.findAll(raw).forEach {
                require(it.groupValues[1] == bestLabel) { "pembahasan menyebut jawaban benar yang berbeda dari kunci" }
            }
        }
        var clean = raw.replace(answerMarker, "").replace(bestMarker, "").replace(worstMarker, "")
        clean = clean.replace(Regex("\\s+"), " ").trim().trim(' ', ';', ',', '|', '-')
        if (clean.isNotEmpty() && clean.last() !in ".!?") clean += "."
        return clean
    }

    private fun intList(arr: org.json.JSONArray): List<Int> = (0 until arr.length()).map { arr.getInt(it) }

    private fun answerIndex(v: Any?): Int {
        return when (v) {
            is Number -> v.toInt()
            is String -> {
                val t = v.trim()
                t.toIntOrNull() ?: labels.indexOf(t.take(1).uppercase())
            }
            else -> -1
        }.also { require(it in 0..4) { "indeks jawaban tidak valid" } }
    }
}
