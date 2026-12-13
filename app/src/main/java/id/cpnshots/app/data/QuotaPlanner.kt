package id.cpnshots.app.data

/**
 * Perencana kuota submateri satu kategori (murni Kotlin). Jatah tiap potongan soal dihitung dari KEBUTUHAN:
 * target - sudah terkumpul - sedang dikerjakan potongan lain. Dengan begitu satu soal yang dibuang tidak
 * menggeser kuota potongan berikutnya, dan potongan paralel tidak meminta submateri yang sama berlebihan.
 */
class QuotaPlanner(private val targets: Map<String, Int>) {
    private val inflight = HashMap<String, Int>()

    /**
     * Pesan jatah untuk satu potongan berisi [n] soal; submateri yang paling kurang didahulukan.
     * [single] = hanya SATU submateri per potongan (dipakai di putaran ulang agar prompt tidak bisa disalahpahami).
     */
    fun reserve(have: (String) -> Int, n: Int, single: Boolean = false): LinkedHashMap<String, Int> {
        val need = LinkedHashMap<String, Int>()
        for ((name, t) in targets) {
            val r = t - have(name) - (inflight[name] ?: 0)
            if (r > 0) need[name] = r
        }
        val out = LinkedHashMap<String, Int>()
        var left = n
        if (single && need.isNotEmpty()) {
            val top = need.maxByOrNull { it.value }!!
            out[top.key] = minOf(n, top.value)
            inflight[top.key] = (inflight[top.key] ?: 0) + out.getValue(top.key)
            return out
        }
        while (left > 0 && need.isNotEmpty()) {
            val top = need.maxByOrNull { it.value }!!
            out[top.key] = (out[top.key] ?: 0) + 1
            if (top.value <= 1) need.remove(top.key) else need[top.key] = top.value - 1
            left--
        }
        out.forEach { (name, c) -> inflight[name] = (inflight[name] ?: 0) + c }
        return out
    }

    fun release(quotas: Map<String, Int>) {
        quotas.forEach { (name, c) -> inflight[name] = ((inflight[name] ?: 0) - c).coerceAtLeast(0) }
    }

    /**
     * Terima soal hasil AI hanya jika nama submateri dikenali dan masih dalam jatah. Mengembalikan nama resmi
     * per soal (urutan sama dengan [rawNames]) atau null bila ditolak. Satu-satunya jatah dipakai bila nama tak dikenali.
     */
    fun enforce(rawNames: List<String>, quotas: Map<String, Int>, canonical: (String) -> String?): List<String?> {
        val used = HashMap<String, Int>()
        return rawNames.map { raw ->
            val name = canonical(raw) ?: quotas.keys.singleOrNull() ?: return@map null
            val u = used[name] ?: 0
            if (u >= (quotas[name] ?: 0)) return@map null
            used[name] = u + 1
            name
        }
    }
}
