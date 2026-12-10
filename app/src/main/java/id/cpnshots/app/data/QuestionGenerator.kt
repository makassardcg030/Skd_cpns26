package id.cpnshots.app.data

import id.cpnshots.app.model.AiProvider
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.DraftBatch
import id.cpnshots.app.model.GenProgress
import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Pembuat batch BERTAHAP, PARALEL, dan hemat token.
 *
 * - 110 soal dipecah jadi potongan kecil (chunkSize di model_config.json) yang dikerjakan paralel
 *   (jumlah sesuai `parallel` per penyedia). Potongan yang gagal tidak menghentikan potongan lain;
 *   kekurangan diisi di putaran berikutnya.
 * - Setiap potongan yang selesai langsung disimpan sebagai draf; jika dijeda/gagal, lanjut dari sana.
 * - Prompt ringkas, JSON ringkas, hanya beberapa judul soal lama dikirim sebagai daftar "hindari".
 *
 * PENTING: panggil dari dispatcher single-thread (mis. Dispatchers.Main); state dibagi antar
 * coroutine tanpa lock karena semuanya berjalan di thread yang sama (HTTP berjalan di thread sendiri).
 */
class QuestionGenerator(
    private val client: AiClient,
    private val resolver: ModelResolver,
    private val repository: BatchRepository,
    private val syllabus: Syllabus,
    private val config: AppConfig
) {
    private val systemPrompt = "Kamu pembuat soal SKD CPNS HOTS yang teliti. Balas hanya JSON valid, tanpa teks lain."

    private data class Chunk(val cat: QuestionCategory, val start: Int, val n: Int)

    private val verifier = AnswerVerifier(client)

    suspend fun generateBatch(
        provider: AiProvider,
        apiKey: String,
        batchNumber: Int,
        previousBatches: List<BatchData>,
        verifyAnswers: Boolean,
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

        val parallel = config.providers[provider.id]?.parallel ?: 2
        val semaphore = Semaphore(parallel)
        val saveMutex = Mutex()
        var currentModel = ""
        var lastModel = ""
        var lastError: AiException? = null
        var verifiedTotal = 0
        var droppedTotal = 0

        fun report(msg: String) = onProgress(GenProgress(done(), total, msg, currentModel))

        fun buildChunks(): List<Chunk> {
            val out = mutableListOf<Chunk>()
            for (cat in QuestionCategory.entries) {
                var start = collected.getValue(cat).size
                while (start < cat.targetCount) {
                    val n = minOf(config.chunkSize, cat.targetCount - start)
                    out.add(Chunk(cat, start, n))
                    start += n
                }
            }
            return out
        }

        suspend fun runChunk(chunk: Chunk) {
            currentCoroutineContext().ensureActive()
            val cat = chunk.cat
            val list = collected.getValue(cat)
            val slice = syllabus.plan(cat).let { plan ->
                val from = chunk.start.coerceAtMost(plan.size)
                plan.subList(from, minOf(from + chunk.n, plan.size))
            }
            val quotas = slice.groupingBy { it }.eachCount()
            val avoid = (previousQuestions.filter { it.category == cat } + list)
                .takeLast(config.avoidCount)
                .map { it.text.replace('\n', ' ').take(55) }

            try {
                val result = client.generate(
                    provider = provider,
                    apiKey = apiKey,
                    system = systemPrompt,
                    prompt = buildPrompt(cat, chunk.n, batchNumber, quotas, avoid),
                    maxTokens = minOf(config.maxOutputTokens, chunk.n * config.tokensPerQuestion + 300),
                    onModel = { m ->
                        currentModel = m
                        report("${cat.code}: memakai $m")
                    },
                    onStatus = { msg -> report("${cat.code}: $msg") }
                )
                lastModel = result.model
                currentModel = result.model

                val fresh = QuestionParser.parse(result.text, cat)
                    .filter { seen.add(fingerprint(it.text)) }
                    .take(chunk.n)

                if (fresh.isEmpty()) {
                    lastError = AiException("Model mengembalikan soal ${cat.code} yang tidak valid.")
                    return
                }

                // Verifikasi kunci jawaban (TWK/TIU saja; TKP berskala 1-5 dan bersifat penilaian).
                var accepted = fresh
                if (verifyAnswers && cat != QuestionCategory.TKP) {
                    report("${cat.code}: memverifikasi ${fresh.size} jawaban dengan AI kedua...")
                    val v = verifier.verify(provider, apiKey, fresh, result.model) { msg -> report("${cat.code}: $msg") }
                    accepted = v.kept
                    verifiedTotal += v.verified
                    droppedTotal += v.dropped
                    if (v.dropped > 0) {
                        report("${cat.code}: ${v.dropped} soal dibuang (jawaban tidak cocok), akan dibuat ulang")
                    }
                    if (accepted.isEmpty()) return
                }
                list.addAll(accepted)
                saveMutex.withLock {
                    val snapshot = DraftBatch(batchNumber, collected.values.flatten())
                    withContext(Dispatchers.IO) { repository.saveDraft(snapshot) }
                }
                report("${cat.code}: ${list.size}/${cat.targetCount} soal tersimpan")
            } catch (e: AiException) {
                if (e.fatal) throw e
                lastError = e
            }
        }

        for (round in 1..config.maxRounds) {
            val chunks = buildChunks()
            if (chunks.isEmpty()) break
            val before = done()
            val droppedBefore = droppedTotal

            coroutineScope {
                chunks.mapIndexed { idx, chunk ->
                    async {
                        // Jeda tipis di awal agar permintaan paralel tidak menembak bersamaan.
                        if (idx < parallel) delay(idx * config.staggerMs)
                        semaphore.withPermit { runChunk(chunk) }
                    }
                }.awaitAll()
            }

            // Soal yang dibuang verifikasi tetap dihitung sebagai kemajuan (akan dibuat ulang di putaran berikut).
            if (done() == before && droppedTotal == droppedBefore) {
                throw lastError ?: AiException("Tidak ada soal baru yang berhasil dibuat. Progres tersimpan, coba Lanjutkan lagi.")
            }
        }

        if (done() < total) {
            throw lastError ?: AiException("Baru ${done()} dari $total soal terbentuk. Progres tersimpan, tekan Lanjutkan.")
        }

        val questions = mutableListOf<Question>()
        var number = 1
        for (cat in QuestionCategory.entries) {
            collected.getValue(cat).take(cat.targetCount).forEachIndexed { i, q ->
                questions.add(q.copy(id = "b${batchNumber}_${cat.code.lowercase()}_${i + 1}", number = number++))
            }
        }

        val creator = if (lastModel.isNotEmpty()) "${provider.displayName} • $lastModel" else provider.displayName
        val verifyNote = if (verifyAnswers && verifiedTotal > 0) " • $verifiedTotal soal TWK/TIU terverifikasi" else ""
        val batch = BatchData(
            batchNumber = batchNumber,
            title = "Batch $batchNumber — Tryout SKD HOTS Online",
            sourceRef = "https://rekrutmencpns.id/materi#materi",
            createdBy = "$creator (Online Generator)$verifyNote",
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
        val refs = syllabus.refsFor(quotas.keys)
        if (refs.isNotEmpty()) sb.append("Acuan kisi-kisi resmi SKD 2026 (patuhi cakupannya): ").append(refs).append("\n")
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
