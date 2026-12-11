package id.cpnshots.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewWrongScreen(
    batch: BatchData,
    onBack: () -> Unit
) {
    val wrongQuestions = remember(batch) { batch.getWrongQuestions() }
    var filterCategory by remember { mutableStateOf<QuestionCategory?>(null) }

    val displayed = remember(wrongQuestions, filterCategory) {
        if (filterCategory == null) wrongQuestions
        else wrongQuestions.filter { it.category == filterCategory }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Penjelasan Soal Salah (${wrongQuestions.size})", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NavyPrimary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SurfaceBg)
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filterCategory == null,
                    onClick = { filterCategory = null },
                    label = { Text("Semua (${wrongQuestions.size})", fontSize = 12.sp) }
                )
                QuestionCategory.entries.forEach { cat ->
                    val count = wrongQuestions.count { it.category == cat }
                    FilterChip(
                        selected = filterCategory == cat,
                        onClick = { filterCategory = cat },
                        label = { Text("${cat.code} ($count)", fontSize = 12.sp) }
                    )
                }
            }

            if (displayed.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Tidak ada soal salah di kategori ini!",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = TextDark
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Semua soal yang terjawab benar/optimal (skor 5) tidak menampilkan penjelasan.",
                            fontSize = 13.sp,
                            color = TextMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(displayed, key = { it.id }) { q ->
                        WrongQuestionCard(batch = batch, question = q)
                    }
                }
            }
        }
    }
}

@Composable
private fun WrongQuestionCard(batch: BatchData, question: Question) {
    val selectedIdx = batch.userAnswers[question.id]
    val selectedOption = if (selectedIdx != null) question.options.getOrNull(selectedIdx) else null
    val bestOption = question.options.maxByOrNull { it.score }

    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(color = ErrorRed, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        "No. ${question.number} • ${question.category.code}",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(question.subtopic, fontSize = 12.sp, color = BlueSecondary, fontWeight = FontWeight.SemiBold)
            }

            Text(question.text, fontSize = 14.sp, lineHeight = 20.sp, color = TextDark)

            Surface(
                color = Color(0xFFFFEBEE),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (selectedOption != null) {
                        "Jawaban Anda: ${selectedOption.label}. ${selectedOption.text} (Skor: ${selectedOption.score})"
                    } else {
                        "Jawaban Anda: Tidak Dijawab (Skor: 0)"
                    },
                    fontSize = 13.sp,
                    color = ErrorRed,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(10.dp)
                )
            }

            if (bestOption != null) {
                Surface(
                    color = Color(0xFFE8F5E9),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Jawaban Benar (Skor 5): ${bestOption.label}. ${bestOption.text}",
                        fontSize = 13.sp,
                        color = SuccessGreen,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Surface(
                color = SurfaceBg,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("Penjelasan:", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = NavyPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(question.explanation, fontSize = 13.sp, lineHeight = 19.sp, color = TextDark)
                    if (bestOption != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Kunci yang dipakai penilaian: ${bestOption.label}",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                }
            }
        }
    }
}
