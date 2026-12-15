package id.cpnshots.app.data

/**
 * Pemutus sirkuit (murni Kotlin): setelah [threshold] kegagalan BERUNTUN, kunci [K] (penyedia) "dijeda" selama
 * [cooldownMs] sehingga tidak dicoba terus-menerus (penyedia yang menggantung bisa menelan 100+ detik tiap panggilan).
 * Satu keberhasilan mengembalikan hitungan ke nol.
 */
class CircuitBreaker<K>(
    private val threshold: Int,
    private val cooldownMs: Long,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val fails = HashMap<K, Int>()
    private val openUntil = HashMap<K, Long>()

    fun isOpen(key: K): Boolean = (openUntil[key] ?: 0L) > now()

    fun success(key: K) { fails[key] = 0 }

    /** true bila kegagalan ini baru saja membuka sirkuit. */
    fun failure(key: K): Boolean {
        val n = (fails[key] ?: 0) + 1
        if (n >= threshold) {
            fails[key] = 0
            openUntil[key] = now() + cooldownMs
            return true
        }
        fails[key] = n
        return false
    }
}
