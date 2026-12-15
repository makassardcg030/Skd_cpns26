package id.cpnshots.app.data

/**
 * Urutan penyedia untuk verifikasi (murni Kotlin). Verifikator dari penyedia LAIN lebih independen, tetapi bukan
 * berarti harus dicoba lebih dulu bila lambat/mati: urutan mengikuti kecepatan teramati, dan penyedia pembuat soal
 * dipakai lebih dulu hanya bila penyedia lain jauh lebih lambat ([slowFactor] kali).
 */
object VerifierOrder {
    fun <T> order(pool: List<T>, own: T?, speed: (T) -> Double?, slowFactor: Double = 3.0): List<T> {
        if (pool.size <= 1) return pool
        val known = pool.mapNotNull { speed(it)?.takeIf { s -> s > 0 } }.sorted()
        val fallback = if (known.isEmpty()) 1.0 else known[known.size / 2]
        fun sp(t: T) = speed(t)?.takeIf { it > 0 } ?: fallback
        val sorted = pool.sortedBy { sp(it) }
        if (own == null || own !in pool) return sorted
        val others = sorted.filter { it != own }
        if (others.isEmpty()) return listOf(own)
        // Penyedia pembuat soal dipakai lebih dulu hanya bila yang tercepat dari penyedia lain jauh lebih lambat.
        if (sp(others.first()) >= slowFactor * sp(own)) return listOf(own) + others
        // Selain itu: verifikator independen tercepat dulu, lalu sisanya menurut kecepatan (pembuat soal tidak dikalahkan
        // penyedia yang lebih lambat daripadanya).
        return listOf(others.first()) + sorted.filter { it != others.first() }
    }
}
