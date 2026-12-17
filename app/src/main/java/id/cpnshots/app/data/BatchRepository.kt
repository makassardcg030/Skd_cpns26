package id.cpnshots.app.data

import android.content.Context
import id.cpnshots.app.model.AiProvider
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.DraftBatch
import id.cpnshots.app.model.ProviderKey
import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.model.QuestionOption
import id.cpnshots.app.model.QuizProgress
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class BatchRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("cpns_hots_prefs", Context.MODE_PRIVATE)
    private val storageFile = File(context.filesDir, "batches_v1.json")
    private val draftFile = File(context.filesDir, "draft_batch_v1.json")

    fun getSelectedProvider(): AiProvider {
        val id = prefs.getString("selected_provider", AiProvider.GEMINI.id) ?: AiProvider.GEMINI.id
        return AiProvider.fromId(id)
    }

    fun saveSelectedProvider(provider: AiProvider) {
        prefs.edit().putString("selected_provider", provider.id).apply()
    }

    fun getApiKey(provider: AiProvider): String {
        return prefs.getString(keyName(provider), "") ?: ""
    }

    fun saveApiKey(provider: AiProvider, key: String) {
        prefs.edit().putString(keyName(provider), key.trim()).apply()
    }

    /** Acuan kisi-kisi/materi yang ditempel pengguna (opsional). Dibersihkan & dibatasi panjangnya saat disimpan. */
    fun getReferenceText(): String = prefs.getString("reference_text", "") ?: ""

    fun saveReferenceText(raw: String) {
        prefs.edit().putString("reference_text", ReferenceText.sanitize(raw)).apply()
    }

    /** Rotasi penyedia: bila beberapa API Key terisi, potongan soal dibuat bergantian antar penyedia. */
    fun getRotateProviders(): Boolean = prefs.getBoolean("rotate_providers", true)

    fun saveRotateProviders(enabled: Boolean) {
        prefs.edit().putBoolean("rotate_providers", enabled).apply()
    }

    /**
     * Daftar penyedia yang dipakai membuat soal. Rotasi aktif (bawaan) -> SEMUA penyedia yang API Key-nya terisi,
     * penyedia terpilih di urutan pertama. Rotasi mati / belum ada key -> hanya penyedia terpilih.
     */
    fun getGenerationProviders(): List<ProviderKey> {
        val selected = getSelectedProvider()
        val configured = AiProvider.entries.mapNotNull { p ->
            getApiKey(p).trim().takeIf { it.isNotEmpty() }?.let { ProviderKey(p, it) }
        }
        if (getRotateProviders() && configured.isNotEmpty()) {
            return configured.sortedBy { if (it.provider == selected) 0 else 1 }
        }
        return listOf(ProviderKey(selected, getApiKey(selected).trim()))
    }

    /** Verifikasi jawaban TWK/TIU oleh AI kedua (lebih akurat, sedikit lebih lama & lebih banyak token). */
    fun getVerifyAnswers(): Boolean = prefs.getBoolean("verify_answers", true)

    fun saveVerifyAnswers(enabled: Boolean) {
        prefs.edit().putBoolean("verify_answers", enabled).apply()
    }

    private fun keyName(provider: AiProvider) = when (provider) {
        AiProvider.GEMINI -> "gemini_api_key"
        AiProvider.GROQ -> "groq_api_key"
        AiProvider.OPENROUTER -> "openrouter_api_key"
        AiProvider.MISTRAL -> "mistral_api_key"
        AiProvider.ZAI -> "zai_api_key"
        AiProvider.NVIDIA -> "nvidia_api_key"
    }

    // ---------- Batch ----------

    fun loadBatches(): List<BatchData> {
        if (!storageFile.exists()) {
            val initialBatch = loadInitialAssetBatch()
            val list = listOf(initialBatch)
            saveBatches(list)
            return list
        }
        return try {
            val raw = storageFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            (0 until arr.length()).map { parseBatch(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            val initialBatch = loadInitialAssetBatch()
            listOf(initialBatch)
        }
    }

    fun saveBatches(batches: List<BatchData>) {
        synchronized(LOCK) {
            val arr = JSONArray()
            batches.forEach { arr.put(serializeBatch(it)) }
            writeAtomic(storageFile, arr.toString())
        }
    }

    /**
     * Dipakai service latar belakang: memuat daftar TERBARU lalu menambahkan batch baru,
     * sehingga skor ujian yang disimpan layar lain selama pembuatan tidak tertimpa.
     */
    fun appendBatch(batch: BatchData) {
        synchronized(LOCK) {
            val current = loadBatches()
            if (current.any { it.batchNumber == batch.batchNumber }) return
            saveBatches(current + batch)
        }
    }

    companion object {
        private val LOCK = Any()
    }

    // ---------- Draf pembuatan batch (bertahap) ----------

    fun loadDraft(batchNumber: Int): DraftBatch? {
        if (!draftFile.exists()) return null
        return try {
            val obj = JSONObject(draftFile.readText(Charsets.UTF_8))
            if (obj.getInt("batchNumber") != batchNumber) return null
            val arr = obj.getJSONArray("questions")
            DraftBatch(batchNumber, (0 until arr.length()).map { questionFromJson(arr.getJSONObject(it)) }, obj.optString("stats", ""))
        } catch (_: Exception) {
            null
        }
    }

    fun saveDraft(draft: DraftBatch) {
        val obj = JSONObject()
        obj.put("batchNumber", draft.batchNumber)
        val arr = JSONArray()
        draft.questions.forEach { arr.put(questionToJson(it)) }
        obj.put("questions", arr)
        if (draft.stats.isNotEmpty()) obj.put("stats", draft.stats)
        writeAtomic(draftFile, obj.toString())
    }

    fun clearDraft() {
        if (draftFile.exists()) draftFile.delete()
    }

    // ---------- Progres ujian (pause / lanjutkan) ----------

    fun saveQuizProgress(p: QuizProgress) {
        val obj = JSONObject()
        obj.put("batchNumber", p.batchNumber)
        obj.put("currentIndex", p.currentIndex)
        obj.put("remainingSeconds", p.remainingSeconds)
        obj.put("savedAt", p.savedAt)
        val ans = JSONObject()
        p.answers.forEach { (k, v) -> ans.put(k, v) }
        obj.put("answers", ans)
        prefs.edit().putString("quiz_progress_${p.batchNumber}", obj.toString()).apply()
    }

    fun clearQuizProgress(batchNumber: Int) {
        prefs.edit().remove("quiz_progress_$batchNumber").apply()
    }

    fun loadAllQuizProgress(): Map<Int, QuizProgress> {
        val out = mutableMapOf<Int, QuizProgress>()
        prefs.all.forEach { (k, v) ->
            if (k.startsWith("quiz_progress_") && v is String) {
                try {
                    val o = JSONObject(v)
                    val ansObj = o.optJSONObject("answers")
                    val answers = mutableMapOf<String, Int>()
                    if (ansObj != null) {
                        val keys = ansObj.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            answers[key] = ansObj.getInt(key)
                        }
                    }
                    val p = QuizProgress(
                        batchNumber = o.getInt("batchNumber"),
                        answers = answers,
                        currentIndex = o.optInt("currentIndex", 0),
                        remainingSeconds = o.optInt("remainingSeconds", 100 * 60),
                        savedAt = o.optLong("savedAt", 0L)
                    )
                    out[p.batchNumber] = p
                } catch (_: Exception) {
                }
            }
        }
        return out
    }

    // ---------- Internal ----------

    private fun writeAtomic(file: File, text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun loadInitialAssetBatch(): BatchData {
        val raw = context.assets.open("batch_1.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseBatch(JSONObject(raw))
    }

    private fun questionFromJson(qObj: JSONObject): Question {
        val optsArr = qObj.getJSONArray("options")
        val options = (0 until optsArr.length()).map { oIdx ->
            val oObj = optsArr.getJSONObject(oIdx)
            QuestionOption(
                label = oObj.getString("label"),
                text = oObj.getString("text"),
                score = oObj.getInt("score")
            )
        }
        return Question(
            id = qObj.getString("id"),
            number = qObj.getInt("number"),
            category = QuestionCategory.fromCode(qObj.getString("category")),
            subtopic = qObj.optString("subtopic", ""),
            text = qObj.getString("text"),
            options = options,
            explanation = qObj.getString("explanation"),
            source = qObj.optString("source", "")
        )
    }

    private fun questionToJson(q: Question): JSONObject {
        val qObj = JSONObject()
        qObj.put("id", q.id)
        qObj.put("number", q.number)
        qObj.put("category", q.category.code)
        qObj.put("subtopic", q.subtopic)
        qObj.put("text", q.text)
        qObj.put("explanation", q.explanation)
        if (q.source.isNotEmpty()) qObj.put("source", q.source)
        val oArr = JSONArray()
        q.options.forEach { opt ->
            val oObj = JSONObject()
            oObj.put("label", opt.label)
            oObj.put("text", opt.text)
            oObj.put("score", opt.score)
            oArr.put(oObj)
        }
        qObj.put("options", oArr)
        return qObj
    }

    private fun parseBatch(obj: JSONObject): BatchData {
        val questionsArr = obj.getJSONArray("questions")
        val questions = (0 until questionsArr.length()).map { questionFromJson(questionsArr.getJSONObject(it)) }

        val answersObj = obj.optJSONObject("userAnswers")
        val userAnswers = mutableMapOf<String, Int>()
        if (answersObj != null) {
            val keys = answersObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                userAnswers[k] = answersObj.getInt(k)
            }
        }

        return BatchData(
            batchNumber = obj.getInt("batchNumber"),
            title = obj.getString("title"),
            sourceRef = obj.optString("sourceRef", "https://rekrutmencpns.id/materi#materi"),
            createdBy = obj.optString("createdBy", "Gemini AI"),
            questions = questions,
            userAnswers = userAnswers,
            isCompleted = obj.optBoolean("isCompleted", false),
            twkScore = obj.optInt("twkScore", 0),
            tiuScore = obj.optInt("tiuScore", 0),
            tkpScore = obj.optInt("tkpScore", 0),
            totalScore = obj.optInt("totalScore", 0)
        )
    }

    private fun serializeBatch(batch: BatchData): JSONObject {
        val obj = JSONObject()
        obj.put("batchNumber", batch.batchNumber)
        obj.put("title", batch.title)
        obj.put("sourceRef", batch.sourceRef)
        obj.put("createdBy", batch.createdBy)
        obj.put("isCompleted", batch.isCompleted)
        obj.put("twkScore", batch.twkScore)
        obj.put("tiuScore", batch.tiuScore)
        obj.put("tkpScore", batch.tkpScore)
        obj.put("totalScore", batch.totalScore)

        val ansObj = JSONObject()
        batch.userAnswers.forEach { (k, v) -> ansObj.put(k, v) }
        obj.put("userAnswers", ansObj)

        val qArr = JSONArray()
        batch.questions.forEach { qArr.put(questionToJson(it)) }
        obj.put("questions", qArr)
        return obj
    }
}
