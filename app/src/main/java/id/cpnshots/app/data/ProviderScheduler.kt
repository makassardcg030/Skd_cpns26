package id.cpnshots.app.data

/**
 * Pembagian potongan soal antarpenyedia berdasarkan KECEPATAN yang teramati (murni Kotlin).
 * Penyedia cepat mendapat porsi lebih besar; yang lambat tidak lagi menahan hasil akhir. Bobot = paralel / detik-per-soal.
 */
object ProviderScheduler {
    private const val MAX_SLOTS = 4

    /**
     * Urutan penyedia untuk satu potongan: pertama = penyedia yang dipilih menurut bobot dan [rotation],
     * sisanya urut dari yang tercepat (cadangan bila gagal). [speed] = detik per soal, null = belum diketahui.
     */
    fun <T> order(items: List<T>, rotation: Int, speed: (T) -> Double?, parallel: (T) -> Int): List<T> {
        if (items.size <= 1) return items
        val known = items.mapNotNull { speed(it)?.takeIf { s -> s > 0 } }.sorted()
        val fallback = if (known.isEmpty()) 1.0 else known[known.size / 2]
        val weight = items.map { parallel(it).coerceAtLeast(1).toDouble() / (speed(it)?.takeIf { s -> s > 0 } ?: fallback) }
        val minW = weight.min()
        val slots = weight.map { Math.round(it / minW).toInt().coerceIn(1, MAX_SLOTS) }
        val flat = ArrayList<Int>()
        for (r in 0 until MAX_SLOTS) for (i in items.indices) if (r < slots[i]) flat.add(i)
        val start = flat[Math.floorMod(rotation, flat.size)]
        val rest = items.indices.filter { it != start }.sortedByDescending { weight[it] }
        return listOf(items[start]) + rest.map { items[it] }
    }
}
