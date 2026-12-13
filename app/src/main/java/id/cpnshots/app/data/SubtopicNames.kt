package id.cpnshots.app.data

/**
 * Menyamakan nama submateri dari AI dengan nama resmi di kisi-kisi (murni Kotlin).
 * AI sering menulis ulang nama itu, mis. "Profesionalisme:2" (menyalin format "nama:jumlah" dari prompt),
 * "profesionalisme", atau "Adaptasi TIK". Soal dengan nama yang tidak dikenali tidak boleh lolos kuota.
 */
object SubtopicNames {
    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    private fun tokens(s: String) = norm(s).split(' ').filter { it.length >= 3 }.toSet()

    fun canonical(raw: String, names: Collection<String>): String? {
        // buang sisa format prompt: ":6", "(6 soal)", " - 6"
        val cleaned = raw.replace(Regex("\\s*[:(]\\s*\\d+.*$"), "").replace(Regex("\\s+[-–]\\s*\\d+.*$"), "").trim()
        val n = norm(cleaned)
        if (n.isEmpty()) return null
        names.firstOrNull { norm(it) == n }?.let { return it }

        val containing = names.filter { val m = norm(it); m.contains(n) || n.contains(m) }
        if (containing.size == 1) return containing.first()

        val have = tokens(cleaned)
        if (have.isEmpty()) return null
        val scored = names.map { name ->
            val t = tokens(name)
            name to (have.intersect(t).size.toDouble() / have.union(t).size)
        }.sortedByDescending { it.second }
        val best = scored.first()
        val runnerUp = scored.getOrNull(1)?.second ?: 0.0
        return if (best.second >= 0.5 && best.second > runnerUp) best.first else null
    }
}
