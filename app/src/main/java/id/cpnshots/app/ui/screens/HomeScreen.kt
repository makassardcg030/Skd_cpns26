package id.cpnshots.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.cpnshots.app.data.ReferenceText
import id.cpnshots.app.model.AiProvider
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.model.QuizProgress
import id.cpnshots.app.service.GenState
import id.cpnshots.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    batches: List<BatchData>,
    selectedProvider: AiProvider,
    keyReady: Boolean,
    providerLabel: String,
    rotateProviders: Boolean,
    configuredCount: Int,
    onRotateProvidersChange: (Boolean) -> Unit,
    referenceText: String,
    onSaveReference: (String) -> Unit,
    getKeyForProvider: (AiProvider) -> String,
    gen: GenState,
    showGenerationDialog: Boolean,
    draftDone: Int,
    progressByBatch: Map<Int, QuizProgress>,
    verifyAnswers: Boolean,
    onVerifyAnswersChange: (Boolean) -> Unit,
    onStartBatch: (BatchData) -> Unit,
    onViewResult: (BatchData) -> Unit,
    onGenerateNextBatch: () -> Unit,
    onPauseGeneration: () -> Unit,
    onShowGenerationDialog: () -> Unit,
    onHideGenerationDialog: () -> Unit,
    onSaveProviderSettings: (AiProvider, String) -> Unit,
    onDismissError: () -> Unit
) {
    val generationError = gen.error
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showReferenceDialog by remember { mutableStateOf(false) }
    var tempReference by remember(showReferenceDialog) { mutableStateOf(referenceText) }
    var dialogProvider by remember(selectedProvider, showApiKeyDialog) { mutableStateOf(selectedProvider) }
    var tempKey by remember(dialogProvider, showApiKeyDialog) { mutableStateOf(getKeyForProvider(dialogProvider)) }

    val canCreateNext = batches.isNotEmpty() && batches.last().isCompleted
    val nextBatchNumber = (batches.maxOfOrNull { it.batchNumber } ?: 0) + 1

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CAT SKD CPNS HOTS", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Ref: rekrutmencpns.id/materi • $providerLabel", fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NavyPrimary,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                actions = {
                    IconButton(onClick = { showApiKeyDialog = true }) {
                        Icon(Icons.Default.Key, contentDescription = "Pengaturan AI & API Key")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(SurfaceBg)
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = NavyPrimary),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AmberAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Pembuat Soal Online: $providerLabel",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Setiap batch berisi 110 soal HOTS berbeda (TWK 30, TIU 35, TKP 45) mengacu pada kisi-kisi rekrutmencpns.id/materi#materi.",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = Color.White.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = when {
                                    !keyReady -> "API Key $providerLabel: Belum diatur (Ketuk ikon kunci)"
                                    providerLabel.contains(" + ") -> "Rotasi aktif: $providerLabel (bergantian & saling cadangan)"
                                    else -> "API Key $providerLabel: Tersimpan & Siap Online"
                                },
                                color = if (!keyReady) AmberAccent else Color(0xFFB9F6CA),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { showReferenceDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (referenceText.isBlank()) "Tempel kisi-kisi / materi (opsional)"
                                else "Acuan tempelan: ${referenceText.length} karakter (ubah)",
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            items(batches, key = { it.batchNumber }) { batch ->
                BatchCard(
                    batch = batch,
                    progress = progressByBatch[batch.batchNumber],
                    onStart = { onStartBatch(batch) },
                    onViewResult = { onViewResult(batch) }
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (canCreateNext) Color(0xFFE8F5E9) else Color(0xFFECEFF1)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (canCreateNext) Icons.Default.AddCircle else Icons.Default.Lock,
                                contentDescription = null,
                                tint = if (canCreateNext) SuccessGreen else TextMuted
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Buat Batch $nextBatchNumber (Online AI)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = if (canCreateNext) SuccessGreen else TextDark
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        if (gen.running) {
                            RunningPanel(
                                gen = gen,
                                onShowDetail = onShowGenerationDialog,
                                onPause = onPauseGeneration
                            )
                        } else {
                        Text(
                            text = if (canCreateNext && draftDone > 0) {
                                "Draf tersimpan: $draftDone dari ${QuestionCategory.entries.sumOf { it.targetCount }} soal sudah jadi. Lanjutkan tanpa mengulang dari awal."
                            } else if (canCreateNext) {
                                "Batch sebelumnya sudah selesai! Klik tombol di bawah agar $providerLabel membuat 110 soal HOTS baru secara bertahap."
                            } else {
                                "Terkunci: Selesaikan dan submit seluruh jawaban pada Batch ${batches.lastOrNull()?.batchNumber ?: 1} terlebih dahulu untuk membuka Batch $nextBatchNumber."
                            },
                            fontSize = 13.sp,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                if (!keyReady) {
                                    showApiKeyDialog = true
                                } else {
                                    onGenerateNextBatch()
                                }
                            },
                            enabled = canCreateNext,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    !keyReady && canCreateNext -> "Atur API Key & Buat Batch $nextBatchNumber"
                                    draftDone > 0 -> "Lanjutkan Batch $nextBatchNumber ($draftDone/${QuestionCategory.entries.sumOf { it.targetCount }} soal)"
                                    else -> "Generate Batch $nextBatchNumber ($providerLabel)"
                                }
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    if (showReferenceDialog) {
        AlertDialog(
            onDismissRequest = { showReferenceDialog = false },
            title = { Text("Acuan Kisi-kisi / Materi", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        "Cari kisi-kisi atau materi SKD dari sumber resmi (mis. Kepmen PANRB atau BKN), salin teksnya, lalu tempel di sini. " +
                            "Hanya teks (bukan PDF atau gambar). Berlaku untuk pembuatan soal berikutnya.",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                    OutlinedTextField(
                        value = tempReference,
                        onValueChange = { tempReference = it.take(ReferenceText.MAX_CHARS) },
                        label = { Text("Tempel teks di sini") },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "${tempReference.length}/${ReferenceText.MAX_CHARS} karakter",
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                    Text(
                        "Hanya paragraf yang relevan dengan submateri tiap soal yang dikirim ke AI, jadi teks panjang tidak menghabiskan kuota gratis. " +
                            "Pastikan teks berasal dari sumber yang Anda percaya: AI akan mengutamakan isinya.",
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveReference(tempReference)
                    showReferenceDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = {
                Row {
                    if (tempReference.isNotEmpty()) {
                        TextButton(onClick = { tempReference = "" }) { Text("Kosongkan") }
                    }
                    TextButton(onClick = { showReferenceDialog = false }) { Text("Batal") }
                }
            }
        )
    }

    if (showApiKeyDialog) {
        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            title = { Text("Pengaturan AI & API Key", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pilih Penyedia AI Gratis:", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextDark)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiProvider.entries.forEach { provider ->
                            FilterChip(
                                selected = dialogProvider == provider,
                                onClick = {
                                    dialogProvider = provider
                                    tempKey = getKeyForProvider(provider)
                                },
                                label = {
                                    val filled = if (getKeyForProvider(provider).isNotBlank()) " ✓" else ""
                                    Text(provider.displayName + filled, fontSize = 12.sp)
                                }
                            )
                        }
                    }
                    Text(
                        "Dapatkan API Key gratis untuk ${dialogProvider.displayName} di: ${dialogProvider.keyHintUrl}",
                        fontSize = 12.sp,
                        color = BlueSecondary
                    )
                    if (dialogProvider.note.isNotBlank()) {
                        Text(dialogProvider.note, fontSize = 11.sp, color = TextMuted)
                    }
                    OutlinedTextField(
                        value = tempKey,
                        onValueChange = { tempKey = it },
                        label = { Text("API Key ${dialogProvider.displayName}") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Gantian antar penyedia", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextDark)
                            Text(
                                if (configuredCount >= 2) {
                                    "$configuredCount API Key terisi. Soal dibuat bergantian antar penyedia; jika satu gagal/kuota habis, otomatis pindah ke yang lain. Verifikasi dilakukan oleh penyedia lain."
                                } else {
                                    "Isi API Key lebih dari satu penyedia (tanda ✓) agar pembuatan soal bergantian dan saling cadangan."
                                },
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = rotateProviders, onCheckedChange = onRotateProvidersChange)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Verifikasi jawaban (AI kedua)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextDark)
                            Text(
                                "AI kedua menalar & menjawab soal (TWK/TIU/TKP) tanpa melihat kunci, dengan urutan opsi diacak; yang tidak cocok atau ambigu dibuang dan dibuat ulang. Lebih akurat, tapi lebih lama dan boros token.",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = verifyAnswers, onCheckedChange = onVerifyAnswersChange)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveProviderSettings(dialogProvider, tempKey)
                        showApiKeyDialog = false
                    }
                ) {
                    Text("Simpan & Aktifkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApiKeyDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (gen.running && showGenerationDialog) {
        AlertDialog(
            onDismissRequest = onHideGenerationDialog,
            title = { Text("Membuat Batch ${gen.batchNumber}...", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LinearProgressIndicator(
                        progress = { if (gen.total > 0) gen.done.toFloat() / gen.total else 0f },
                        color = NavyPrimary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${gen.done} / ${gen.total} soal", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextDark)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Model: " + (if (gen.model.isNotEmpty()) "${gen.provider} • ${gen.model}" else "memilih model..."),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = NavyPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(gen.message, fontSize = 12.sp, color = TextDark)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Tekan Latar Belakang untuk menutup jendela ini; proses tetap berjalan dan progresnya tampil di notifikasi/status bar. Soal tersimpan otomatis, Jeda kapan saja.",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onHideGenerationDialog,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary)
                ) {
                    Text("Latar Belakang")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onPauseGeneration) {
                    Icon(Icons.Default.Pause, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Jeda")
                }
            }
        )
    }

    if (generationError != null) {
        AlertDialog(
            onDismissRequest = onDismissError,
            title = { Text("Gagal Membuat Soal Online", color = ErrorRed, fontWeight = FontWeight.Bold) },
            text = { Text(generationError, fontSize = 13.sp) },
            confirmButton = {
                Button(onClick = onDismissError) {
                    Text("Tutup")
                }
            }
        )
    }
}

/** Panel ringkas saat pembuatan berjalan di latar belakang: progres, model aktif, tombol Lihat/Jeda. */
@Composable
private fun RunningPanel(
    gen: GenState,
    onShowDetail: () -> Unit,
    onPause: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Sedang dibuat di latar belakang • ${gen.done}/${gen.total} soal",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextDark
        )
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { if (gen.total > 0) gen.done.toFloat() / gen.total else 0f },
            color = NavyPrimary,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (gen.model.isNotEmpty()) "${gen.provider} • ${gen.model}" else "Memilih model...",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = NavyPrimary
        )
        Text(gen.message, fontSize = 12.sp, color = TextMuted)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onShowDetail, modifier = Modifier.weight(1f)) {
                Text("Lihat Detail", fontSize = 13.sp)
            }
            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Jeda", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun BatchCard(
    batch: BatchData,
    progress: QuizProgress?,
    onStart: () -> Unit,
    onViewResult: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    batch.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextDark,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (batch.isCompleted) Color(0xFFE8F5E9) else Color(0xFFFFF8E1),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (batch.isCompleted) "Selesai" else "Aktif",
                        color = if (batch.isCompleted) SuccessGreen else Color(0xFFF57F17),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "TWK 30 • TIU 35 • TKP 45 (Total ${batch.questions.size} Soal HOTS)",
                fontSize = 13.sp,
                color = TextMuted
            )
            Text(
                "Pembuat: ${batch.createdBy}",
                fontSize = 12.sp,
                color = BlueSecondary
            )

            if (batch.isCompleted) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = SurfaceBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Skor Total: ${batch.totalScore}/550", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("TWK ${batch.twkScore} | TIU ${batch.tiuScore} | TKP ${batch.tkpScore}", fontSize = 12.sp, color = TextMuted)
                    }
                }
            }

            if (progress != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = Color(0xFFFFF8E1),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Dijeda • ${progress.answers.size}/${batch.questions.size} terjawab • sisa waktu " +
                            String.format("%02d:%02d", progress.remainingSeconds / 60, progress.remainingSeconds % 60),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFF57F17),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (batch.isCompleted) {
                    Button(
                        onClick = onViewResult,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Nilai & Penjelasan Salah", fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = onStart,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (progress != null) "Lanjutkan" else "Ulangi", fontSize = 13.sp)
                    }
                } else {
                    Button(
                        onClick = onStart,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (progress != null) "Lanjutkan Batch ${batch.batchNumber}"
                            else "Mulai Kerjakan Batch ${batch.batchNumber}"
                        )
                    }
                }
            }
        }
    }
}
