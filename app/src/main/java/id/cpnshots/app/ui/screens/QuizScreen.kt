package id.cpnshots.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.model.QuizProgress
import id.cpnshots.app.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizScreen(
    batch: BatchData,
    initialProgress: QuizProgress?,
    stopSignal: Int,
    onProgressChange: (QuizProgress) -> Unit,
    onBack: () -> Unit,
    onSubmit: (Map<String, Int>) -> Unit
) {
    val questions = batch.questions
    var currentIndex by remember {
        mutableIntStateOf((initialProgress?.currentIndex ?: 0).coerceIn(0, (questions.size - 1).coerceAtLeast(0)))
    }
    val answers = remember {
        mutableStateMapOf<String, Int>().apply { putAll(initialProgress?.answers ?: batch.userAnswers) }
    }
    var selectedTab by remember { mutableStateOf<QuestionCategory?>(null) }
    var showNavGrid by remember { mutableStateOf(false) }
    var showSubmitConfirm by remember { mutableStateOf(false) }
    var remainingSeconds by remember { mutableIntStateOf(initialProgress?.remainingSeconds ?: (100 * 60)) }
    // Melanjutkan ujian yang tersimpan selalu dimulai dalam keadaan DIJEDA.
    var isPaused by remember { mutableStateOf(initialProgress != null) }

    val persist = {
        onProgressChange(
            QuizProgress(
                batchNumber = batch.batchNumber,
                answers = answers.toMap(),
                currentIndex = currentIndex,
                remainingSeconds = remainingSeconds,
                savedAt = System.currentTimeMillis()
            )
        )
    }

    // Timer hanya berjalan saat tidak dijeda; disimpan tiap 5 detik.
    LaunchedEffect(isPaused) {
        while (!isPaused && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds--
            if (remainingSeconds % 5 == 0) persist()
        }
    }

    // Simpan setiap pindah soal.
    LaunchedEffect(currentIndex) { persist() }

    // Aplikasi masuk background (layar mati / pindah app) -> otomatis dijeda & tersimpan.
    val initialStopSignal = remember { stopSignal }
    LaunchedEffect(stopSignal) {
        if (stopSignal != initialStopSignal) {
            isPaused = true
            persist()
        }
    }

    // Tombol back sistem: saat berjalan -> jeda; saat sudah dijeda -> simpan & keluar.
    BackHandler {
        if (isPaused) {
            persist()
            onBack()
        } else {
            isPaused = true
            persist()
        }
    }

    val currentQuestion = questions.getOrNull(currentIndex)
    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    val timeText = String.format("%02d:%02d", minutes, seconds)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Batch ${batch.batchNumber} (${answers.size}/${questions.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPaused) "Dijeda • Sisa $timeText" else "Sisa Waktu: $timeText", fontSize = 12.sp)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        persist()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Simpan & Kembali")
                    }
                },
                actions = {
                    if (!isPaused) {
                        IconButton(onClick = {
                            isPaused = true
                            persist()
                        }) {
                            Icon(Icons.Default.Pause, contentDescription = "Jeda")
                        }
                        IconButton(onClick = { showNavGrid = true }) {
                            Icon(Icons.Default.GridView, contentDescription = "Navigasi Soal")
                        }
                        TextButton(onClick = { showSubmitConfirm = true }) {
                            Text("SUBMIT", color = AmberAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NavyPrimary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        },
        bottomBar = {
            if (!isPaused) Surface(shadowElevation = 8.dp, color = CardBg) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { if (currentIndex > 0) currentIndex-- },
                        enabled = currentIndex > 0
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sebelumnya")
                    }

                    if (currentIndex < questions.lastIndex) {
                        Button(
                            onClick = { currentIndex++ },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary)
                        ) {
                            Text("Selanjutnya")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Button(
                            onClick = { showSubmitConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Selesai & Submit")
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (isPaused) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SurfaceBg)
                    .padding(padding)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.Pause,
                    contentDescription = null,
                    tint = NavyPrimary,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text("Ujian Dijeda", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(8.dp))
                Text("Waktu berhenti. Soal disembunyikan selama jeda.", fontSize = 13.sp, color = TextMuted)
                Spacer(Modifier.height(16.dp))
                Text("Sisa waktu $timeText", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = NavyPrimary)
                Text("${answers.size} dari ${questions.size} soal terjawab", fontSize = 13.sp, color = TextMuted)
                Spacer(Modifier.height(28.dp))
                Button(
                    onClick = { isPaused = false },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Lanjutkan Ujian")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        persist()
                        onBack()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Simpan & Keluar")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Progres tersimpan otomatis. Anda bisa menutup aplikasi dan melanjutkan dari beranda.",
                    fontSize = 12.sp,
                    color = TextMuted
                )
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SurfaceBg)
                .padding(padding)
        ) {
            // Category quick jump tabs (TWK, TIU, TKP)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuestionCategory.entries.forEach { cat ->
                    val isCurrentCat = currentQuestion?.category == cat
                    FilterChip(
                        selected = isCurrentCat,
                        onClick = {
                            selectedTab = cat
                            val firstIdx = questions.indexOfFirst { it.category == cat }
                            if (firstIdx >= 0) currentIndex = firstIdx
                        },
                        label = {
                            val countInCat = questions.count { it.category == cat && answers.containsKey(it.id) }
                            val totalInCat = questions.count { it.category == cat }
                            Text("${cat.code} ($countInCat/$totalInCat)", fontSize = 12.sp)
                        }
                    )
                }
            }

            if (currentQuestion != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(color = NavyPrimary, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "Soal No. ${currentQuestion.number} • ${currentQuestion.category.code}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            currentQuestion.subtopic,
                            fontSize = 12.sp,
                            color = BlueSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = currentQuestion.text,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = TextDark,
                            modifier = Modifier.padding(16.dp)
                        )
                    }

                    currentQuestion.options.forEachIndexed { optIdx, option ->
                        val isSelected = answers[currentQuestion.id] == optIdx
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) Color(0xFFE3F2FD) else CardBg
                            ),
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) NavyPrimary else Color(0xFFE0E6ED)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    answers[currentQuestion.id] = optIdx
                                    persist()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Surface(
                                    color = if (isSelected) NavyPrimary else SurfaceBg,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            option.label,
                                            color = if (isSelected) Color.White else TextDark,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    option.text,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = TextDark,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNavGrid) {
        AlertDialog(
            onDismissRequest = { showNavGrid = false },
            title = { Text("Navigasi Nomor Soal (${answers.size}/${questions.size})", fontWeight = FontWeight.Bold) },
            text = {
                Box(modifier = Modifier.height(340.dp)) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(5),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(questions) { idx, q ->
                            val isAnswered = answers.containsKey(q.id)
                            val isCurrent = idx == currentIndex
                            Surface(
                                color = when {
                                    isCurrent -> AmberAccent
                                    isAnswered -> SuccessGreen
                                    else -> Color(0xFFE0E6ED)
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clickable {
                                        currentIndex = idx
                                        showNavGrid = false
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        "${q.number}",
                                        color = if (isAnswered && !isCurrent) Color.White else TextDark,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNavGrid = false }) {
                    Text("Tutup")
                }
            }
        )
    }

    if (showSubmitConfirm) {
        val unanswered = questions.size - answers.size
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            title = { Text("Submit Seluruh Jawaban?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (unanswered > 0) {
                        "Anda telah menjawab ${answers.size} dari ${questions.size} soal. Masih ada $unanswered soal yang belum dijawab (bernilai 0). Yakin ingin submit sekarang?"
                    } else {
                        "Semua ${questions.size} soal telah dijawab. Submit sekarang untuk melihat nilai dan pembahasan soal yang salah?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSubmitConfirm = false
                        onSubmit(answers.toMap())
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                ) {
                    Text("Ya, Submit")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubmitConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }
}
