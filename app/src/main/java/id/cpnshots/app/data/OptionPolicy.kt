package id.cpnshots.app.data

import kotlin.random.Random

/**
 * Kebijakan kualitas opsi (murni Kotlin, tanpa Android, supaya mudah diuji).
 *
 * AI cenderung menaruh kunci di posisi B/C dan membuat opsi benar paling panjang & paling rinci,
 * sehingga soal bisa ditebak tanpa memahami materi. Di sini posisi opsi diacak oleh aplikasi
 * (bukan oleh AI) dan opsi benar yang terlalu panjang dideteksi.
 */
object OptionPolicy {
    private val labels = listOf('A', 'B', 'C', 'D', 'E')

    /** perm[posisiBaru] = indeks opsi lama. */
    fun permutation(random: Random = Random.Default): List<Int> = (0 until 5).shuffled(random)

    /** Huruf opsi yang disebut di pembahasan ("opsi B", "jawaban C dan D") dipetakan ke posisi baru. */
    fun remapLetters(text: String, perm: List<Int>): String {
        val newPosOfOld = IntArray(5).also { arr -> perm.forEachIndexed { newPos, old -> arr[old] = newPos } }
        val mention = Regex(
            "(?:[Oo]psi|[Jj]awaban|[Pp]ilihan)(?:\\s+(?:yang\\s+)?(?:paling\\s+)?(?:benar|tepat|terbaik|salah))?(?:\\s+adalah)?" +
                "\\s+\\(?[A-E]\\)?(?:\\s*(?:,|dan|serta|atau)\\s*\\(?[A-E]\\)?)*(?![A-Za-z0-9-])"
        )
        val letter = Regex("(?<![A-Za-z])[A-E](?![A-Za-z])")
        return mention.replace(text) { m ->
            letter.replace(m.value) { l -> labels[newPosOfOld[labels.indexOf(l.value[0])]].toString() }
        }
    }

    /** Kunci adalah SATU-SATUNYA opsi terpanjang (seri tidak dihitung). */
    fun keyStrictlyLongest(optionTexts: List<String>, keyIndex: Int): Boolean {
        val lens = optionTexts.map { it.length }
        return lens[keyIndex] == lens.max() && lens.count { it == lens[keyIndex] } == 1
    }

    /**
     * Panjang opsi kunci dibanding rata-rata panjang pengecoh (1.0 = setara).
     * Opsi yang sangat pendek (angka, simbol) tidak dinilai karena panjangnya tidak informatif.
     */
    fun keyLengthRatio(optionTexts: List<String>, keyIndex: Int): Double {
        val others = optionTexts.filterIndexed { i, _ -> i != keyIndex }.map { it.length }
        val mean = others.average()
        if (others.isEmpty() || mean < 20.0) return 1.0
        return optionTexts[keyIndex].length / mean
    }
}
