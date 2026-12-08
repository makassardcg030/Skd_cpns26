package id.cpnshots.app.ui.screens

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
import id.cpnshots.app.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizScreen(
    batch: BatchData,
    onBack: () -> Unit,
    onSubmit: (Map<String, Int>) -> Unit
) {
    val questions = batch.questions
    var currentIndex by remember { mutableIntStateOf(0) }
    val answers = remember { mutableStateMapOf<String, Int>().apply { putAll(batch.userAnswers) } }
    var selectedTab by remember { mutableStateOf<QuestionCategory?>(null) }
    var showNavGrid by remember { mutableStateOf(false) }
    var showSubmitConfirm by remember { mutableStateOf(false) }
    var remainingSeconds by remember { mutableIntStateOf(100 * 60) }

    LaunchedEffect(Unit) {
        while (remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds--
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
                            Text("Sisa Waktu: $timeText", fontSize = 12.sp)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { showNavGrid = true }) {
                        Icon(Icons.Default.GridView, contentDescription = "Navigasi Soal")
                    }
                    TextButton(onClick = { showSubmitConfirm = true }) {
                        Text("SUBMIT", color = AmberAccent, fontWeight = FontWeight.Bold)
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
            Surface(shadowElevation = 8.dp, color = CardBg) {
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
                                .clickable { answers[currentQuestion.id] = optIdx }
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
