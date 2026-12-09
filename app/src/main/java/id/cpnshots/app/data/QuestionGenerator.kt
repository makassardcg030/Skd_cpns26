package id.cpnshots.app.data

import id.cpnshots.app.model.AiProvider
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.DraftBatch
import id.cpnshots.app.model.GenProgress
import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Pembuat batch BERTAHAP & hemat token.
 *
 * - 110 soal dipecah jadi potongan kecil (default 10 soal/panggilan, lihat chunkSize di model_config.json).
 * - Setiap potongan langsung disimpan sebagai draf; jika gagal/dijeda, lanjut dari potongan terakhir
 *   (soal yang sudah jadi tidak dibuat ulang = tidak membuang token).
 * - Prompt ringkas, format JSON ringkas (kunci pendek), pembahasan maks 2 kalimat, dan hanya
 *   beberapa judul soal lama dikirim sebagai daftar "hindari" (bukan 60 soal penuh).
 */
class QuestionGenerator(
    private val client: AiClient,
    private val resolver: ModelResolver,
    private val repository: BatchRepository,
    private val syllabus: Syllabus,
    private val config: AppConfig
) {
    private val systemPrompt = "Kamu pembuat soal SKD CPNS HOTS yang teliti. Balas hanya JSON valid, tanpa teks lain."

    suspend fun generateBatch(
        provider: AiProvider,
        apiKey: String,
        batchNumber: Int,
        previousBatches: List<BatchData>,
        onProgress: (GenProgress) -> Unit
    ): BatchData {
        resolver.beginSession()
        val total = QuestionCategory.entries.sumOf { it.targetCount }

        val collected = LinkedHashMap<QuestionCategory, MutableList<Question>>()
        val draft = repository.loadDraft(batchNumber)
        for (cat in QuestionCategory.entries) {
            collected[cat] = draft?.questions?.filter { it.category == cat }?.toMutableList() ?: mutableListOf()
        }

        fun done() = collected.values.sumOf { it.size }

        val previousQuestions = previousBatches.flatMap { it.questions }
        val seen = HashSet<String>()
        previousQuestions.forEach { seen.add(fingerprint(it.text)) }
        collected.values.flatten().forEach { seen.add(fingerprint(it.text)) }

        var lastModel = ""

        for (cat in QuestionCategory.entries) {
            val list = collected.getValue(cat)
            val plan = syllabus.plan(cat)
            var emptyStreak = 0
            var rounds = 0

            while (list.size < cat.targetCount) {
                currentCoroutineContext().ensureActive()
                if (++rounds > 12) {
                    throw AiException("Model terus mengembalikan soal ${cat.code} yang tidak valid. Progres tersimpan, coba Lanjutkan lagi.")
                }

                val n = minOf(config.chunkSize, cat.targetCount - list.size)
                val slice = plan.subList(list.size, list.size + n)
                val quotas = slice.groupingBy { it }.eachCount()
                val avoid = (previousQuestions.filter { it.category == cat } + list)
                    .takeLast(config.avoidCount)
                    .map { it.text.replace('\n', ' ').take(55) }

                onProgress(GenProgress(done(), total, "Menyusun ${cat.code}: soal ${list.size + 1}-${list.size + n} dari ${cat.targetCount}..."))

                val result = client.generate(
                    provider = provider,
                    apiKey = apiKey,
                    system = systemPrompt,
                    prompt = buildPrompt(cat, n, batchNumber, quotas, avoid),
                    maxTokens = minOf(config.maxOutputTokens, n * config.tokensPerQuestion + 300),
                    onStatus = { msg -> onProgress(GenProgress(done(), total, msg)) }
                )
                lastModel = result.model

                val fresh = QuestionParser.parse(result.text, cat)
                    .filter { seen.add(fingerprint(it.text)) }
                    .take(n)

                if (fresh.isEmpty()) {
                    emptyStreak++
                    if (emptyStreak >= 3) {
                        throw AiException("Model tidak menghasilkan soal ${cat.code} yang valid. Progres tersimpan, coba Lanjutkan atau ganti penyedia AI.")
                    }
                } else {
                    emptyStreak = 0
                    list.addAll(fresh)
                    val snapshot = DraftBatch(batchNumber, collected.values.flatten())
                    withContext(Dispatchers.IO) { repository.saveDraft(snapshot) }
                    onProgress(GenProgress(done(), total, "${cat.code}: ${list.size}/${cat.targetCount} soal tersimpan"))
                }

                if (done() < total) delay(config.interRequestDelayMs)
            }
        }

        val questions = mutableListOf<Question>()
        var number = 1
        for (cat in QuestionCategory.entries) {
            collected.getValue(cat).take(cat.targetCount).forEachIndexed { i, q ->
                questions.add(q.copy(id = "b${batchNumber}_${cat.code.lowercase()}_${i + 1}", number = number++))
            }
        }

        val creator = if (lastModel.isNotEmpty()) "${provider.displayName} • $lastModel" else provider.displayName
        val batch = BatchData(
            batchNumber = batchNumber,
            title = "Batch $batchNumber — Tryout SKD HOTS Online",
            sourceRef = "https://rekrutmencpns.id/materi#materi",
            createdBy = "$creator (Online Generator)",
            questions = questions
        )
        withContext(Dispatchers.IO) { repository.clearDraft() }
        return batch
    }

    private fun buildPrompt(
        cat: QuestionCategory,
        n: Int,
        batchNumber: Int,
        quotas: Map<String, Int>,
        avoid: List<String>
    ): String {
        val keyField = if (cat == QuestionCategory.TKP) {
            "\"k\":[skor opsi A-E, permutasi 1,2,3,4,5 tanpa kembar, urutan acak]"
        } else {
            "\"a\":<indeks jawaban benar 0-4, variasikan posisinya>"
        }
        val sb = StringBuilder()
        sb.append("Buat $n soal HOTS ${cat.code} (${cat.fullName}) SKD CPNS 2026, Batch $batchNumber. ")
        sb.append("Bahasa Indonesia baku, tingkat sulit tinggi, 5 opsi.\n")
        sb.append("Submateri:jumlah -> ")
        sb.append(quotas.entries.joinToString("; ") { "${it.key}:${it.value}" })
        sb.append("\n")
        val rule = syllabus.rule(cat)
        if (rule.isNotEmpty()) sb.append(rule).append("\n")
        if (avoid.isNotEmpty()) sb.append("Jangan mirip: ").append(avoid.joinToString(" | ")).append("\n")
        sb.append("Variasi: ").append(Random.nextInt(1000, 9999)).append("\n")
        sb.append("Balas JSON ringkas saja (tanpa markdown):\n")
        sb.append("{\"q\":[{\"s\":\"submateri\",\"t\":\"soal\",\"o\":[\"opsi\",\"opsi\",\"opsi\",\"opsi\",\"opsi\"],")
        sb.append(keyField)
        sb.append(",\"e\":\"pembahasan maks 2 kalimat\"}]}\n")
        sb.append("Opsi tanpa awalan huruf. Tepat $n item.")
        return sb.toString()
    }

    private fun fingerprint(text: String): String {
        return text.lowercase().filter { it.isLetterOrDigit() }.take(60)
    }
}
