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

