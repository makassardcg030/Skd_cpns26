package id.cpnshots.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import id.cpnshots.app.model.BatchData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.OffsetDateTime

/**
 * Salinan "versi analisis" sebuah batch: soal, opsi, kunci, pembahasan, dan statistik pola tebakan.
 * TANPA jawaban/skor pengguna. Disimpan otomatis begitu batch selesai dibuat, ke penyimpanan yang bisa
 * dibuka lewat aplikasi File: Download/SKD_Analisis/skd_analisis_batch_<N>.json.
 *
 * Nama berkas hanya bergantung pada nomor batch, jadi membuat ulang batch yang sama MENIMPA berkas lama
 * (tidak menumpuk). Android 10+ memakai MediaStore (tanpa izin tambahan); Android 8-9 memakai folder
 * khusus aplikasi: Android/data/id.cpnshots.app/files/SKD_Analisis/.
 */
object AnalysisExport {
    private const val FOLDER = "SKD_Analisis"
    private val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER"

    fun fileName(batchNumber: Int) = "skd_analisis_batch_$batchNumber.json"

    /** Mengembalikan lokasi berkas untuk ditampilkan ke pengguna, atau null bila gagal (tidak pernah melempar). */
    fun save(context: Context, batch: BatchData, stats: GenStats? = null): String? = try {
        val bytes = buildJson(batch, stats).toByteArray(Charsets.UTF_8)
        val name = fileName(batch.batchNumber)
        if (Build.VERSION.SDK_INT >= 29) {
            saveMediaStore(context, name, bytes)
            "$relativePath/$name"
        } else {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, FOLDER).apply { mkdirs() }
            File(dir, name).writeBytes(bytes)
            "Android/data/${context.packageName}/files/$FOLDER/$name"
        }
    } catch (_: Exception) {
        null
    }

    fun buildJson(batch: BatchData, genStats: GenStats? = null): String {
        val stats = AnalysisStats.compute(batch.questions)
        val root = JSONObject()
        root.put("format", "skd-analisis-v1")
        root.put("batch", batch.batchNumber)
        root.put("judul", batch.title)
        root.put("dibuat_oleh", batch.createdBy)
        root.put("jumlah_soal", batch.questions.size)
        root.put("diekspor", OffsetDateTime.now().toString())

        val st = JSONObject()
        stats.forEach { (cat, s) ->
            st.put(cat.code, JSONObject().apply {
                put("jumlah", s.total)
                put("posisi_kunci", JSONObject(s.keyPosition as Map<*, *>))
                put("kunci_terpanjang_murni", s.keyLongest)
                put("kunci_terpanjang_seri", s.keyTied)
                put("cakupan_submateri", JSONObject(s.subtopicCount as Map<*, *>))
                put("asal_soal", JSONObject(s.sourceCount as Map<*, *>))
                put("median_rasio_panjang_kunci_vs_pengecoh", Math.round(s.medianKeyLengthRatio * 100) / 100.0)
                put("pengecoh_berkata_mutlak", s.absoluteWordDistractors)
                put("jumlah_pengecoh", s.distractorTotal)
                s.scoreLengthCorrelation?.let { put("korelasi_skor_panjang_opsi", Math.round(it * 100) / 100.0) }
            })
        }
        root.put("statistik", st)
        genStats?.let { root.put("waktu_pembuatan", timingJson(it)) }

        val arr = JSONArray()
        batch.questions.forEach { q ->
            val key = q.options[AnalysisStats.keyIndex(q)]
            arr.put(JSONObject().apply {
                put("no", q.number)
                put("kategori", q.category.code)
                put("submateri", q.subtopic)
                put("sumber", q.source.ifBlank { "(tidak tercatat)" })
                put("soal", q.text)
                put("opsi", JSONArray().apply {
                    q.options.forEach { o ->
                        put(JSONObject().put("huruf", o.label).put("teks", o.text).put("skor", o.score))
                    }
                })
                put("kunci", key.label)
                put("pembahasan", q.explanation)
            })
        }
        root.put("soal", arr)
        return root.toString(2)
    }

    private fun round1(x: Double) = Math.round(x * 10) / 10.0

    private fun timingJson(g: GenStats): JSONObject {
        val o = JSONObject()
        o.put("catatan", "Terakumulasi dari awal batch, termasuk sesi sebelum pause/lanjutkan (draf lama tanpa catatan dimulai dari sesi terakhir).")
        o.put("jumlah_sesi", g.sessions)
        o.put("total_detik_semua_sesi", round1(g.totalAllSeconds()))
        o.put("total_detik_sesi_terakhir", round1(g.totalSeconds()))
        o.put("tiu_lokal_detik", round1(g.localSeconds))
        o.put("verifikasi", JSONObject().put("panggilan", g.verifyCalls).put("detik_total", round1(g.verifySeconds))
            .put("soal_cocok", g.verified).put("soal_tak_terverifikasi", g.unverified))
        val per = JSONObject()
        g.summaries().forEach { (src, s) ->
            per.put(src, JSONObject().apply {
                put("panggilan", s.calls); put("berhasil", s.ok); put("gagal", s.failed)
                put("detik_rata2_per_panggilan", round1(s.avgSeconds))
                put("detik_per_soal", round1(s.secPerQuestion))
                put("soal_diminta", s.requested); put("soal_diterima", s.accepted)
                if (s.failureNotes.isNotEmpty()) put("alasan_gagal", JSONArray(s.failureNotes))
            })
        }
        o.put("per_sumber", per)
        return o
    }

    private fun saveMediaStore(context: Context, name: String, bytes: ByteArray) {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        val existing = findExisting(context, collection, name)
        if (existing != null) {
            // Menimpa berkas milik aplikasi ini ("wt" = tulis & kosongkan dulu).
            resolver.openOutputStream(existing, "wt")?.use { it.write(bytes) } ?: error("tidak bisa menulis")
            return
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("tidak bisa membuat berkas")
        try {
            resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("tidak bisa menulis")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null) // jangan tinggalkan berkas kosong
            throw e
        }
    }

    /** Cari berkas bernama sama di folder kita yang dibuat aplikasi ini (aplikasi hanya melihat berkas miliknya). */
    private fun findExisting(context: Context, collection: Uri, name: String): Uri? {
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(name),
            null
        )?.use { c ->
            while (c.moveToNext()) {
                if ((c.getString(1) ?: "").trimEnd('/') == relativePath) {
                    return ContentUris.withAppendedId(collection, c.getLong(0))
                }
            }
        }
        return null
    }
}
