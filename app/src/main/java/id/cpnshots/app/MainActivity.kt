package id.cpnshots.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import id.cpnshots.app.data.BatchRepository
import id.cpnshots.app.model.AiProvider
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.service.GenerationManager
import id.cpnshots.app.service.GenerationService
import id.cpnshots.app.ui.screens.*
import id.cpnshots.app.ui.theme.CPNSHotsTheme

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

        setContent {
            CPNSHotsTheme {
                var batches by remember { mutableStateOf(repository.loadBatches()) }
                var selectedProvider by remember { mutableStateOf(repository.getSelectedProvider()) }
                // Naik setiap pengaturan penyedia/API Key/rotasi berubah, agar status di layar ikut diperbarui.
                var providerTick by remember { mutableIntStateOf(0) }
                val genProviders = remember(providerTick) { repository.getGenerationProviders() }
                val keyReady = genProviders.any { it.apiKey.isNotBlank() }
                val providerLabel = genProviders.joinToString(" + ") { it.provider.shortName }
                val rotateProviders = remember(providerTick) { repository.getRotateProviders() }
                var referenceText by remember { mutableStateOf(repository.getReferenceText()) }
                val configuredCount = remember(providerTick) {
                    AiProvider.entries.count { repository.getApiKey(it).isNotBlank() }
                }
                var currentScreen by remember { mutableStateOf(ScreenState.HOME) }
                var activeBatchNumber by remember { mutableIntStateOf(1) }
                var progressMap by remember { mutableStateOf(repository.loadAllQuizProgress()) }
                var verifyAnswers by remember { mutableStateOf(repository.getVerifyAnswers()) }

                // Pembuatan soal berjalan di GenerationService (latar belakang); UI hanya mengamati statusnya.
                val gen by GenerationManager.state.collectAsState()
                var showGenerationDialog by remember { mutableStateOf(false) }
                var storedDraftDone by remember {
                    mutableIntStateOf(
                        repository.loadDraft((batches.maxOfOrNull { it.batchNumber } ?: 0) + 1)?.questions?.size ?: 0
                    )
                }

                // Setiap proses pembuatan selesai/dijeda/gagal: muat ulang batch & draf dari penyimpanan.
                LaunchedEffect(gen.finishedTick) {
                    batches = repository.loadBatches()
                    storedDraftDone =
                        repository.loadDraft((batches.maxOfOrNull { it.batchNumber } ?: 0) + 1)?.questions?.size ?: 0
                    showGenerationDialog = false
                }

                val startGeneration = {
                    GenerationService.start(this@MainActivity)
                    showGenerationDialog = true
                }
                val notificationPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { _ -> startGeneration() } // tetap jalan walau izin ditolak

                val activeBatch = batches.firstOrNull { it.batchNumber == activeBatchNumber } ?: batches.first()

                when (currentScreen) {
                    ScreenState.HOME -> {
                        HomeScreen(
                            batches = batches,
                            selectedProvider = selectedProvider,
                            keyReady = keyReady,
                            providerLabel = providerLabel,
                            rotateProviders = rotateProviders,
                            configuredCount = configuredCount,
                            referenceText = referenceText,
                            onSaveReference = {
                                repository.saveReferenceText(it)
                                referenceText = repository.getReferenceText()
                            },
                            onRotateProvidersChange = {
                                repository.saveRotateProviders(it)
                                providerTick++
                            },
                            getKeyForProvider = { p -> repository.getApiKey(p) },
                            gen = gen,
                            showGenerationDialog = showGenerationDialog,
                            draftDone = if (gen.running) gen.done else storedDraftDone,
                            progressByBatch = progressMap,
                            verifyAnswers = verifyAnswers,
                            onVerifyAnswersChange = {
                                verifyAnswers = it
                                repository.saveVerifyAnswers(it)
                            },
                            onStartBatch = { batch ->
                                activeBatchNumber = batch.batchNumber
                                currentScreen = ScreenState.QUIZ
                            },
                            onViewResult = { batch ->
                                activeBatchNumber = batch.batchNumber
                                currentScreen = ScreenState.RESULT
                            },
                            onGenerateNextBatch = {
                                val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(
                                        this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                if (needsPermission) {
                                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    startGeneration()
                                }
                            },
                            onPauseGeneration = { GenerationManager.requestPause() },
                            onShowGenerationDialog = { showGenerationDialog = true },
                            onHideGenerationDialog = { showGenerationDialog = false },
                            onSaveProviderSettings = { newProvider, newKey ->
                                selectedProvider = newProvider
                                repository.saveSelectedProvider(newProvider)
                                repository.saveApiKey(newProvider, newKey.trim())
                                providerTick++
                            },
                            onDismissError = { GenerationManager.clearError() }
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
