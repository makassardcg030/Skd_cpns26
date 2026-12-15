package id.cpnshots.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.cpnshots.app.data.AiClient
import id.cpnshots.app.data.AnalysisExport
import id.cpnshots.app.data.AppConfig
import id.cpnshots.app.data.BatchRepository
import id.cpnshots.app.data.GenStats
import id.cpnshots.app.data.ModelResolver
import id.cpnshots.app.data.QuestionGenerator
import id.cpnshots.app.data.Syllabus
import id.cpnshots.app.model.GenProgress
import id.cpnshots.app.model.QuestionCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground service: pembuatan batch tetap berjalan saat aplikasi ditutup/di-background.
 * Notifikasi (ikon di status bar) menampilkan progres x/110 dan model yang sedang dipakai.
 */
class GenerationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                val job = GenerationManager.job
                if (job == null || !job.isActive) stopSelf() else job.cancel()
            }
            else -> startGeneration()
        }
        return START_NOT_STICKY
    }

    private fun startGeneration() {
        ensureChannels()
        // Wajib memanggil startForeground secepat mungkin.
        val first = progressNotification("Menyiapkan pembuatan soal...", "Menghubungkan...", 0, TOTAL)
        ServiceCompat.startForeground(
            this, NOTIF_PROGRESS, first,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )

        if (GenerationManager.job?.isActive == true) return

        val repository = BatchRepository(applicationContext)
        val config = AppConfig.load(applicationContext)
        val syllabus = Syllabus.load(applicationContext)
        val resolver = ModelResolver(
            applicationContext.getSharedPreferences("cpns_hots_models", Context.MODE_PRIVATE),
            config
        )
        val generator = QuestionGenerator(AiClient(config, resolver), resolver, repository, syllabus, config)

        val providers = repository.getGenerationProviders()
        val poolLabel = providers.joinToString(" + ") { it.provider.shortName }
        val batches = repository.loadBatches()
        val batchNumber = (batches.maxOfOrNull { it.batchNumber } ?: 0) + 1
        val initialDone = repository.loadDraft(batchNumber)?.questions?.size ?: 0

        acquireWakeLock()
        GenerationManager.begin(batchNumber, poolLabel, initialDone, TOTAL)

        var resultTitle = ""
        var resultText = ""

        val job: Job = scope.launch {
            try {
                val genStats = GenStats()
                val newBatch = generator.generateBatch(
                    providers = providers,
                    batchNumber = batchNumber,
                    previousBatches = batches,
                    verifyAnswers = repository.getVerifyAnswers(),
                    onProgress = { p -> onProgress(batchNumber, poolLabel, p) },
                    stats = genStats
                )
                withContext(Dispatchers.IO) { repository.appendBatch(newBatch) } // menulis ulang semua batch: jangan di thread utama
                GenerationManager.end(null)
                // Salinan versi analisis (tanpa jawaban pengguna); menimpa berkas lama bernomor batch sama.
                val savedAt = withContext(Dispatchers.IO) { AnalysisExport.save(applicationContext, newBatch, genStats) }
                resultTitle = "Batch $batchNumber selesai"
                resultText = "${newBatch.questions.size} soal siap dikerjakan (${newBatch.createdBy})." +
                    if (savedAt != null) "\nSalinan analisis: $savedAt" else "\nSalinan analisis gagal disimpan."
            } catch (e: CancellationException) {
                val done = repository.loadDraft(batchNumber)?.questions?.size ?: 0
                GenerationManager.end(null)
                if (scope.coroutineContext[Job]?.isActive == true) {
                    resultTitle = "Pembuatan Batch $batchNumber dijeda"
                    resultText = "$done/$TOTAL soal tersimpan. Buka aplikasi lalu tekan Lanjutkan."
                }
            } catch (e: Exception) {
                val msg = e.message ?: "Terjadi kesalahan saat membuat soal."
                GenerationManager.end(msg)
                val done = repository.loadDraft(batchNumber)?.questions?.size ?: 0
                resultTitle = "Pembuatan Batch $batchNumber terhenti ($done/$TOTAL)"
                resultText = msg
            } finally {
                GenerationManager.job = null
                releaseWakeLock()
                ServiceCompat.stopForeground(this@GenerationService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                if (resultTitle.isNotEmpty()) postResult(resultTitle, resultText)
                stopSelf()
            }
        }
        GenerationManager.job = job
    }

    private fun onProgress(batchNumber: Int, providerName: String, p: GenProgress) {
        GenerationManager.progress(p)
        val title = "Membuat Batch $batchNumber • ${p.done}/${p.total} soal"
        val current = if (p.provider.isNotEmpty()) p.provider else providerName
        val modelLine = if (p.model.isNotEmpty()) "$current • ${p.model}" else current
        val pool = if (providerName.contains(" + ")) "Rotasi: $providerName\n" else ""
        val text = modelLine + "\n" + pool + p.message
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_PROGRESS, progressNotification(title, text, p.done, p.total))
    }

    private fun progressNotification(title: String, text: String, done: Int, total: Int): Notification {
        val pause = PendingIntent.getService(
            this, 1,
            Intent(this, GenerationService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CH_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text.lineSequence().firstOrNull() ?: text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText("$done/$total")
            .setProgress(total, done, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())
            .addAction(android.R.drawable.ic_media_pause, "Jeda", pause)
            .build()
    }

    private fun postResult(title: String, text: String) {
        val n = NotificationCompat.Builder(this, CH_RESULT)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_RESULT, n)
    }

    private fun openAppIntent(): PendingIntent {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?.apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK }
            ?: Intent()
        return PendingIntent.getActivity(
            this, 0, launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "Progres pembuatan soal", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Menampilkan progres dan model AI saat soal dibuat di latar belakang"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RESULT, "Hasil pembuatan soal", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Pemberitahuan saat batch soal selesai, dijeda, atau gagal"
            }
        )
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cpnshots:generation").apply {
                acquire(60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "id.cpnshots.app.action.START_GENERATION"
        const val ACTION_PAUSE = "id.cpnshots.app.action.PAUSE_GENERATION"
        private const val CH_PROGRESS = "generation_progress"
        private const val CH_RESULT = "generation_result"
        private const val NOTIF_PROGRESS = 1001
        private const val NOTIF_RESULT = 1002
        private val TOTAL = QuestionCategory.entries.sumOf { it.targetCount }

        fun start(context: Context) {
            val intent = Intent(context, GenerationService::class.java).setAction(ACTION_START)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }
    }
}
