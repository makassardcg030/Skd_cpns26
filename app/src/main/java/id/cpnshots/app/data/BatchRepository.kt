package id.cpnshots.app.data

import android.content.Context
import id.cpnshots.app.model.AiProvider
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.model.QuestionOption
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class BatchRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("cpns_hots_prefs", Context.MODE_PRIVATE)
    private val storageFile = File(context.filesDir, "batches_v1.json")

    fun getSelectedProvider(): AiProvider {
        val id = prefs.getString("selected_provider", AiProvider.GEMINI.id) ?: AiProvider.GEMINI.id
        return AiProvider.fromId(id)
    }

    fun saveSelectedProvider(provider: AiProvider) {
        prefs.edit().putString("selected_provider", provider.id).apply()
    }

    fun getApiKey(provider: AiProvider): String {
        val keyName = when (provider) {
            AiProvider.GEMINI -> "gemini_api_key"
            AiProvider.GROQ -> "groq_api_key"
            AiProvider.OPENROUTER -> "openrouter_api_key"
        }
        return prefs.getString(keyName, "") ?: ""
    }

    fun saveApiKey(provider: AiProvider, key: String) {
        val keyName = when (provider) {
            AiProvider.GEMINI -> "gemini_api_key"
            AiProvider.GROQ -> "groq_api_key"
            AiProvider.OPENROUTER -> "openrouter_api_key"
        }
        prefs.edit().putString(keyName, key.trim()).apply()
    }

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
        val arr = JSONArray()
        batches.forEach { arr.put(serializeBatch(it)) }
        storageFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun loadInitialAssetBatch(): BatchData {
        val raw = context.assets.open("batch_1.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseBatch(JSONObject(raw))
    }

    private fun parseBatch(obj: JSONObject): BatchData {
        val questionsArr = obj.getJSONArray("questions")
        val questions = (0 until questionsArr.length()).map { idx ->
            val qObj = questionsArr.getJSONObject(idx)
            val optsArr = qObj.getJSONArray("options")
            val options = (0 until optsArr.length()).map { oIdx ->
                val oObj = optsArr.getJSONObject(oIdx)
                QuestionOption(
                    label = oObj.getString("label"),
                    text = oObj.getString("text"),
                    score = oObj.getInt("score")
                )
            }
            Question(
                id = qObj.getString("id"),
                number = qObj.getInt("number"),
                category = QuestionCategory.fromCode(qObj.getString("category")),
                subtopic = qObj.optString("subtopic", ""),
                text = qObj.getString("text"),
                options = options,
                explanation = qObj.getString("explanation")
            )
        }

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
        batch.questions.forEach { q ->
            val qObj = JSONObject()
            qObj.put("id", q.id)
            qObj.put("number", q.number)
            qObj.put("category", q.category.code)
            qObj.put("subtopic", q.subtopic)
            qObj.put("text", q.text)
            qObj.put("explanation", q.explanation)
            val oArr = JSONArray()
            q.options.forEach { opt ->
                val oObj = JSONObject()
                oObj.put("label", opt.label)
                oObj.put("text", opt.text)
                oObj.put("score", opt.score)
                oArr.put(oObj)
            }
            qObj.put("options", oArr)
            qArr.put(qObj)
        }
        obj.put("questions", qArr)
        return obj
    }
}
