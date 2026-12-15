package id.cpnshots.app.data

/**
 * Catatan waktu pembuatan satu batch (murni Kotlin): berapa lama tiap panggilan penyedia, berapa yang berhasil,
 * dan berapa soal yang akhirnya diterima. Hanya mencatat SESI ini; bila pembuatan pernah di-pause lalu dilanjutkan,
 * sesi sebelumnya tidak ikut tercatat.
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

    @Synchronized
    fun record(source: String, requested: Int, seconds: Double, ok: Boolean, note: String = ""): Call {
        val c = Call(source, requested, seconds, ok, note)
        calls.add(c)
        return c
    }

    fun totalSeconds() = (System.nanoTime() - startNs) / 1e9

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
