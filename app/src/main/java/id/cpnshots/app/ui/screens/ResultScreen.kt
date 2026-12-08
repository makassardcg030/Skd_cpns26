package id.cpnshots.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    batch: BatchData,
    onReviewWrong: () -> Unit,
    onBackHome: () -> Unit
) {
    val wrongCount = batch.getWrongQuestions().size
    val correctCount = batch.questions.size - wrongCount
    val passedAll = batch.isPassedAllThresholds()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Hasil Batch ${batch.batchNumber}", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackHome) {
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (passedAll) SuccessGreen else Color(0xFFB71C1C)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (passedAll) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (passedAll) "MEMENUHI AMBANG BATAS SKD" else "BELUM MEMENUHI AMBANG BATAS",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${batch.totalScore} / 550",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 36.sp
                    )
                    Text(
                        text = "Benar/Optimal: $correctCount soal • Salah/Suboptimal: $wrongCount soal",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 13.sp
                    )
                }
            }

            SubtestScoreCard("TWK (Tes Wawasan Kebangsaan)", batch.twkScore, QuestionCategory.TWK.maxScore, QuestionCategory.TWK.passingGrade)
            SubtestScoreCard("TIU (Tes Intelegensi Umum)", batch.tiuScore, QuestionCategory.TIU.maxScore, QuestionCategory.TIU.passingGrade)
            SubtestScoreCard("TKP (Tes Karakteristik Pribadi)", batch.tkpScore, QuestionCategory.TKP.maxScore, QuestionCategory.TKP.passingGrade)

            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFFF57F17))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Penjelasan hanya tersedia untuk soal yang terjawab salah (atau skor < 5 pada TKP). Jika jawaban Anda sudah benar/optimal, tidak ada penjelasan yang ditampilkan.",
                        fontSize = 13.sp,
                        color = TextDark,
                        lineHeight = 18.sp
                    )
                }
            }

            Button(
                onClick = onReviewWrong,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Lihat Penjelasan Soal yang Salah ($wrongCount)", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onBackHome,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Kembali ke Daftar Batch (Buka Batch Baru)")
            }
        }
    }
}

@Composable
private fun SubtestScoreCard(title: String, score: Int, maxScore: Int, passingGrade: Int) {
    val passed = score >= passingGrade
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextDark)
                Text("Ambang Batas: $passingGrade", fontSize = 12.sp, color = TextMuted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "$score / $maxScore",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (passed) SuccessGreen else ErrorRed
                )
                Text(
                    if (passed) "Lulus PG" else "Di bawah PG",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (passed) SuccessGreen else ErrorRed
                )
            }
        }
    }
}
