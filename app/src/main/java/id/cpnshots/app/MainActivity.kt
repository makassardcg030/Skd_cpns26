package id.cpnshots.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import id.cpnshots.app.data.AiClient
import id.cpnshots.app.data.AppConfig
import id.cpnshots.app.data.BatchRepository
import id.cpnshots.app.data.ModelResolver
import id.cpnshots.app.data.QuestionGenerator
import id.cpnshots.app.data.Syllabus
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.ui.screens.*
import id.cpnshots.app.ui.theme.CPNSHotsTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class ScreenState {
    HOME, QUIZ, RESULT, REVIEW_WRONG
}

class MainActivity : ComponentActivity() {

    // Naik setiap aplikasi masuk background; ujian yang sedang berjalan otomatis dijeda.
    private var stopSignal by mutableIntStateOf(0)

    override fun onStop() {
        super.onStop()
        stopSignal++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = BatchRepository(applicationContext)
        val config = AppConfig.load(applicationContext)
        val syllabus = Syllabus.load(applicationContext)
        val resolver = ModelResolver(
            applicationContext.getSharedPreferences("cpns_hots_models", MODE_PRIVATE),
            config
        )
        val generator = QuestionGenerator(AiClient(config, resolver), resolver, repository, syllabus, config)
        val totalQuestions = QuestionCategory.entries.sumOf { it.targetCount }

        setContent {
            CPNSHotsTheme {
                val scope = rememberCoroutineScope()
                var batches by remember { mutableStateOf(repository.loadBatches()) }
                var selectedProvider by remember { mutableStateOf(repository.getSelectedProvider()) }
                var apiKey by remember { mutableStateOf(repository.getApiKey(selectedProvider)) }
                var currentScreen by remember { mutableStateOf(ScreenState.HOME) }
                var activeBatchNumber by remember { mutableIntStateOf(1) }
                var progressMap by remember { mutableStateOf(repository.loadAllQuizProgress()) }

                var isGenerating by remember { mutableStateOf(false) }
                var generationProgress by remember { mutableStateOf("") }
                var generationDone by remember { mutableIntStateOf(0) }
                var generationError by remember { mutableStateOf<String?>(null) }
                var generationJob by remember { mutableStateOf<Job?>(null) }
                var draftDone by remember {
                    mutableIntStateOf(
                        repository.loadDraft((batches.maxOfOrNull { it.batchNumber } ?: 0) + 1)?.questions?.size ?: 0
                    )
                }

                val activeBatch = batches.firstOrNull { it.batchNumber == activeBatchNumber } ?: batches.first()

                when (currentScreen) {
                    ScreenState.HOME -> {
                        HomeScreen(
                            batches = batches,
                            selectedProvider = selectedProvider,
                            apiKey = apiKey,
                            getKeyForProvider = { p -> repository.getApiKey(p) },
                            isGenerating = isGenerating,
                            generationProgress = generationProgress,
                            generationDone = generationDone,
                            generationTotal = totalQuestions,
                            draftDone = draftDone,
                            progressByBatch = progressMap,
                            generationError = generationError,
                            onStartBatch = { batch ->
                                activeBatchNumber = batch.batchNumber
                                currentScreen = ScreenState.QUIZ
                            },
                            onViewResult = { batch ->
                                activeBatchNumber = batch.batchNumber
                                currentScreen = ScreenState.RESULT
                            },
                            onGenerateNextBatch = {
                                val nextNum = (batches.maxOfOrNull { it.batchNumber } ?: 0) + 1
                                isGenerating = true
                                generationDone = draftDone
                                generationProgress = "Menghubungkan ke ${selectedProvider.displayName}..."
                                generationJob = scope.launch {
                                    try {
                                        val newBatch = generator.generateBatch(
                                            provider = selectedProvider,
                                            apiKey = apiKey,
                                            batchNumber = nextNum,
                                            previousBatches = batches,
                                            onProgress = { p ->
                                                generationDone = p.done
                                                draftDone = p.done
                                                generationProgress = p.message
                                            }
                                        )
                                        val updated = batches + newBatch
                                        batches = updated
                                        repository.saveBatches(updated)
                                        draftDone = 0
                                    } catch (e: CancellationException) {
                                        // Dijeda pengguna: draf sudah tersimpan, bisa dilanjutkan.
                                        throw e
                                    } catch (e: Exception) {
                                        generationError = e.message
                                            ?: "Terjadi kesalahan saat menghubungi ${selectedProvider.displayName}."
                                    } finally {
                                        isGenerating = false
                                        generationJob = null
                                        draftDone = repository.loadDraft(nextNum)?.questions?.size ?: 0
                                    }
                                }
                            },
                            onPauseGeneration = { generationJob?.cancel() },
                            onSaveProviderSettings = { newProvider, newKey ->
                                selectedProvider = newProvider
                                apiKey = newKey.trim()
                                repository.saveSelectedProvider(newProvider)
                                repository.saveApiKey(newProvider, apiKey)
                            },
                            onDismissError = { generationError = null }
                        )
                    }

                    ScreenState.QUIZ -> {
                        QuizScreen(
                            batch = activeBatch,
                            initialProgress = progressMap[activeBatch.batchNumber],
                            stopSignal = stopSignal,
                            onProgressChange = { p ->
                                repository.saveQuizProgress(p)
                                progressMap = progressMap + (p.batchNumber to p)
                            },
                            onBack = { currentScreen = ScreenState.HOME },
                            onSubmit = { submittedAnswers ->
                                val scoredBatch = calculateScores(activeBatch, submittedAnswers)
                                val updated = batches.map {
                                    if (it.batchNumber == scoredBatch.batchNumber) scoredBatch else it
                                }
                                batches = updated
                                repository.saveBatches(updated)
                                repository.clearQuizProgress(scoredBatch.batchNumber)
                                progressMap = progressMap - scoredBatch.batchNumber
                                currentScreen = ScreenState.RESULT
                            }
                        )
                    }

                    ScreenState.RESULT -> {
                        ResultScreen(
                            batch = activeBatch,
                            onReviewWrong = { currentScreen = ScreenState.REVIEW_WRONG },
                            onBackHome = { currentScreen = ScreenState.HOME }
                        )
                    }

                    ScreenState.REVIEW_WRONG -> {
                        ReviewWrongScreen(
                            batch = activeBatch,
                            onBack = { currentScreen = ScreenState.RESULT }
                        )
                    }
                }
            }
        }
    }

    private fun calculateScores(batch: BatchData, answers: Map<String, Int>): BatchData {
        var twk = 0
        var tiu = 0
        var tkp = 0
        batch.questions.forEach { q ->
            val selected = answers[q.id]
            val pts = if (selected != null) q.options.getOrNull(selected)?.score ?: 0 else 0
            when (q.category) {
                QuestionCategory.TWK -> twk += pts
                QuestionCategory.TIU -> tiu += pts
                QuestionCategory.TKP -> tkp += pts
            }
        }
        return batch.copy(
            userAnswers = answers,
            isCompleted = true,
            twkScore = twk,
            tiuScore = tiu,
            tkpScore = tkp,
            totalScore = twk + tiu + tkp
        )
    }
}
