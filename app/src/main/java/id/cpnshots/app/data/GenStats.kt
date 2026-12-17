package id.cpnshots.app.data

/**
 * Catatan waktu pembuatan satu batch (murni Kotlin): berapa lama tiap panggilan penyedia, berapa yang berhasil,
 * dan berapa soal yang akhirnya diterima. Disimpan bersama draf sehingga TERAKUMULASI lintas pause/lanjutkan.
 */
class GenStats {
    class Call(val source: String, val requested: Int, val seconds: Double, val ok: Boolean, val note: String) {
        var accepted = 0
    }

    class Summary(
        val calls: Int, val ok: Int, val failed: Int,
        val avgSeconds: Double, val secPerQuestion: Double,
        val requested: Int, val accepted: Int,
        val failureNotes: List<String>
    )

    private val startNs = System.nanoTime()
    private val calls = ArrayList<Call>()
    var localSeconds = 0.0
    var verifyCalls = 0
    var verifySeconds = 0.0
    /** Soal yang cocok dengan verifikator / yang tidak dapat diverifikasi (kumulatif semua sesi). */
    var verified = 0
    var unverified = 0
    /** Detik dari sesi-sesi sebelumnya dan nomor sesi ini (1 = batch dibuat tanpa jeda). */
    var priorSeconds = 0.0
    var sessions = 1

    @Synchronized
    fun record(source: String, requested: Int, seconds: Double, ok: Boolean, note: String = ""): Call {
        val c = Call(source, requested, seconds, ok, note)
        calls.add(c)
        return c
    }

    fun totalSeconds() = (System.nanoTime() - startNs) / 1e9
    fun totalAllSeconds() = priorSeconds + totalSeconds()

    private fun clean(t: String) = t.replace('|', '/').replace('\n', ' ').replace('\r', ' ')

    /** Teks sederhana untuk disimpan di draf (kumulatif sampai saat ini). */
    @Synchronized
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append("S|${totalAllSeconds()}|$sessions|$localSeconds|$verifyCalls|$verifySeconds|$verified|$unverified\n")
        calls.forEach { sb.append("C|${clean(it.source)}|${it.requested}|${it.seconds}|${if (it.ok) 1 else 0}|${it.accepted}|${clean(it.note)}\n") }
        return sb.toString()
    }

    /** Muat catatan dari sesi sebelumnya; sesi ini dihitung sebagai sesi berikutnya. */
    @Synchronized
    fun restore(text: String) {
        for (line in text.lines()) {
            val p = line.split('|')
            try {
                when (p.firstOrNull()) {
                    "S" -> {
                        priorSeconds = p[1].toDouble(); sessions = p[2].toInt() + 1
                        localSeconds = p[3].toDouble(); verifyCalls = p[4].toInt(); verifySeconds = p[5].toDouble()
                        verified = p[6].toInt(); unverified = p[7].toInt()
                    }
                    "C" -> calls.add(Call(p[1], p[2].toInt(), p[3].toDouble(), p[4] == "1", p.getOrElse(6) { "" }).also { it.accepted = p[5].toInt() })
                }
            } catch (_: Exception) { /* baris rusak dilewati */ }
        }
    }

    /** Ringkasan per sumber ("Penyedia • model" untuk yang berhasil, nama penyedia untuk yang gagal). */
    @Synchronized
    fun summaries(): Map<String, Summary> = calls.groupBy { it.source }.mapValues { (_, l) ->
        val okCalls = l.filter { it.ok }
        val req = okCalls.sumOf { it.requested }
        Summary(
            calls = l.size, ok = okCalls.size, failed = l.size - okCalls.size,
            avgSeconds = if (l.isEmpty()) 0.0 else l.sumOf { it.seconds } / l.size,
            secPerQuestion = if (req == 0) 0.0 else okCalls.sumOf { it.seconds } / req,
            requested = req, accepted = okCalls.sumOf { it.accepted },
            failureNotes = l.filter { !it.ok && it.note.isNotBlank() }.map { it.note }.distinct().take(3)
        )
    }
}
