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
