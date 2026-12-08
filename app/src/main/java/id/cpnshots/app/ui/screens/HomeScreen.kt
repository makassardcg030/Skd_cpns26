package id.cpnshots.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import id.cpnshots.app.model.BatchData
import id.cpnshots.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    batches: List<BatchData>,
    apiKey: String,
    isGenerating: Boolean,
    generationProgress: String,
    generationError: String?,
    onStartBatch: (BatchData) -> Unit,
    onViewResult: (BatchData) -> Unit,
    onGenerateNextBatch: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onDismissError: () -> Unit
) {
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var tempKey by remember(apiKey) { mutableStateOf(apiKey) }

    val canCreateNext = batches.isNotEmpty() && batches.last().isCompleted
    val nextBatchNumber = (batches.maxOfOrNull { it.batchNumber } ?: 0) + 1

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CAT SKD CPNS HOTS", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Ref: rekrutmencpns.id/materi • Gemini AI", fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NavyPrimary,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                actions = {
                    IconButton(onClick = { showApiKeyDialog = true }) {
                        Icon(Icons.Default.Key, contentDescription = "Pengaturan API Key Gemini")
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
                                "Pembuat Soal Online: Gemini AI",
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
                                text = if (apiKey.isBlank()) "Status API Key: Belum diatur (Ketuk ikon kunci di kanan atas)" else "Status API Key: Tersimpan & Siap Online",
                                color = if (apiKey.isBlank()) AmberAccent else Color(0xFFB9F6CA),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            items(batches, key = { it.batchNumber }) { batch ->
                BatchCard(
                    batch = batch,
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
                        Text(
                            text = if (canCreateNext) {
                                "Batch sebelumnya sudah selesai! Klik tombol di bawah agar Gemini AI membuat 110 soal HOTS baru secara online."
                            } else {
                                "Terkunci: Selesaikan dan submit seluruh jawaban pada Batch ${batches.lastOrNull()?.batchNumber ?: 1} terlebih dahulu untuk membuka Batch $nextBatchNumber."
                            },
                            fontSize = 13.sp,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                if (apiKey.isBlank()) {
                                    showApiKeyDialog = true
                                } else {
                                    onGenerateNextBatch()
                                }
                            },
                            enabled = canCreateNext && !isGenerating,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (apiKey.isBlank() && canCreateNext) "Atur Gemini API Key & Buat Batch $nextBatchNumber"
                                else "Generate Batch $nextBatchNumber Sekarang"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showApiKeyDialog) {
        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            title = { Text("Pengaturan Gemini API Key", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Masukkan API Key Google Gemini agar aplikasi dapat mengambil soal HOTS baru secara online untuk setiap batch berikutnya. Dapatkan gratis di aistudio.google.com/apikey.",
                        fontSize = 13.sp,
                        color = TextMuted
                    )
                    OutlinedTextField(
                        value = tempKey,
                        onValueChange = { tempKey = it },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveApiKey(tempKey)
                        showApiKeyDialog = false
                    }
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApiKeyDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (isGenerating) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Membuat Batch Baru...", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CircularProgressIndicator(color = NavyPrimary)
                    Spacer(Modifier.height(16.dp))
                    Text(generationProgress, fontSize = 14.sp, color = TextDark)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Mohon tunggu, Gemini sedang menyusun 110 soal HOTS berbeda...",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            },
            confirmButton = {}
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

@Composable
private fun BatchCard(
    batch: BatchData,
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
                        Text("Ulangi", fontSize = 13.sp)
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
                        Text("Mulai Kerjakan Batch ${batch.batchNumber}")
                    }
                }
            }
        }
    }
}
