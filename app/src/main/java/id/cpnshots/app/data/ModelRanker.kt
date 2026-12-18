package id.cpnshots.app.data

/**
 * Pemeringkat model (murni Kotlin). Urutan: (1) yang diberi tanda "hindari" paling akhir, (2) model RINGAN
 * ("lite", dst.) paling akhir untuk pembuatan soal tetapi PALING AWAL untuk verifikasi (jawabannya pendek, dan kuota model
 * yang lebih kuat dihemat), (3) urutan preferensi, (4) versi terbaru dulu, (5) nama.
 */
object ModelRanker {
    fun rank(ids: List<String>, preferOrder: List<String>, deprioritize: List<String>, light: List<String>, lightFirst: Boolean): List<String> {
        fun has(id: String, keys: List<String>) = keys.any { id.lowercase().contains(it.lowercase()) }
        return ids.distinct().sortedWith(
            compareBy<String>(
                { id -> if (has(id, deprioritize)) 1 else 0 },
                { id -> val isLight = has(id, light); if (lightFirst) (if (isLight) 0 else 1) else (if (isLight) 1 else 0) },
                { id -> preferIndex(id, preferOrder) },
                { id -> -version(id) },
                { id -> id }
            )
        )
    }

    private fun preferIndex(id: String, preferOrder: List<String>): Int {
        val low = id.lowercase()
        val idx = preferOrder.indexOfFirst { low.contains(it.lowercase()) }
        return if (idx >= 0) idx else preferOrder.size
    }

    private fun version(id: String): Double =
        Regex("(\\d+(?:\\.\\d+)?)").find(id.substringAfterLast('/'))?.value?.toDoubleOrNull() ?: 0.0
}
