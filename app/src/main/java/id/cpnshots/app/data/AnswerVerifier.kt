package id.cpnshots.app.data

import id.cpnshots.app.model.AiProvider
import id.cpnshots.app.model.Question

data class VerifyResult(
    val kept: List<Question>,
    val dropped: Int,
    /** Jumlah soal yang dipertahankan DAN terbukti cocok jawabannya. */
    val verified: Int,
    val model: String
)

/**
 * Putaran verifikasi: AI kedua (diutamakan model berbeda) menjawab soal TWK/TIU TANPA melihat kunci.
 * Soal yang jawabannya tidak cocok dengan kunci dibuang (dibuat ulang di putaran berikutnya).
 * Murah: input hanya soal+opsi, output hanya deretan angka. Jika verifikasi gagal (error/format),
 * soal dipertahankan apa adanya agar proses tidak macet.
 */
class AnswerVerifier(private val client: AiClient) {

    private val system = "Kamu penjawab soal CPNS yang sangat teliti. Balas hanya JSON valid, tanpa teks lain."

    suspend fun verify(
        provider: AiProvider,
        apiKey: String,
        questions: List<Question>,
        generatorModel: String,
        onStatus: (String) -> Unit
    ): VerifyResult {
        if (questions.isEmpty()) return VerifyResult(emptyList(), 0, 0, "")

        val result = try {
            client.generate(
                provider = provider,
                apiKey = apiKey,
                system = system,
                prompt = buildPrompt(questions),
                maxTokens = questions.size * 12 + 200,
                excludeModel = generatorModel,
                onStatus = onStatus
            )
        } catch (e: AiException) {
            if (e.fatal) throw e
            onStatus("Verifikasi dilewati (${e.message?.take(60)}); soal dipertahankan")
            return VerifyResult(questions, 0, 0, "")
        }

        val answers = parseAnswers(result.text)
        if (answers == null || answers.size != questions.size) {
            onStatus("Format hasil verifikasi tidak terbaca; soal dipertahankan")
            return VerifyResult(questions, 0, 0, result.model)
        }

        val kept = mutableListOf<Question>()
        questions.forEachIndexed { i, q ->
            val key = q.options.indexOfFirst { it.score == 5 }
            if (answers[i] == key) kept.add(q)
        }
        return VerifyResult(kept, questions.size - kept.size, kept.size, result.model)
    }

    private fun buildPrompt(questions: List<Question>): String {
        val sb = StringBuilder()
        sb.append("Jawab setiap soal pilihan ganda berikut dengan teliti (telaah/hitung dengan cermat, keluarkan hanya hasil).\n")
        sb.append("Balas JSON ringkas: {\"j\":[indeks jawaban 0-4 untuk soal 1..${questions.size}, berurutan]}\n")
        questions.forEachIndexed { i, q ->
            sb.append("\n${i + 1}) ").append(q.text.replace('\n', ' ')).append('\n')
            q.options.forEach { sb.append(it.label).append(". ").append(it.text.replace('\n', ' ')).append('\n') }
        }
        return sb.toString()
    }

    private fun parseAnswers(raw: String): List<Int>? {
        val open = raw.indexOf('[')
        if (open < 0) return null
        val close = raw.indexOf(']', open)
        val body = if (close > open) raw.substring(open + 1, close) else raw.substring(open + 1)
        val nums = Regex("\\d+").findAll(body).map { it.value.toInt() }.toList()
        return nums.takeIf { it.isNotEmpty() && it.all { n -> n in 0..4 } }
    }
}
