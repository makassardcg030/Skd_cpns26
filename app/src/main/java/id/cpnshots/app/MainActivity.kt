package id.cpnshots.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import id.cpnshots.app.data.BatchRepository
import id.cpnshots.app.data.GeminiQuestionGenerator
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.ui.screens.*
import id.cpnshots.app.ui.theme.CPNSHotsTheme
import kotlinx.coroutines.launch

private enum class ScreenState {
    HOME, QUIZ, RESULT, REVIEW_WRONG
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = BatchRepository(applicationContext)
        val generator = GeminiQuestionGenerator()

        setContent {
            CPNSHotsTheme {
                val scope = rememberCoroutineScope()
                var batches by remember { mutableStateOf(repository.loadBatches()) }
                var selectedProvider by remember { mutableStateOf(repository.getSelectedProvider()) }
                var apiKey by remember { mutableStateOf(repository.getApiKey(selectedProvider)) }
                var currentScreen by remember { mutableStateOf(ScreenState.HOME) }
                var activeBatchNumber by remember { mutableIntStateOf(1) }

                var isGenerating by remember { mutableStateOf(false) }
                var generationProgress by remember { mutableStateOf("") }
                var generationError by remember { mutableStateOf<String?>(null) }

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
                                generationProgress = "Menghubungkan ke ${selectedProvider.displayName}..."
                                scope.launch {
                                    val result = generator.generateNewBatch(
                                        provider = selectedProvider,
                                        apiKey = apiKey,
                                        nextBatchNumber = nextNum,
                                        previousBatches = batches,
                                        onProgress = { msg -> generationProgress = msg }
                                    )
                                    isGenerating = false
                                    result.onSuccess { newBatch ->
                                        val updated = batches + newBatch
                                        batches = updated
                                        repository.saveBatches(updated)
                                    }.onFailure { err ->
                                        generationError = err.message ?: "Terjadi kesalahan saat menghubungi ${selectedProvider.displayName}."
                                    }
                                }
                            },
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
                            onBack = { currentScreen = ScreenState.HOME },
                            onSubmit = { submittedAnswers ->
                                val scoredBatch = calculateScores(activeBatch, submittedAnswers)
                                val updated = batches.map {
                                    if (it.batchNumber == scoredBatch.batchNumber) scoredBatch else it
                                }
                                batches = updated
                                repository.saveBatches(updated)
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
