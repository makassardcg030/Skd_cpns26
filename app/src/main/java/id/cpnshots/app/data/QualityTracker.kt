package id.cpnshots.app.data

/**
 * Pelacak mutu model (murni Kotlin): berapa soal yang layak vs yang cacat dari tiap model, lintas potongan dan sesi.
 * Model yang KONSISTEN menghasilkan soal tidak sesuai diabaikan. Hitungan meluruh agar model yang membaik bisa pulih.
 */
object QualityTracker {
    private const val DECAY_ABOVE = 60

    fun update(good0: Int, bad0: Int, good: Int, bad: Int): Pair<Int, Int> {
        var g = good0 + good
        var b = bad0 + bad
        if (g + b > DECAY_ABOVE) { g = (g + 1) / 2; b = (b + 1) / 2 }
        return g to b
    }

    fun unreliable(good: Int, bad: Int, minSamples: Int, badRatio: Double): Boolean =
        good + bad >= minSamples && bad.toDouble() / (good + bad) >= badRatio
}
