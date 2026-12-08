package id.cpnshots.app.data

import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.model.QuestionOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GeminiQuestionGenerator {

    suspend fun generateNewBatch(
        apiKey: String,
        nextBatchNumber: Int,
        previousBatches: List<BatchData>,
        onProgress: (String) -> Unit
    ): Result<BatchData> = withContext(Dispatchers.IO) {
        try {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("API Key Gemini belum diisi. Silakan masukkan API Key di Pengaturan."))
            }

            val recentPrompts = previousBatches.flatMap { it.questions }
                .takeLast(60)
                .joinToString(" | ") { "${it.category.code}: ${it.subtopic} (${it.text.take(45)})" }

            onProgress("Gemini AI sedang menyusun 30 soal HOTS TWK (Batch $nextBatchNumber)...")
            val twkQuestions = generateCategoryQuestions(
                apiKey = cleanKey,
                batchNumber = nextBatchNumber,
                category = QuestionCategory.TWK,
                count = 30,
                startNumber = 1,
                avoidSummary = recentPrompts
            )

            onProgress("Gemini AI sedang menyusun 35 soal HOTS TIU (Batch $nextBatchNumber)...")
            val tiuQuestions = generateCategoryQuestions(
                apiKey = cleanKey,
                batchNumber = nextBatchNumber,
                category = QuestionCategory.TIU,
                count = 35,
                startNumber = 31,
                avoidSummary = recentPrompts
            )

            onProgress("Gemini AI sedang menyusun 45 soal HOTS TKP (Batch $nextBatchNumber)...")
            val tkpQuestions = generateCategoryQuestions(
                apiKey = cleanKey,
                batchNumber = nextBatchNumber,
                category = QuestionCategory.TKP,
                count = 45,
                startNumber = 66,
                avoidSummary = recentPrompts
            )

            val allQuestions = twkQuestions + tiuQuestions + tkpQuestions
            val batch = BatchData(
                batchNumber = nextBatchNumber,
                title = "Batch $nextBatchNumber — Tryout SKD HOTS Online",
                sourceRef = "https://rekrutmencpns.id/materi#materi",
                createdBy = "Gemini AI (Online Generator)",
                questions = allQuestions
            )
            Result.success(batch)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun generateCategoryQuestions(
        apiKey: String,
        batchNumber: Int,
        category: QuestionCategory,
        count: Int,
        startNumber: Int,
        avoidSummary: String
    ): List<Question> {
        val syllabusHint = when (category) {
            QuestionCategory.TWK -> """
                Subtes TWK (30 soal HOTS, studi kasus analitis, penalaran tingkat tinggi) mengacu pada https://rekrutmencpns.id/materi#materi & KepmenPANRB 674/2026:
                - Nasionalisme (6 soal)
                - Integritas (6 soal)
                - Bela Negara (6 soal)
                - Empat Konsensus Kebangsaan: Pancasila, UUD 1945, NKRI, Bhinneka Tunggal Ika (6 soal)
                - Bahasa Indonesia: kalimat efektif, ejaan, evaluasi & refleksi teks (6 soal)
                Aturan skor: tepat 1 opsi bernilai 5 (jawaban benar), 4 opsi lainnya bernilai 0.
            """.trimIndent()

            QuestionCategory.TIU -> """
                Subtes TIU (35 soal HOTS, penalaran kuantitatif/verbal/figural tingkat tinggi) mengacu pada https://rekrutmencpns.id/materi#materi & KepmenPANRB 674/2026:
                - Kemampuan Verbal: Silogisme, Penalaran Induktif, Penalaran Analitis (12 soal)
                - Kemampuan Numerik: Berhitung cepat, Deret Angka bertingkat/tabel, Perbandingan Kuantitatif 2-3 data, Soal Cerita (14 soal)
                - Kemampuan Figural berbasis teks/simbol matriks (gunakan simbol Unicode ▲ ● ■ ◆ ★ atau pola rotasi/matriks 3x3 yang jelas dalam teks): Serial, Analogi Gambar, Penalaran Matriks (9 soal)
                Aturan skor: tepat 1 opsi bernilai 5 (jawaban benar), 4 opsi lainnya bernilai 0.
            """.trimIndent()

            QuestionCategory.TKP -> """
                Subtes TKP (45 soal HOTS, dilema situasional dunia kerja ASN) mengacu pada https://rekrutmencpns.id/materi#materi & KepmenPANRB 674/2026:
                - Pelayanan Publik (8 soal)
                - Jejaring Kerja (7 soal)
                - Sosial Budaya (7 soal)
                - Adaptasi terhadap Perkembangan TIK (8 soal)
                - Profesionalisme (8 soal)
                - Anti Radikalisme (7 soal)
                Aturan skor: kelima opsi (A, B, C, D, E) memiliki nilai BERBEDA yaitu tepat satu opsi bernilai 5, satu bernilai 4, satu bernilai 3, satu bernilai 2, dan satu bernilai 1 (acak posisinya, jangan selalu A=5).
            """.trimIndent()
        }

        val prompt = """
            Kamu adalah pembuat soal resmi CAT SKD CPNS HOTS berbasis kisi-kisi https://rekrutmencpns.id/materi#materi.
            Buat TEPAT $count soal HOTS kategori ${category.code} untuk Batch $batchNumber.
            $syllabusHint

            PENTING: Semua soal harus BARU, BERBEDA dari batch sebelumnya (hindari topik/pola identik berikut: ${avoidSummary.take(800)}).
            Setiap soal wajib memiliki 5 pilihan (A, B, C, D, E) dan "explanation" yang jelas, ringkas, dan edukatif.

            Kembalikan HANYA JSON Array valid (tanpa teks pembuka/penutup) dengan format persis:
            [
              {
                "subtopic": "Nama Submateri",
                "text": "Teks soal HOTS...",
                "options": [
                  {"label": "A", "text": "...", "score": 0},
                  {"label": "B", "text": "...", "score": 5},
                  {"label": "C", "text": "...", "score": 0},
                  {"label": "D", "text": "...", "score": 0},
                  {"label": "E", "text": "...", "score": 0}
                ],
                "explanation": "Penjelasan lengkap jawaban paling tepat..."
              }
            ]
        """.trimIndent()

        val responseText = callGeminiApi(apiKey, prompt)
        val cleaned = extractJsonArray(responseText)
        val arr = JSONArray(cleaned)
        val list = mutableListOf<Question>()

        val limit = minOf(arr.length(), count)
        for (i in 0 until limit) {
            val item = arr.getJSONObject(i)
            val optsArr = item.getJSONArray("options")
            val options = (0 until optsArr.length()).map { oIdx ->
                val o = optsArr.getJSONObject(oIdx)
                QuestionOption(
                    label = o.optString("label", listOf("A", "B", "C", "D", "E").getOrElse(oIdx) { "A" }),
                    text = o.getString("text"),
                    score = o.getInt("score")
                )
            }
            list.add(
                Question(
                    id = "b${batchNumber}_${category.code.lowercase()}_${i + 1}",
                    number = startNumber + i,
                    category = category,
                    subtopic = item.optString("subtopic", category.fullName),
                    text = item.getString("text"),
                    options = options,
                    explanation = item.getString("explanation")
                )
            )
        }
        if (list.isEmpty()) {
            throw IllegalStateException("Gemini tidak mengembalikan soal ${category.code} yang valid.")
        }
        return list
    }

    private fun callGeminiApi(apiKey: String, prompt: String): String {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connectTimeout = 30000
            readTimeout = 120000
            doOutput = true
        }

        val bodyJson = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", prompt)
                        })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.85)
                put("responseMimeType", "application/json")
            })
        }

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(bodyJson.toString())
            writer.flush()
        }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val rawResponse = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }

        if (code !in 200..299) {
            throw RuntimeException("Gemini API Error ($code): $rawResponse")
        }

        val respObj = JSONObject(rawResponse)
        return respObj
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
    }

    private fun extractJsonArray(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('[')
        val end = trimmed.lastIndexOf(']')
        return if (start >= 0 && end > start) {
            trimmed.substring(start, end + 1)
        } else {
            trimmed
        }
    }
}
