# CAT SKD CPNS HOTS — Aplikasi Android (Batch & Online Gemini AI)

Aplikasi latihan **CAT SKD CPNS HOTS** berbasis Android (Kotlin + Jetpack Compose) yang mengacu pada kisi-kisi **TWK, TIU, dan TKP** dari `https://rekrutmencpns.id/materi#materi` dan KepmenPANRB Nomor 674 Tahun 2026.

## Fitur Utama
1. **Komposisi Soal HOTS Resmi (110 Soal per Batch)**:
   - **TWK**: 30 soal (Nasionalisme, Integritas, Bela Negara, Empat Konsensus Kebangsaan, Bahasa Indonesia)
   - **TIU**: 35 soal (Verbal, Numerik, Figural/Matriks)
   - **TKP**: 45 soal (Pelayanan Publik, Jejaring Kerja, Sosial Budaya, Adaptasi TIK, Profesionalisme, Anti Radikalisme)
2. **Sistem Batch Bertahap & Terkunci**:
   - **Batch 1** tersedia langsung (110 soal HOTS siap dikerjakan).
   - **Batch berikutnya (Batch 2, 3, dst.)** hanya dapat dibuat setelah batch sebelumnya selesai dikerjakan dan di-submit.
3. **Pembuat Soal Online (Gemini AI)**:
   - Terintegrasi langsung dengan Google Gemini API untuk menyusun 110 soal HOTS baru secara online pada setiap batch berikutnya dengan materi yang berbeda dari batch sebelumnya.
   - Masukkan **Gemini API Key** Anda (gratis dari [Google AI Studio](https://aistudio.google.com/apikey)) melalui ikon kunci di kanan atas aplikasi.
4. **Penilaian & Penjelasan Khusus Jawaban Salah**:
   - Menampilkan total skor (`/ 550`), rincian nilai TWK, TIU, TKP, serta status kelulusan ambang batas (`TWK >= 65`, `TIU >= 80`, `TKP >= 166`).
   - Penjelasan/pembahasan **hanya ditampilkan untuk soal yang terjawab salah** (atau belum optimal skor 5 pada TKP). Soal yang dijawab benar tidak menampilkan penjelasan.

## Cara Build APK Otomatis di GitHub
1. Buat repository baru di GitHub.
2. Upload seluruh isi folder proyek ini ke repository tersebut (pastikan folder `.github/workflows/build-apk.yml` ikut ter-upload).
3. Buka tab **Actions** di repository GitHub Anda.
4. Workflow **Build Android APK** akan berjalan otomatis (atau klik **Run workflow**).
5. Setelah selesai, unduh file APK pada bagian **Artifacts** -> `CPNS-HOTS-CAT-App-Debug`.

## Pembaruan: Model Otomatis, Batch Bertahap, Hemat Token, Pause
- **Tanpa hardcode model**: daftar model diambil langsung dari API (Gemini, Groq, OpenRouter), disaring dan diurutkan memakai `app/src/main/assets/model_config.json`. Model yang dihapus (404) otomatis dilewati 24 jam, model yang sibuk (503) dilewati sementara, dan model terakhir yang berhasil dicoba lebih dulu. Untuk mengubah aturan cukup edit JSON tersebut, tanpa ubah kode.
- **Retry cerdas**: 503/429/5xx dicoba ulang dengan exponential backoff + jitter (mengikuti `Retry-After`/`retryDelay`), lalu pindah ke model berikutnya. Error ditampilkan ramah, bukan JSON mentah.
- **Batch bertahap**: 110 soal dibuat per potongan (default 10 soal, atur `chunkSize`). Tiap potongan langsung tersimpan sebagai draf; jika gagal atau dijeda, tombol berubah menjadi **Lanjutkan Batch N (x/110 soal)** tanpa mengulang dari awal.
- **Hemat token**: prompt ringkas, format JSON berkunci pendek, pembahasan maksimal 2 kalimat, `maxOutputTokens` disesuaikan jumlah soal, dan hanya beberapa judul soal lama yang dikirim agar tidak duplikat. Kisi-kisi ada di `assets/syllabus.json`.
- **Menu Pause ujian**: ikon jeda di bar atas (atau tombol Back) menghentikan waktu dan menyembunyikan soal. Jawaban, posisi soal, dan sisa waktu tersimpan, sehingga ujian bisa ditinggal, bahkan aplikasi ditutup, lalu dilanjutkan dari beranda. Ujian otomatis dijeda saat aplikasi masuk background.
- **Jeda pembuatan soal**: dialog pembuatan batch punya tombol **Jeda** dengan progres `x / 110 soal`.

## Pembaruan 2: Latar Belakang, Notifikasi, dan Lebih Cepat
- **Berjalan di latar belakang**: pembuatan soal kini dijalankan oleh *foreground service* (`service/GenerationService.kt`). Di dialog progres tekan **Latar Belakang** untuk menutup jendela; proses tetap berjalan walau aplikasi ditutup atau layar mati. Pada Android 13+ aplikasi meminta izin notifikasi saat pertama kali.
- **Progres di status bar/notifikasi**: ikon muncul di status bar, dan notifikasi menampilkan `Membuat Batch N • x/110 soal`, penyedia + **model yang sedang dipakai**, status terakhir, serta tombol **Jeda**. Hasil akhir (selesai/dijeda/gagal) muncul sebagai notifikasi.
- **Lebih cepat**: potongan soal dibuat **paralel** (`parallel` per penyedia di `model_config.json`: Gemini 3, Groq 2, OpenRouter 2), ukuran potongan 8 soal, timeout permintaan 100 dtk (model lambat langsung dilewati, tidak diulang), retry hanya 2x dengan jeda maksimal 20 dtk, lalu pindah model. Potongan yang gagal tidak menghentikan potongan lain; kekurangannya diisi di putaran berikutnya (`maxRounds`).
- **Thinking dimatikan bertingkat** untuk model Gemini (`thinkingBudget` 0, lalu `thinkingLevel` minimal, lalu tanpa pengaturan) agar tidak membuang waktu dan token.

## Pembaruan 3: Acuan Kisi-kisi Resmi dan Verifikasi Jawaban
- **Acuan materi resmi**: `assets/syllabus.json` kini memuat indikator SKD CPNS 2026 (Kepmen PANRB 674/2026: 110 soal, TWK 30, TIU 35, TKP 45) beserta uraian singkat per submateri dan daftar sumbernya. Uraian submateri yang dipakai potongan itu disisipkan ke prompt (hanya yang relevan, supaya hemat token). Catatan: halaman rekrutmencpns.id tidak dapat dibuka dari lingkungan pengembangan, sehingga acuan diambil dari kisi-kisi BKN yang dimuat media (lihat daftar `sumber` di berkas).
- **Verifikasi jawaban (opsional, bawaan aktif)**: untuk TWK dan TIU, AI kedua (diutamakan model berbeda dari pembuat soal) menjawab soal tanpa melihat kunci. Soal yang jawabannya tidak cocok dibuang dan dibuat ulang pada putaran berikutnya (`maxRounds`). TKP tidak diverifikasi karena berskala 1-5. Jika verifikasi gagal/format tidak terbaca, soal dipertahankan agar proses tidak macet. Saklar ada di dialog pengaturan (ikon kunci). Batch yang terverifikasi ditandai pada `createdBy`.
- Keterbatasan: verifikasi mengurangi kunci jawaban yang salah, tetapi tidak menjamin 100% benar karena penjawab juga AI.


## Pembaruan 4: Kunci Jawaban Lebih Akurat & Rotasi Penyedia AI

- **Penalaran sebelum kunci**: AI wajib menulis penalaran singkat (`w`) *sebelum* menentukan kunci (`a`/`k`), bukan menebak kunci lalu membuat pembahasan yang membenarkannya. Pembahasan diakhiri penanda `Jawaban: X` (TWK/TIU) atau `Terbaik: X; Terburuk: Y` (TKP).
- **Cek konsistensi pembahasan**: bila pembahasan menunjuk opsi berbeda dari kunci, soal dibuang dan dibuat ulang. Penanda dibuang dari teks yang ditampilkan.
- **Verifikasi lebih ketat**: penjawab independen menalar dulu, urutan opsi diacak (menghapus bias posisi), boleh menjawab `-1` untuk soal ambigu/tanpa jawaban pasti (dibuang), dan TKP ikut diverifikasi (`verifyTkp`, `tkpMinScore` di `model_config.json`).
- **Tiga penyedia baru**: Mistral (paket Experiment gratis), Z.AI (hanya model Flash yang gratis; `discover:false` agar model berbayar tidak ikut terpakai; thinking dimatikan lewat `extraBody`), dan NVIDIA NIM (cadangan, ±40 RPM). Semuanya memakai format API OpenAI-compatible dan diatur di `assets/model_config.json`.
- **Istirahatkan penyedia saat kuota habis**: respons kuota harian/saldo habis (429 "per day", 402, "insufficient balance") membuat penyedia itu dilewati untuk sisa sesi, tidak dicoba lagi di tiap potongan. Penyedia terakhir tidak pernah dikeluarkan. Tekan Lanjutkan setelah kuota reset untuk mencoba semuanya lagi.
- **Rotasi penyedia**: bila beberapa API Key terisi (ditandai ✓ di dialog kunci), potongan soal dibuat bergantian Gemini/Groq/OpenRouter. Penyedia yang gagal, kuota habis, atau key-nya ditolak otomatis digantikan penyedia lain. Verifikasi diutamakan oleh penyedia *lain* daripada pembuat soal. Saklar **Gantian antar penyedia** ada di dialog kunci.
- **Acuan tempelan**: di layar Home, tombol *Tempel kisi-kisi / materi* membuka kotak teks. Tempel teks kisi-kisi/materi dari sumber yang Anda percaya (maks 60.000 karakter). Untuk tiap potongan soal, aplikasi memilih hanya paragraf yang paling relevan dengan submateri potongan itu (maks `referenceBudgetChars`, bawaan 1.800 karakter) dan menyisipkannya ke prompt pembuat soal serta ke verifikator. Disimpan di perangkat, tidak diunggah ke mana pun selain ke penyedia AI yang Anda pilih saat membuat soal.
- **Opsi lebih sulit ditebak**: posisi opsi diacak oleh aplikasi (AI cenderung menaruh kunci di B/C), huruf opsi di pembahasan ikut dipetakan, prompt mewajibkan opsi setara panjang, tanpa kata mutlak, dan pengecoh masuk akal. Soal yang opsi benarnya lebih panjang dari `maxKeyLengthRatio` (bawaan 1,5×) rata-rata pengecoh dibuang dan dibuat ulang bila minimal separuh potongan lolos.
- **Salinan analisis otomatis**: begitu semua soal sebuah batch selesai dibuat, aplikasi menyimpan `skd_analisis_batch_<N>.json` ke **Download/SKD_Analisis/** (Android 10+; Android 8–9: `Android/data/id.cpnshots.app/files/SKD_Analisis/`). Isinya soal, opsi, kunci, pembahasan, dan statistik pola tebakan (posisi kunci, kunci terpanjang, kata mutlak, korelasi skor–panjang TKP), tanpa jawaban/skor pengguna. Nama berkas hanya bergantung pada nomor batch, jadi membuat ulang batch yang sama menimpa berkas lama. Lokasinya juga tertera di notifikasi hasil.
- **TIU dibuat kode, bukan AI** (`localTiuSubtopics` di `model_config.json`): berhitung, deret angka, perbandingan kuantitatif, soal cerita, silogisme (diuji semua kemungkinan diagram Venn), analitis (urutan dicari dengan pencacahan), penalaran induktif, dan soal figural bersimbol teks. Kunci dihitung kode sehingga pasti benar dan tidak ambigu; hapus nama submateri dari daftar itu bila ingin kembali memakai AI. Soal TIU buatan AI (bila ada) selalu diverifikasi.
- **Kuota kisi-kisi dipaksa kode**: jatah tiap potongan dihitung dari kebutuhan per submateri (target − terkumpul − sedang dikerjakan), nama submateri dari AI disamakan dengan nama resmi, dan kelebihan dibuang. Pemeriksa otomatis membuang soal yang jelas cacat (teks terlalu pendek, pembahasan mengaku kunci tidak pas, angka kunci tidak muncul di pembahasan, pembahasan menjelaskan opsi selain kunci).
- **Salinan analisis diperkaya**: tiap soal mencatat `sumber` (penyedia • model atau generator lokal); statistik memuat `cakupan_submateri`, `asal_soal`, serta `kunci_terpanjang_murni` dan `kunci_terpanjang_seri` (seri tidak lagi dihitung sebagai "terpanjang").
- **Perbaikan dari analisis Batch 2**: (1) penyaring duplikat generator lokal kini membandingkan teks lengkap termasuk simbol (sebelumnya semua soal figural dianggap kembar sehingga hanya 1–3 yang lolos); (2) soal berteks rusak (aksara Mandarin/Kiril, huruf menempel seperti `pesertaRaster`, karakter `|` liar, bahasa Inggris campur, pembahasan hanya "x.") dibuang, dan model yang ≥50% keluarannya rusak dikeluarkan dari rotasi 24 jam (`markGone`); (3) porsi soal TWK/TKP yang kuncinya satu-satunya opsi terpanjang dibatasi `maxKeyLongestFraction` (bawaan 30%); (4) verifikasi TKP juga memeriksa opsi **terburuk** (skor ≤ `tkpMaxWorstScore`) agar gradasi skor tidak absurd; (5) NVIDIA minimax diturunkan prioritasnya.
- **Lebih cepat & tidak macet**: saat ada penyedia lain sebagai cadangan, kena batas laju/server sibuk TIDAK lagi membuat aplikasi menunggu (model ditandai sibuk dan potongan langsung pindah penyedia); satu penyedia dibatasi `providerBudgetSec` (150 dtk) per panggilan; potongan dibagi menurut KECEPATAN teramati (detik/soal, disimpan lintas sesi) sehingga penyedia lambat kebagian sedikit; potongan diperkecil (`chunkSize` 6) dengan keluaran lebih ringkas.
- **Model yang konsisten tidak sesuai diabaikan**: tiap model dilacak (soal layak vs cacat: teks rusak, pemeriksa otomatis, pembahasan kosong, gugur verifikasi, keluaran tak terbaca). Bila ≥`unreliableMinSamples` soal dan ≥`unreliableBadRatio` cacat, model diblokir `unreliableCooldownHours` jam. Verifikator juga menandai kata yang tidak ada/kalimat tidak wajar.
- **Variasi TIU**: tiap soal lokal dipilih dari beberapa kandidat dengan jenis (templat) yang paling jarang dipakai; kumpulannya saat ini 41 jenis soal. `createdBy` kini dihitung dari sumber tiap soal, sehingga benar juga setelah pause lalu lanjut.
- **Perbaikan "aplikasi tidak merespons" (ANR)**: pembuatan soal TIU lokal (terutama Silogisme yang menghitung semua kemungkinan diagram Venn) sebelumnya berjalan di thread utama. Kini dijalankan di `Dispatchers.Default` dengan batas ~150 ms per soal dan pengecekan pembatalan, dan Silogisme ±5× lebih cepat (topeng daerah di-cache). Penyimpanan batch juga dipindah ke thread I/O.
- **Tindak lanjut analisis Batch 4**: (1) model NVIDIA non-obrolan (`ising-calibration`, keluarga protein/sains, dll.) disaring dari daftar kandidat; (2) soal TKP dengan opsi berawalan kata pasif/negatif ("Menyalahkan…", "Mengabaikan situasi…", "Menghindari…", "Membiarkan…") berskor 4–5 dibuang tanpa perlu verifikasi ("Mengabaikan permintaan/provokasi/tekanan…" dikecualikan); (3) berkas analisis kini memuat `waktu_pembuatan`: total detik sesi, detik TIU lokal, waktu verifikasi, dan per penyedia/model jumlah panggilan, berhasil/gagal (beserta alasan), detik rata-rata, detik per soal, serta soal diminta vs diterima. Hanya sesi terakhir yang tercatat bila pembuatan pernah di-pause.
