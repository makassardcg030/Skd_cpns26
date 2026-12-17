package id.cpnshots.app.model

enum class AiProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    val keyHintUrl: String,
    /** Catatan singkat yang ditampilkan di dialog API Key (syarat/batas kuota gratis). */
    val note: String = ""
) {
    GEMINI("gemini", "Gemini AI", "Gemini", "aistudio.google.com/apikey"),
    GROQ("groq", "Groq (Gratis & Cepat)", "Groq", "console.groq.com/keys"),
    OPENROUTER("openrouter", "OpenRouter (:free)", "OpenRouter", "openrouter.ai/keys", "Kuota gratis kecil (sekitar 50 permintaan/hari tanpa top-up kredit)."),
    MISTRAL("mistral", "Mistral (Gratis)", "Mistral", "console.mistral.ai/api-keys", "Paket Experiment gratis: perlu verifikasi nomor HP dan persetujuan data dipakai melatih model. Batas persisnya ada di konsol Mistral."),
    ZAI("zai", "Z.AI GLM (Gratis)", "Z.AI", "z.ai/manage-apikey/apikey-list", "Hanya model Flash (glm-4.7-flash, glm-4.5-flash) yang gratis; dipakai 1 permintaan sekaligus. Batas persisnya hanya terlihat di konsol Z.AI."),
    NVIDIA("nvidia", "NVIDIA NIM (Gratis)", "NVIDIA", "build.nvidia.com/settings", "Untuk pengembangan/belajar, batas sekitar 40 permintaan/menit; kredit gratis bisa habis. Cocok sebagai cadangan.");

    companion object {
        fun fromId(id: String): AiProvider {
            return entries.firstOrNull { it.id == id } ?: GEMINI
        }
    }
}

/** Pasangan penyedia AI + API Key yang ikut dalam rotasi pembuatan soal. */
data class ProviderKey(val provider: AiProvider, val apiKey: String)

enum class QuestionCategory(
    val code: String,
    val fullName: String,
    val targetCount: Int,
    val maxScore: Int,
    val passingGrade: Int
) {
    TWK("TWK", "Tes Wawasan Kebangsaan", 30, 150, 65),
    TIU("TIU", "Tes Intelegensi Umum", 35, 175, 80),
    TKP("TKP", "Tes Karakteristik Pribadi", 45, 225, 166);

    companion object {
        fun fromCode(code: String): QuestionCategory {
            return entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: TWK
        }
    }
}

data class QuestionOption(
    val label: String,
    val text: String,
    val score: Int
)

data class Question(
    val id: String,
    val number: Int,
    val category: QuestionCategory,
    val subtopic: String,
    val text: String,
    val options: List<QuestionOption>,
    val explanation: String,
    /** Asal soal untuk analisis, mis. "Groq • llama-3.3-70b" atau "Generator lokal (kode)". Kosong = tidak diketahui. */
    val source: String = ""
)

/** Draf batch yang sedang dibuat bertahap (tersimpan per potongan, bisa dilanjutkan setelah dijeda/gagal). */
data class DraftBatch(
    val batchNumber: Int,
    val questions: List<Question>,
    /** Statistik waktu/verifikasi terakumulasi (lihat GenStats.serialize); kosong pada draf lama. */
    val stats: String = ""
)

/** Progres ujian yang dijeda/ditinggal: jawaban, posisi soal, dan sisa waktu. */
data class QuizProgress(
    val batchNumber: Int,
    val answers: Map<String, Int>,
    val currentIndex: Int,
    val remainingSeconds: Int,
    val savedAt: Long
)

data class GenProgress(
    val done: Int,
    val total: Int,
    val message: String,
    val model: String = "",
    val provider: String = ""
)

data class BatchData(
    val batchNumber: Int,
    val title: String,
    val sourceRef: String,
    val createdBy: String,
    val questions: List<Question>,
    val userAnswers: Map<String, Int> = emptyMap(),
    val isCompleted: Boolean = false,
    val twkScore: Int = 0,
    val tiuScore: Int = 0,
    val tkpScore: Int = 0,
    val totalScore: Int = 0
) {
    fun isQuestionCorrect(question: Question): Boolean {
        val selectedIndex = userAnswers[question.id] ?: return false
        val option = question.options.getOrNull(selectedIndex) ?: return false
        return option.score == 5
    }

    fun getSelectedScore(question: Question): Int {
        val selectedIndex = userAnswers[question.id] ?: return 0
        return question.options.getOrNull(selectedIndex)?.score ?: 0
    }

    fun getWrongQuestions(): List<Question> {
        return questions.filter { !isQuestionCorrect(it) }
    }

    fun isPassedAllThresholds(): Boolean {
        return twkScore >= QuestionCategory.TWK.passingGrade &&
            tiuScore >= QuestionCategory.TIU.passingGrade &&
            tkpScore >= QuestionCategory.TKP.passingGrade
    }
}
