package id.cpnshots.app.data

import id.cpnshots.app.model.Question
import id.cpnshots.app.model.QuestionCategory
import id.cpnshots.app.model.QuestionOption
import kotlin.math.abs
import kotlin.random.Random

/**
 * Pembuat soal TIU LOKAL (tanpa AI). Kunci jawaban dihitung oleh kode (aritmetika eksak, pencacahan semua
 * kemungkinan), sehingga PASTI benar dan tidak ambigu. AI sering salah hitung / salah logika pada TIU;
 * soal yang jawabannya bisa dihitung pasti lebih baik dibuat oleh kode.
 *
 * Murni Kotlin (tanpa Android) supaya bisa diuji. Soal figural memakai simbol teks (▲ ■ ● ↗ ...) karena
 * aplikasi tidak menampilkan gambar.
 */
object LocalTiu {
    const val SOURCE = "Generator lokal (kode)"

    val subtopics = listOf(
        "Silogisme", "Penalaran Induktif", "Analitis", "Berhitung", "Deret Angka",
        "Perbandingan Kuantitatif", "Soal Cerita", "Figural Serial", "Figural Analogi", "Figural Penalaran Matriks"
    )

    /** [options] berisi 5 teks berbeda; [key] = indeks opsi benar (sebelum diacak). */
    class Draft(val subtopic: String, val text: String, val options: List<String>, val key: Int, val explanation: String)

    fun supports(subtopic: String) = subtopic in subtopics

    /**
     * Jenis soal (templat) dari teks soal + pembahasan; angka, simbol, dan nama diabaikan.
     * Dipakai agar satu batch tidak mengulang jenis yang sama dan batch berikutnya memilih jenis yang belum dipakai.
     */
    fun templateOf(subtopic: String, text: String, explanation: String): String {
        fun has(s: String, vararg k: String) = k.any { s.contains(it) }
        val t = text
        val id = when (subtopic) {
            "Berhitung" -> when {
                has(t, "% dari") -> "persen"; has(t, "pecahan") -> "pecahan"; has(t, "²") -> "kuadrat"; else -> "operasi-campuran"
            }
            "Deret Angka" -> when {
                has(explanation, "Selisih tiap suku tetap") -> "aritmetika"
                has(explanation, "dikali") && has(explanation, "Setiap suku") -> "geometri"
                has(explanation, "bertambah") && has(explanation, "Selisih antarsuku") -> "selisih-bertingkat"
                has(explanation, "dua pola") -> "selang-seling"
                has(explanation, "Aturan: suku berikutnya") -> "rekurens"
                has(explanation, "kuadrat") -> "kuadrat"
                has(explanation, "jumlah dua suku") -> "fibonacci"
                else -> "lain"
            }
            "Penalaran Induktif" -> when {
                has(t, "pola huruf") -> if (has(explanation, "bertambah 1")) "huruf-menaik" else "huruf-berulang"
                has(t, "f(1)") -> "fungsi-kuadrat"
                else -> "dua-deret"
            }
            "Perbandingan Kuantitatif" -> when {
                has(t, "% dari") -> "persen"; has(t, "x adalah bilangan bulat") -> if (has(t, "x >")) "simbol-pasti-besar" else if (has(t, "x ≥")) "simbol-tak-tentu" else "simbol-pasti-kecil"
                else -> "pecahan"
            }
            "Soal Cerita" -> when {
                has(t, "proyek perbaikan jalan") -> "pekerjaan"; has(t, "Berapa jam") -> "pertemuan-waktu"; has(t, "Berapa km") -> "pertemuan-jarak"
                has(t, "dibagikan kepada dua orang") -> "perbandingan-uang"; has(t, "diskon") -> "untung-diskon"; has(t, "Rata-rata nilai") -> "rata-rata"; else -> "lain"
            }
            "Silogisme" -> "premis-" + t.lines().count { it.matches(Regex("\\d\\. .*")) }
            "Analitis" -> if (has(t, "Siapa yang berada")) "siapa-di-posisi" else "posisi-orang"
            "Figural Serial" -> when { has(t, "anak panah") -> "panah"; has(t, "deret bentuk") -> "siklus"; else -> "pertumbuhan" }
            "Figural Analogi" -> when {
                has(explanation, "diputar") -> "rotasi-panah"; has(explanation, "kosong") -> "isi-kosong"; has(explanation, "dikalikan") -> "kelipatan"
                has(explanation, "dibalik") -> "urutan-balik"; has(explanation, "dipindah") -> "urutan-geser"; else -> "urutan-tukar"
            }
            "Figural Penalaran Matriks" -> if (has(t, "memuat ketiga bentuk")) "latin" else "jumlah-simbol"
            else -> "lain"
        }
        return "$subtopic|$id"
    }

    fun generate(subtopic: String, rnd: Random): Draft? {
        repeat(80) {
            val d = try {
                when (subtopic) {
                    "Silogisme" -> silogisme(rnd)
                    "Penalaran Induktif" -> induktif(rnd)
                    "Analitis" -> analitis(rnd)
                    "Berhitung" -> berhitung(rnd)
                    "Deret Angka" -> deret(rnd)
                    "Perbandingan Kuantitatif" -> perbandingan(rnd)
                    "Soal Cerita" -> soalCerita(rnd)
                    "Figural Serial" -> figuralSerial(rnd)
                    "Figural Analogi" -> figuralAnalogi(rnd)
                    "Figural Penalaran Matriks" -> figuralMatriks(rnd)
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
            if (d != null && valid(d)) return d
        }
        return null
    }

    private fun valid(d: Draft) =
        d.options.size == 5 && d.options.map { it.trim() }.toSet().size == 5 &&
            d.key in 0..4 && d.text.length >= 35 && d.explanation.isNotBlank()

    /** Ubah draf jadi [Question]: posisi opsi diacak, kunci = skor 5, lainnya 0. */
    fun toQuestion(d: Draft, rnd: Random): Question {
        val perm = OptionPolicy.permutation(rnd)
        val labels = listOf("A", "B", "C", "D", "E")
        return Question(
            id = "local",
            number = 0,
            category = QuestionCategory.TIU,
            subtopic = d.subtopic,
            text = d.text,
            options = (0 until 5).map { i ->
                QuestionOption(labels[i], d.options[perm[i]], if (perm[i] == d.key) 5 else 0)
            },
            explanation = d.explanation,
            source = SOURCE
        )
    }

    // ---------------------------------------------------------------- util

    private fun f(n: Long): String {
        val s = abs(n).toString()
        val sb = StringBuilder()
        for ((i, c) in s.reversed().withIndex()) {
            if (i > 0 && i % 3 == 0) sb.append('.')
            sb.append(c)
        }
        return (if (n < 0) "-" else "") + sb.reverse().toString()
    }

    private fun f(n: Int) = f(n.toLong())
    private fun rp(n: Long) = "Rp" + f(n)

    private fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    private data class Fr(val n: Long, val d: Long) {
        fun norm(): Fr { val g = gcd(abs(n), d).coerceAtLeast(1); return Fr(n / g, d / g) }
        operator fun plus(o: Fr) = Fr(n * o.d + o.n * d, d * o.d).norm()
        operator fun minus(o: Fr) = Fr(n * o.d - o.n * d, d * o.d).norm()
        fun str() = if (d == 1L) f(n) else "$n/$d"
    }

    private fun <T> Random.pick(l: List<T>): T = l[nextInt(l.size)]

    /** 4 pengecoh: yang masuk akal dulu (diacak), lalu pengisi di sekitar jawaban. Null jika kurang. */
    private fun longDistractors(correct: Long, plausible: List<Long>, rnd: Random, min: Long = 1): List<Long> {
        val out = LinkedHashSet<Long>()
        plausible.filter { it != correct && it >= min }.distinct().shuffled(rnd).forEach { if (out.size < 4) out.add(it) }
        var k = 1L
        val step = maxOf(1L, abs(correct) / 12)
        while (out.size < 4 && k < 40) {
            for (s in listOf(1L, -1L)) {
                val v = correct + s * k * step
                if (v != correct && v >= min && out.size < 4) out.add(v)
            }
            k++
        }
        return out.toList()
    }

    private fun draft(sub: String, text: String, correct: String, wrong: List<String>, expl: String): Draft =
        Draft(sub, text, listOf(correct) + wrong, 0, expl)

    // ------------------------------------------------------------ Berhitung

    private fun berhitung(r: Random): Draft? {
        val sub = "Berhitung"
        when (r.nextInt(4)) {
            0 -> {
                val a = r.nextInt(12, 60); val b = r.nextInt(3, 15); val c = r.nextInt(8, 50); val d = r.nextInt(3, 12); val e = r.nextInt(20, 300)
                val ans = a.toLong() * b + c.toLong() * d - e
                val wrong = longDistractors(
                    ans,
                    listOf(
                        ((a.toLong() * b) + c) * d - e,           // urutan operasi keliru (kiri ke kanan)
                        a.toLong() * b + c.toLong() * d + e,      // tanda terakhir keliru
                        a.toLong() * b + c.toLong() * (d - e),    // tanda kurung keliru
                        a.toLong() * b - c.toLong() * d + e,
                        a.toLong() * b + c.toLong() * d          // lupa mengurangi
                    ), r
                )
                return draft(sub, "Hasil dari $a × $b + $c × $d − $e adalah ...", f(ans), wrong.map { f(it) },
                    "Kerjakan perkalian lebih dulu: $a × $b = ${f(a.toLong() * b)} dan $c × $d = ${f(c.toLong() * d)}. " +
                        "Lalu ${f(a.toLong() * b)} + ${f(c.toLong() * d)} − $e = ${f(ans)}.")
            }
            1 -> {
                val x = 5 * r.nextInt(2, 14); val y = 20 * r.nextInt(5, 60); val z = 5 * r.nextInt(2, 14); val w = 20 * r.nextInt(5, 60)
                val p1 = x.toLong() * y / 100; val p2 = z.toLong() * w / 100
                val ans = p1 + p2
                val wrong = longDistractors(ans, listOf(p1, p2, p1 - p2 + p1, abs(p1 - p2), ans + 10, ans - 10, p1 * p2 / 100), r)
                return draft(sub, "Hasil dari $x% dari ${f(y)} ditambah $z% dari ${f(w)} adalah ...", f(ans), wrong.map { f(it) },
                    "$x% × ${f(y)} = ${f(p1)} dan $z% × ${f(w)} = ${f(p2)}. Jumlahnya ${f(p1)} + ${f(p2)} = ${f(ans)}.")
            }
            2 -> {
                val den = listOf(2, 3, 4, 5, 6, 8, 10, 12)
                val b = r.pick(den); val d = r.pick(den); val fd = r.pick(den)
                val a = r.nextInt(1, b); val c = r.nextInt(1, d); val e = r.nextInt(1, fd)
                val ans = (Fr(a.toLong(), b.toLong()) + Fr(c.toLong(), d.toLong()) - Fr(e.toLong(), fd.toLong())).norm()
                if (ans.n <= 0 || ans.d > 60) return null
                val cand = listOf(
                    Fr(a.toLong() + c - e, (b + d - fd).toLong().coerceAtLeast(1)).norm(),
                    Fr(ans.n + 1, ans.d), Fr(ans.n, ans.d + 1), Fr(ans.n + ans.d, ans.d).norm(),
                    (Fr(a.toLong(), b.toLong()) + Fr(c.toLong(), d.toLong()) + Fr(e.toLong(), fd.toLong())).norm(),
                    Fr(abs(ans.n - 1).coerceAtLeast(1), ans.d)
                ).filter { it != ans && it.n > 0 }.map { it.str() }.distinct().shuffled(r)
                val wrong = cand.take(4)
                if (wrong.size < 4) return null
                return draft(sub, "Hasil dari $a/$b + $c/$d − $e/$fd dalam bentuk pecahan paling sederhana adalah ...", ans.str(), wrong,
                    "Samakan penyebut lalu hitung: $a/$b + $c/$d − $e/$fd = ${ans.str()} (sudah disederhanakan).")
            }
            else -> {
                val a = r.nextInt(21, 70); val b = r.nextInt(5, 20); val c = r.nextInt(6, 30)
                val ans = a.toLong() * a - b.toLong() * b + c
                val wrong = longDistractors(ans, listOf((a - b).toLong() * (a - b) + c, a.toLong() * a - b + c, a.toLong() * a - b.toLong() * b - c, 2L * a - 2L * b + c), r)
                return draft(sub, "Hasil dari $a² − $b² + $c adalah ...", f(ans), wrong.map { f(it) },
                    "$a² = ${f(a.toLong() * a)} dan $b² = ${f(b.toLong() * b)}. Jadi ${f(a.toLong() * a)} − ${f(b.toLong() * b)} + $c = ${f(ans)}.")
            }
        }
    }

    // ---------------------------------------------------------- Deret Angka

    /** Mengembalikan 7 suku (6 ditampilkan, suku ke-7 jawaban) beserta uraian aturan. */
    private fun sequence7(r: Random): Pair<List<Long>, String>? {
        when (r.nextInt(7)) {
            0 -> { val a = r.nextInt(2, 40).toLong(); val d = r.nextInt(3, 15).toLong()
                return List(7) { a + d * it } to "Selisih tiap suku tetap +$d, sehingga suku berikutnya ${a + d * 6}." }
            1 -> { val a = r.nextInt(1, 6).toLong(); val q = r.nextInt(2, 4).toLong()
                val g = List(7) { var v = a; repeat(it) { v *= q }; v }
                return g to "Setiap suku dikali $q, sehingga suku berikutnya ${g[6]}." }
            2 -> { val a = r.nextInt(1, 20).toLong(); val d = r.nextInt(1, 6).toLong(); val k = r.nextInt(1, 5).toLong()
                val t = mutableListOf(a); var diff = d
                repeat(6) { t.add(t.last() + diff); diff += k }
                return t to "Selisih antarsuku bertambah $k tiap langkah (+$d, +${d + k}, +${d + 2 * k}, ...), sehingga suku berikutnya ${t[6]}." }
            3 -> { val a = r.nextInt(2, 30).toLong(); val x = r.nextInt(2, 9).toLong(); val b = r.nextInt(2, 30).toLong(); val y = r.nextInt(2, 9).toLong()
                val t = List(7) { i -> if (i % 2 == 0) a + x * (i / 2) else b + y * (i / 2) }
                return t to "Deret terdiri atas dua pola berselang-seling: suku ganjil +$x dan suku genap +$y. Suku ke-7 = ${t[6]}." }
            4 -> { val a = r.nextInt(1, 8).toLong(); val k = r.nextInt(2, 4).toLong(); val c = r.nextInt(-3, 6).toLong()
                val t = mutableListOf(a); repeat(6) { t.add(t.last() * k + c) }
                if (t.any { it <= 0 } || t.last() > 200000) return null
                return t to "Aturan: suku berikutnya = suku sebelumnya × $k ${if (c >= 0) "+ $c" else "− ${-c}"}. Suku ke-7 = ${t[6]}." }
            5 -> { val s = r.nextInt(1, 6); val c = r.nextInt(-2, 6)
                val t = List(7) { (s + it).toLong() * (s + it) + c }
                return t to "Suku-sukunya adalah kuadrat bilangan berurutan ${if (c >= 0) "ditambah $c" else "dikurangi ${-c}"}: ${s + 6}² ${if (c >= 0) "+ $c" else "− ${-c}"} = ${t[6]}." }
            else -> { val a = r.nextInt(1, 6).toLong(); val b = r.nextInt(2, 8).toLong()
                val t = mutableListOf(a, b); repeat(5) { t.add(t[t.size - 1] + t[t.size - 2]) }
                return t to "Setiap suku adalah jumlah dua suku sebelumnya: ${t[4]} + ${t[5]} = ${t[6]}." }
        }
    }

    private fun deret(r: Random): Draft? {
        val (t, why) = sequence7(r) ?: return null
        if (t.any { it > 300000 }) return null
        val ans = t[6]
        val shown = t.take(6)
        val diffLast = shown[5] - shown[4]
        val wrong = longDistractors(
            ans,
            listOf(shown[5] + diffLast, shown[5] * 2, shown[5] + shown[4], ans + 1, ans - 1, ans + 2, ans - 2, shown[5] + (shown[5] - shown[4]) + 1),
            r
        )
        return draft("Deret Angka", "Tentukan bilangan selanjutnya dari deret berikut: ${shown.joinToString(", ") { f(it) }}, ...",
            f(ans), wrong.map { f(it) }, why)
    }

    // ----------------------------------------------------- Penalaran Induktif

    private fun induktif(r: Random): Draft? {
        val sub = "Penalaran Induktif"
        when (r.nextInt(3)) {
            0 -> { // deret huruf
                val alphabet = ('A'..'Z').toList()
                val grow = r.nextBoolean()
                val steps = if (grow) listOf(1, 2, 3, 4, 5, 6) else listOf(2, 3, 2, 3, 2, 3)
                val start = r.nextInt(0, 6)
                val pos = mutableListOf(start); steps.forEach { pos.add(pos.last() + it) }
                if (pos.last() > 25) return null
                val shown = pos.take(6).map { alphabet[it] }
                val ans = alphabet[pos[6]]
                val wrongSet = listOf(pos[6] - 1, pos[6] + 1, pos[6] - 2, pos[6] + 2, pos[6] + 3, pos[6] - 3)
                    .filter { it in 0..25 && it != pos[6] }.map { alphabet[it].toString() }.distinct().shuffled(r)
                if (wrongSet.size < 4) return null
                val rule = if (grow) "Loncatan huruf bertambah 1 tiap langkah (+1, +2, +3, +4, +5, +6)" else "Loncatan huruf berpola +2, +3 berulang"
                return draft(sub, "Perhatikan pola huruf berikut: ${shown.joinToString(", ")}, ... Huruf berikutnya adalah ...",
                    ans.toString(), wrongSet.take(4), "$rule, sehingga huruf ke-7 adalah $ans.")
            }
            1 -> { // dua deret berselang-seling, suku ke-8
                val a = r.nextInt(3, 25).toLong(); val x = r.nextInt(2, 8).toLong(); val b = r.nextInt(50, 120).toLong(); val y = r.nextInt(3, 12).toLong()
                val t = List(8) { i -> if (i % 2 == 0) a + x * (i / 2) else b - y * (i / 2) }
                if (t.any { it <= 0 }) return null
                val ans = t[7]
                val wrong = longDistractors(ans, listOf(t[6] + x, ans + y, ans - y, ans + 2 * y, t[5] - y), r)
                return draft(sub, "Perhatikan deret berikut: ${t.take(7).joinToString(", ")}, ... Suku berikutnya adalah ...",
                    f(ans), wrong.map { f(it) },
                    "Suku ke-1, 3, 5, 7 naik +$x; suku ke-2, 4, 6, 8 turun −$y. Suku ke-8 = ${t[5]} − $y = $ans.")
            }
            else -> { // fungsi kuadrat dari tabel
                val aCoef = r.nextInt(1, 4); val bCoef = r.nextInt(0, 6); val c = r.nextInt(-2, 6)
                fun fn(n: Int) = (aCoef * n * n + bCoef * n + c).toLong()
                val vals = (1..4).map { fn(it) }
                if (vals.any { it <= 0 }) return null
                val ask = r.nextInt(6, 9)
                val ans = fn(ask)
                val lin = vals[3] + (vals[3] - vals[2]) * (ask - 4)
                val wrong = longDistractors(ans, listOf(lin, fn(ask - 1), fn(ask + 1), ans + aCoef, ans - bCoef - 1), r)
                return draft(sub, "Diketahui f(1) = ${vals[0]}, f(2) = ${vals[1]}, f(3) = ${vals[2]}, dan f(4) = ${vals[3]} mengikuti suatu pola tetap. Nilai f($ask) adalah ...",
                    f(ans), wrong.map { f(it) },
                    "Selisih antarsuku bertambah tetap (selisih kedua = ${2 * aCoef}), sehingga rumusnya f(n) = ${aCoef}n² + ${bCoef}n ${if (c >= 0) "+ $c" else "− ${-c}"}. Maka f($ask) = ${f(ans)}.")
            }
        }
    }

    // ------------------------------------------------- Perbandingan Kuantitatif

    private val cmpOptions = listOf("P > Q", "P < Q", "P = Q", "Hubungan P dan Q tidak dapat ditentukan", "P = 2Q")

    private fun cmpDraft(text: String, correctIdx: Int, expl: String) =
        Draft("Perbandingan Kuantitatif", text + "\nManakah hubungan yang PASTI benar antara P dan Q?", cmpOptions, correctIdx, expl)

    private fun perbandingan(r: Random): Draft? {
        when (r.nextInt(3)) {
            0 -> {
                val a = 5 * r.nextInt(2, 18); val b = 20 * r.nextInt(4, 40); val c = 5 * r.nextInt(2, 18); val d = 20 * r.nextInt(4, 40)
                val p = a.toLong() * b / 100; val q = c.toLong() * d / 100
                if (p == 2 * q) return null
                val idx = if (p > q) 0 else if (p < q) 1 else 2
                return cmpDraft("P = $a% dari ${f(b)}\nQ = $c% dari ${f(d)}", idx,
                    "P = ${f(p)} dan Q = ${f(q)}, sehingga ${if (idx == 0) "P > Q" else if (idx == 1) "P < Q" else "P = Q"}.")
            }
            1 -> {
                val den = listOf(2, 3, 4, 5, 6, 7, 8, 9, 10, 12)
                val b = r.pick(den); val d = r.pick(den); val fd = r.pick(den); val h = r.pick(den)
                val a = r.nextInt(1, b); val c = r.nextInt(1, d); val e = r.nextInt(1, fd); val g = r.nextInt(1, h)
                val p = (Fr(a.toLong(), b.toLong()) + Fr(c.toLong(), d.toLong())).norm()
                val q = (Fr(e.toLong(), fd.toLong()) + Fr(g.toLong(), h.toLong())).norm()
                val cmp = (p.n * q.d).compareTo(q.n * p.d)
                if (p.n * q.d == 2 * q.n * p.d) return null
                val idx = if (cmp > 0) 0 else if (cmp < 0) 1 else 2
                return cmpDraft("P = $a/$b + $c/$d\nQ = $e/$fd + $g/$h", idx,
                    "P = ${p.str()} dan Q = ${q.str()}. Dengan penyebut disamakan, ${if (idx == 0) "P > Q" else if (idx == 1) "P < Q" else "P = Q"}.")
            }
            else -> { // simbolik
                val k = r.nextInt(2, 7)
                return when (r.nextInt(3)) {
                    0 -> cmpDraft("x adalah bilangan bulat dengan x > $k.\nP = x²\nQ = ${k}x", 0,
                        "x² − ${k}x = x(x − $k). Karena x > $k, nilainya positif sehingga P > Q untuk semua x yang diberikan.")
                    1 -> cmpDraft("x adalah bilangan bulat dengan x ≥ $k.\nP = x²\nQ = ${k}x", 3,
                        "Untuk x = $k diperoleh P = Q, tetapi untuk x > $k diperoleh P > Q. Hubungan tidak dapat ditentukan.")
                    else -> cmpDraft("x adalah bilangan bulat dengan 0 < x < $k.\nP = x²\nQ = ${k}x", 1,
                        "x² − ${k}x = x(x − $k). Karena 0 < x < $k, nilainya negatif sehingga P < Q untuk semua x yang diberikan.")
                }
            }
        }
    }

    // ------------------------------------------------------------ Soal Cerita

    private fun soalCerita(r: Random): Draft? {
        val sub = "Soal Cerita"
        when (r.nextInt(5)) {
            0 -> {
                val n = r.nextInt(6, 25); val d = r.nextInt(8, 31); val total = n * d
                val e = (3 until d).filter { total % it == 0 }.let { if (it.isEmpty()) return null else r.pick(it) }
                val need = total / e; val add = need - n
                if (add <= 0) return null
                val wrong = longDistractors(add.toLong(), listOf(need.toLong(), (n * e / d).toLong(), add.toLong() + 1, add.toLong() - 1, (need - n + e).toLong()), r)
                return draft(sub, "Sebuah proyek perbaikan jalan dikerjakan oleh $n pekerja dan direncanakan selesai dalam $d hari. Agar proyek selesai dalam $e hari dengan kemampuan kerja setiap pekerja sama, berapa pekerja tambahan yang dibutuhkan?",
                    "$add pekerja", wrong.map { "$it pekerja" },
                    "Beban kerja = $n × $d = $total pekerja-hari. Agar selesai dalam $e hari dibutuhkan $total ÷ $e = $need pekerja, sehingga tambahannya $need − $n = $add pekerja.")
            }
            1 -> {
                val t = r.nextInt(2, 6); val v1 = r.nextInt(40, 91); val v2 = r.nextInt(40, 91)
                val dist = t * (v1 + v2)
                return if (r.nextBoolean()) {
                    val wrong = longDistractors(t.toLong(), listOf((dist / v1).toLong(), (dist / v2).toLong(), (dist / (v1 + v2) + 1).toLong(), (dist / (v1 + v2) - 1).toLong()), r)
                    draft(sub, "Dua kendaraan berangkat bersamaan dari kota A dan kota B yang berjarak ${f(dist)} km, saling berlawanan arah dan berhadapan dengan kecepatan $v1 km/jam dan $v2 km/jam. Berapa jam waktu yang dibutuhkan hingga keduanya bertemu?",
                        "$t jam", wrong.map { "$it jam" },
                        "Kecepatan gabungan = $v1 + $v2 = ${v1 + v2} km/jam. Waktu bertemu = ${f(dist)} ÷ ${v1 + v2} = $t jam.")
                } else {
                    val ans = v1.toLong() * t
                    val wrong = longDistractors(ans, listOf(v2.toLong() * t, dist.toLong(), (v1 + v2).toLong() * (t - 1), ans + v1), r)
                    draft(sub, "Dua kendaraan berangkat bersamaan dari kota A dan kota B yang berjarak ${f(dist)} km, saling berhadapan dengan kecepatan $v1 km/jam (dari A) dan $v2 km/jam (dari B). Berapa km jarak yang ditempuh kendaraan dari A hingga keduanya bertemu?",
                        "${f(ans)} km", wrong.map { "${f(it)} km" },
                        "Waktu bertemu = ${f(dist)} ÷ ${v1 + v2} = $t jam. Jarak kendaraan dari A = $v1 × $t = ${f(ans)} km.")
                }
            }
            2 -> {
                val p = r.nextInt(2, 8); var q = r.nextInt(2, 8)
                if (p == q) q += 1
                val unit = r.nextInt(2, 12) * 5000L
                val total = unit * (p + q)
                val a = unit * p; val b = unit * q
                val ask = if (r.nextBoolean()) "bagian yang lebih besar" else "selisih kedua bagian"
                val ans = if (ask == "bagian yang lebih besar") maxOf(a, b) else abs(a - b)
                val wrong = longDistractors(ans, listOf(minOf(a, b), total / 2, total / (p + q), ans + unit, ans - unit), r, 1000)
                return draft(sub, "Uang sebesar ${rp(total)} dibagikan kepada dua orang dengan perbandingan $p : $q. Berapa $ask?",
                    rp(ans), wrong.map { rp(it) },
                    "Jumlah perbandingan = ${p + q}. Satu bagian = ${rp(total)} ÷ ${p + q} = ${rp(unit)}. Bagian: ${rp(a)} dan ${rp(b)}. $ask = ${rp(ans)}.")
            }
            3 -> {
                val h = 10000L * r.nextInt(5, 41); val m = 5 * r.nextInt(4, 13); val x = 5 * r.nextInt(1, 4)
                if (m <= x) return null
                val jualTanda = h / 100 * (100 + m); val jual = jualTanda / 100 * (100 - x)
                if (jualTanda * (100 - x) % 100 != 0L) return null
                val ans = jual - h
                if (ans <= 0) return null
                val wrong = longDistractors(ans, listOf(jualTanda - h, h / 100 * m, jual, h / 100 * (m - x), ans + h / 100 * 5), r, 1000)
                return draft(sub, "Seorang pedagang membeli barang seharga ${rp(h)} lalu menaikkan harganya $m% dari harga beli. Karena sepi pembeli, barang itu dijual dengan diskon $x% dari harga yang sudah dinaikkan. Berapa keuntungan pedagang?",
                    rp(ans), wrong.map { rp(it) },
                    "Harga setelah naik = ${rp(jualTanda)}. Harga jual setelah diskon $x% = ${rp(jual)}. Keuntungan = ${rp(jual)} − ${rp(h)} = ${rp(ans)}.")
            }
            else -> {
                val n = r.nextInt(5, 13); val avg = r.nextInt(60, 86); val k = r.nextInt(1, 5)
                val s = avg + k * (n + 1)
                if (s > 100) return null
                val wrong = longDistractors(s.toLong(), listOf((avg + k).toLong(), (avg + k * n).toLong(), (avg + k * (n + 2)).toLong(), s + 1L, s - 1L), r)
                return draft(sub, "Rata-rata nilai $n siswa adalah $avg. Seorang siswa baru bergabung sehingga rata-rata seluruh siswa menjadi ${avg + k}. Berapa nilai siswa baru tersebut?",
                    "$s", wrong.map { "$it" },
                    "Jumlah nilai awal = $n × $avg = ${n * avg}. Jumlah nilai baru = ${n + 1} × ${avg + k} = ${(n + 1) * (avg + k)}. Nilai siswa baru = ${(n + 1) * (avg + k)} − ${n * avg} = $s.")
            }
        }
    }

    // ------------------------------------------------------------- Silogisme

    private val vocab = listOf(
        listOf("pegawai", "peserta diklat", "penerima penghargaan", "anggota tim inti"),
        listOf("dokter", "pegawai negeri", "lulusan magister", "warga kota"),
        listOf("pelari", "penerima beasiswa", "anggota klub", "peserta lomba"),
        listOf("pedagang", "pemilik toko", "pembayar pajak", "anggota koperasi")
    )

    /** Tipe pernyataan: 0=Semua X adalah Y, 1=Tidak ada X adalah Y, 2=Beberapa X adalah Y, 3=Beberapa X bukan Y. */
    private data class St(val type: Int, val x: Int, val y: Int)

    private fun stText(s: St, names: List<String>): String = when (s.type) {
        0 -> "Semua ${names[s.x]} adalah ${names[s.y]}."
        1 -> "Tidak ada ${names[s.x]} yang merupakan ${names[s.y]}."
        2 -> "Beberapa ${names[s.x]} adalah ${names[s.y]}."
        else -> "Beberapa ${names[s.x]} bukan ${names[s.y]}."
    }

    private fun silogisme(r: Random): Draft? {
        val n = if (r.nextInt(3) == 0) 4 else 3
        val names = r.pick(vocab).shuffled(r).take(n)
        val regions = (1 until (1 shl n)).toList()   // setiap daerah = himpunan istilah yang dimiliki elemen
        val rc = regions.size
        fun has(region: Int, t: Int) = (region shr t) and 1 == 1
        fun maskOf(pred: (Int) -> Boolean): Int { var m = 0; regions.forEachIndexed { i, rg -> if (pred(rg)) m = m or (1 shl i) }; return m }
        fun violate(s: St) = when (s.type) {
            0 -> maskOf { has(it, s.x) && !has(it, s.y) }
            1 -> maskOf { has(it, s.x) && has(it, s.y) }
            else -> 0
        }
        fun witness(s: St) = when (s.type) {
            2 -> maskOf { has(it, s.x) && has(it, s.y) }
            3 -> maskOf { has(it, s.x) && !has(it, s.y) }
            else -> 0
        }
        // Topeng daerah per pernyataan dihitung SEKALI (kode = tipe*16 + x*4 + y); sebelumnya dihitung ulang tiap pemanggilan.
        val maskCache = IntArray(64) { -1 }
        fun maskFor(s: St): Int {
            val code = s.type * 16 + s.x * 4 + s.y
            var m = maskCache[code]
            if (m < 0) { m = if (s.type <= 1) violate(s) else witness(s); maskCache[code] = m }
            return m
        }
        fun holds(model: Int, s: St) = if (s.type <= 1) model and maskFor(s) == 0 else model and maskFor(s) != 0

        val premiseCount = if (n == 4) 3 else (if (r.nextInt(3) == 0) 3 else 2)
        val premises = mutableListOf<St>()
        repeat(premiseCount) {
            val x = r.nextInt(n); var y = r.nextInt(n); while (y == x) y = r.nextInt(n)
            premises.add(St(r.nextInt(4), x, y))
        }
        if (premises.distinct().size != premises.size) return null

        val allModels = 0 until (1 shl rc)
        val s1 = allModels.filter { m -> premises.all { holds(m, it) } }.toIntArray()
        val nonEmptyTerm = IntArray(n) { t -> maskOf { has(it, t) } }
        val s2 = s1.filter { m -> (0 until n).all { t -> m and nonEmptyTerm[t] != 0 } }.toIntArray()
        if (s2.isEmpty()) return null

        val candidates = ArrayList<St>()
        for (t in 0..3) for (x in 0 until n) for (y in 0 until n) if (x != y) candidates.add(St(t, x, y))
        // Sidik jari nilai kebenaran pernyataan atas SEMUA model (64-bit, tanpa membuat string 32 ribu karakter).
        fun truthKey(s: St): Long { var h = -3750763034362895579L; for (m in allModels) h = (h xor (if (holds(m, s)) 1L else 0L)) * 1099511628211L; return h }
        val keyOf = candidates.associateWith { truthKey(it) }
        val premiseKeys = premises.map { keyOf[it] ?: truthKey(it) }.toSet()

        val certain1 = candidates.filter { c -> s1.all { holds(it, c) } && keyOf[c] !in premiseKeys }
        if (certain1.isEmpty()) return null
        val correct = r.pick(certain1)
        val notCertain = candidates.filter { c -> c != correct && !s2.all { holds(it, c) } && keyOf[c] != keyOf[correct] }
        // pengecoh harus punya arti (nilai kebenaran) yang berbeda satu sama lain
        val byKey = notCertain.groupBy { keyOf[it] }.values.map { it.first() }.shuffled(r)
        if (byKey.size < 4) return null
        val wrong = byKey.take(4)

        val text = "Premis:\n" + premises.mapIndexed { i, p -> "${i + 1}. ${stText(p, names)}" }.joinToString("\n") +
            "\nJika semua premis di atas benar, kesimpulan manakah yang PASTI benar?"
        val why = "Kesimpulan \"${stText(correct, names).trimEnd('.')}\" benar pada semua keadaan yang memenuhi premis. " +
            "Kesimpulan lain masih mungkin salah pada sebagian keadaan (diuji dengan semua kemungkinan diagram Venn)."
        return Draft("Silogisme", text, listOf(stText(correct, names)) + wrong.map { stText(it, names) }, 0, why)
    }

    // --------------------------------------------------------------- Analitis

    private val people = listOf("Andi", "Bela", "Citra", "Dedi", "Eka", "Fajar", "Gita", "Hana")

    private sealed class Cn {
        data class Before(val x: Int, val y: Int) : Cn()
        data class Behind(val x: Int, val y: Int) : Cn()
        data class Adj(val x: Int, val y: Int) : Cn()
        data class Gap(val x: Int, val y: Int) : Cn()
        data class NotFirst(val x: Int) : Cn()
        data class NotLast(val x: Int) : Cn()
    }

    /** pos[orang] = posisi 0..4 (0 = paling depan). */
    private fun ok(c: Cn, pos: IntArray) = when (c) {
        is Cn.Before -> pos[c.x] < pos[c.y]
        is Cn.Behind -> pos[c.x] == pos[c.y] + 1
        is Cn.Adj -> abs(pos[c.x] - pos[c.y]) == 1
        is Cn.Gap -> abs(pos[c.x] - pos[c.y]) == 2
        is Cn.NotFirst -> pos[c.x] != 0
        is Cn.NotLast -> pos[c.x] != 4
    }

    private fun perms5(): List<IntArray> {
        val out = ArrayList<IntArray>()
        fun rec(cur: MutableList<Int>, left: List<Int>) {
            if (left.isEmpty()) { val pos = IntArray(5); cur.forEachIndexed { place, person -> pos[person] = place }; out.add(pos); return }
            for (p in left) { cur.add(p); rec(cur, left - p); cur.removeAt(cur.size - 1) }
        }
        rec(mutableListOf(), listOf(0, 1, 2, 3, 4))
        return out
    }

    private val allPerms by lazy { perms5() }

    private fun analitis(r: Random): Draft? {
        val names = people.shuffled(r).take(5)
        val truth = allPerms.random(r)
        val all = ArrayList<Cn>()
        for (x in 0..4) for (y in 0..4) if (x != y) { all.add(Cn.Before(x, y)); all.add(Cn.Behind(x, y)); all.add(Cn.Adj(x, y)); all.add(Cn.Gap(x, y)) }
        for (x in 0..4) { all.add(Cn.NotFirst(x)); all.add(Cn.NotLast(x)) }
        val pool = all.filter { ok(it, truth) }.shuffled(r)

        val chosen = ArrayList<Cn>()
        var consistent = allPerms
        for (c in pool) {
            val next = consistent.filter { ok(c, it) }
            if (next.size == consistent.size) continue // tidak menyempitkan: lewati
            chosen.add(c); consistent = next
            if (chosen.size >= 4 && determined(consistent).isNotEmpty()) break
            if (chosen.size >= 7) return null
        }
        if (chosen.size < 4) return null
        val det = determined(consistent)
        if (det.isEmpty()) return null

        fun t(c: Cn): String = when (c) {
            is Cn.Before -> "${names[c.x]} berada di depan ${names[c.y]}."
            is Cn.Behind -> "${names[c.x]} berada tepat di belakang ${names[c.y]}."
            is Cn.Adj -> "${names[c.x]} dan ${names[c.y]} berdampingan."
            is Cn.Gap -> "Di antara ${names[c.x]} dan ${names[c.y]} terdapat tepat satu orang."
            is Cn.NotFirst -> "${names[c.x]} tidak berada di posisi paling depan."
            is Cn.NotLast -> "${names[c.x]} tidak berada di posisi paling belakang."
        }
        val head = "Lima pegawai (${names.joinToString(", ")}) mengantre di loket pelayanan, posisi ke-1 adalah paling depan. Diketahui:\n" +
            chosen.mapIndexed { i, c -> "${i + 1}. ${t(c)}" }.joinToString("\n")
        val sample = consistent.first()
        val order = (0..4).map { place -> names[(0..4).first { sample[it] == place }] }
        val orderText = "Urutan yang memenuhi: ${order.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString(", ")}" +
            if (consistent.size > 1) " (ada ${consistent.size} urutan yang mungkin, tetapi jawaban soal sama pada semuanya)." else "."

        val (kind, idx) = det.random(r)
        return if (kind == 0) { // posisi ke-idx -> siapa
            val who = (0..4).first { consistent.first()[it] == idx }
            Draft("Analitis", "$head\nSiapa yang berada di posisi ke-${idx + 1}?", listOf(names[who]) + (0..4).filter { it != who }.map { names[it] }, 0,
                "$orderText Pada semua kemungkinan, ${names[who]} berada di posisi ke-${idx + 1}.")
        } else { // orang idx -> posisi berapa
            val place = consistent.first()[idx]
            Draft("Analitis", "$head\nPada posisi ke berapa ${names[idx]} berada?", listOf("Posisi ke-${place + 1}") + (0..4).filter { it != place }.map { "Posisi ke-${it + 1}" }, 0,
                "$orderText Pada semua kemungkinan, ${names[idx]} berada di posisi ke-${place + 1}.")
        }
    }

    /** Daftar pertanyaan yang jawabannya pasti: (0, posisi) = siapa di posisi itu; (1, orang) = posisi orang itu. */
    private fun determined(consistent: List<IntArray>): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (person in 0..4) {
            val places = consistent.map { it[person] }.toSet()
            if (places.size == 1) { out.add(1 to person); out.add(0 to places.first()) }
        }
        return out.distinct()
    }

    // ---------------------------------------------------------- Figural Serial

    private val shapes = listOf("▲", "■", "●", "◆", "★", "▼")
    private val arrows = listOf("↑", "↗", "→", "↘", "↓", "↙", "←", "↖") // searah jarum jam, tiap langkah 45°

    private fun figuralSerial(r: Random): Draft? {
        val sub = "Figural Serial"
        when (r.nextInt(3)) {
            0 -> {
                val m = r.nextInt(3, 5)
                val cyc = shapes.shuffled(r).take(m)
                val seq = List(2 * m + 1) { cyc[it % m] }
                val ans = cyc[(2 * m + 1) % m]
                val wrong = shapes.filter { it != ans }.shuffled(r).take(4)
                return draft(sub, "Perhatikan deret bentuk berikut yang berulang dengan pola tetap:\n${seq.joinToString(" ")} ...\nBentuk berikutnya adalah ...",
                    ans, wrong, "Pola ${cyc.joinToString(" ")} berulang setiap $m bentuk, sehingga bentuk berikutnya adalah $ans.")
            }
            1 -> {
                val step = r.pick(listOf(1, 2, 3)) * (if (r.nextBoolean()) 1 else -1)
                val start = r.nextInt(8)
                val seq = List(5) { arrows[Math.floorMod(start + step * it, 8)] }
                val ans = arrows[Math.floorMod(start + step * 5, 8)]
                val wrong = arrows.filter { it != ans }.shuffled(r).take(4)
                val deg = abs(step) * 45
                return draft(sub, "Perhatikan deret anak panah berikut:\n${seq.joinToString(" ")} ...\nAnak panah berikutnya adalah ...",
                    ans, wrong, "Setiap anak panah diputar $deg° ${if (step > 0) "searah" else "berlawanan arah"} jarum jam dari sebelumnya, sehingga berikutnya $ans.")
            }
            else -> {
                val a = shapes[r.nextInt(shapes.size)]; var b = shapes[r.nextInt(shapes.size)]
                while (b == a) b = shapes[r.nextInt(shapes.size)]
                fun cell(i: Int) = "[" + a.repeat(i) + b + "]"
                val seq = (1..4).map { cell(it) }
                val ans = cell(5)
                val wrong = listOf("[" + a.repeat(4) + b + "]", "[" + a.repeat(6) + b + "]", "[" + b + a.repeat(5) + "]", "[" + a.repeat(5) + "]", "[" + a.repeat(5) + b + b + "]")
                    .filter { it != ans }.distinct().take(4)
                return draft(sub, "Perhatikan deret berikut:\n${seq.joinToString(" ")} ...\nBentuk berikutnya adalah ...",
                    ans, wrong, "Jumlah $a bertambah satu pada tiap langkah dan $b tetap di akhir, sehingga berikutnya $ans.")
            }
        }
    }

    // --------------------------------------------------------- Figural Analogi

    private fun rot(arrow: String, steps: Int) = arrows[Math.floorMod(arrows.indexOf(arrow) + steps, 8)]

    private fun figuralAnalogi(r: Random): Draft? {
        val sub = "Figural Analogi"
        when (r.nextInt(3)) {
            0 -> {
                val s = r.pick(listOf(2, 4, 6, 1, 3)); val a = arrows[r.nextInt(8)]; var c = arrows[r.nextInt(8)]
                while (c == a) c = arrows[r.nextInt(8)]
                val ans = rot(c, s)
                val wrong = arrows.filter { it != ans }.shuffled(r).take(4)
                return draft(sub, "Perhatikan hubungan berikut:\n$a : ${rot(a, s)} = $c : ...\nPasangan yang tepat untuk melengkapi analogi adalah ...",
                    ans, wrong, "Anak panah diputar ${s * 45}° searah jarum jam ($a → ${rot(a, s)}). Pola yang sama pada $c menghasilkan $ans.")
            }
            1 -> {
                // Aturan harus bisa ditarik dari contoh: isi <-> kosong, atau jumlah bentuk dikali m.
                if (r.nextBoolean()) {
                    val filled = listOf("▲", "■", "●", "◆", "★"); val hollow = listOf("△", "□", "○", "◇", "☆")
                    val i = r.nextInt(5); var k = r.nextInt(5)
                    while (k == i) k = r.nextInt(5)
                    val ans = hollow[k]
                    val wrong = (filled + hollow).filter { it != ans }.shuffled(r).take(4)
                    return draft(sub, "Perhatikan hubungan berikut:\n${filled[i]} : ${hollow[i]} = ${filled[k]} : ...\nPasangan yang tepat untuk melengkapi analogi adalah ...",
                        ans, wrong, "Bentuk berisi (penuh) diubah menjadi bentuk kosong yang sama (${filled[i]} → ${hollow[i]}). Maka ${filled[k]} menjadi $ans.")
                } else {
                    val m = r.nextInt(2, 4); val a = r.pick(shapes); var c = r.pick(shapes)
                    while (c == a) c = r.pick(shapes)
                    val ans = c.repeat(m)
                    val wrong = listOf(c.repeat(m + 1), c.repeat(m - 1).ifEmpty { c + c + c + c }, c.repeat(m + 2), a.repeat(m), c).filter { it != ans }.distinct()
                    if (wrong.size < 4) return null
                    return draft(sub, "Perhatikan hubungan berikut:\n$a : ${a.repeat(m)} = $c : ...\nPasangan yang tepat untuk melengkapi analogi adalah ...",
                        ans, wrong.shuffled(r).take(4), "Jumlah bentuk dikalikan $m ($a → ${a.repeat(m)}). Maka $c menjadi $ans.")
                }
            }
            else -> {
                val x = shapes.shuffled(r).take(3); val y = shapes.shuffled(r).take(3)
                if (x == y) return null
                val op = r.nextInt(3)
                fun apply(l: List<String>) = when (op) { 0 -> l.reversed(); 1 -> l.drop(1) + l.first(); else -> listOf(l[1], l[0], l[2]) }
                val opName = when (op) { 0 -> "urutannya dibalik"; 1 -> "bentuk pertama dipindah ke belakang"; else -> "dua bentuk pertama bertukar tempat" }
                val ans = apply(y).joinToString(" ")
                val alt = listOf(y.reversed(), y.drop(1) + y.first(), listOf(y[1], y[0], y[2]), y, y.takeLast(1) + y.dropLast(1), listOf(y[0], y[2], y[1]))
                    .map { it.joinToString(" ") }.filter { it != ans }.distinct()
                if (alt.size < 4) return null
                return draft(sub, "Perhatikan hubungan berikut:\n${x.joinToString(" ")} : ${apply(x).joinToString(" ")} = ${y.joinToString(" ")} : ...\nPasangan yang tepat untuk melengkapi analogi adalah ...",
                    ans, alt.shuffled(r).take(4), "Pada pasangan pertama $opName. Pola yang sama diterapkan pada ${y.joinToString(" ")} menghasilkan $ans.")
            }
        }
    }

    // --------------------------------------------------- Figural Penalaran Matriks

    private fun figuralMatriks(r: Random): Draft? {
        val sub = "Figural Penalaran Matriks"
        if (r.nextBoolean()) {
            val three = shapes.shuffled(r).take(3)
            val shift = r.nextInt(1, 3)
            val grid = List(3) { row -> List(3) { col -> three[(col + shift * row) % 3] } }
            val mr = r.nextInt(3); val mc = r.nextInt(3)
            val ans = grid[mr][mc]
            val rows = grid.mapIndexed { i, row -> "[" + row.mapIndexed { j, s -> if (i == mr && j == mc) "?" else s }.joinToString(" ") + "]" }
            val wrong = shapes.filter { it != ans }.shuffled(r).take(4)
            return draft(sub, "Perhatikan matriks 3×3 berikut. Setiap baris dan setiap kolom memuat ketiga bentuk tepat satu kali.\n${rows.joinToString("\n")}\nBentuk yang tepat untuk menggantikan ? adalah ...",
                ans, wrong, "Setiap baris dan kolom memuat ${three.joinToString(", ")} tepat sekali. Pada baris/kolom yang sama bentuk yang belum muncul adalah $ans.")
        } else {
            val s = shapes[r.nextInt(shapes.size)]
            val grid = List(3) { row -> List(3) { col -> row + col + 1 } } // jumlah simbol = baris + kolom - 1... 1..5
            val mr = r.nextInt(3); val mc = r.nextInt(3)
            val ans = grid[mr][mc]
            val rows = grid.mapIndexed { i, row -> "[" + row.mapIndexed { j, n -> if (i == mr && j == mc) "?" else s.repeat(n) }.joinToString(" | ") + "]" }
            val others = (1..5).filter { it != ans }.map { s.repeat(it) }
            return draft(sub, "Perhatikan matriks 3×3 berikut yang mengikuti pola jumlah simbol tetap.\n${rows.joinToString("\n")}\nIsian yang tepat untuk menggantikan ? adalah ...",
                s.repeat(ans), others, "Jumlah simbol pada baris ke-i dan kolom ke-j adalah i + j − 1. Untuk baris ${mr + 1}, kolom ${mc + 1} jumlahnya $ans.")
        }
    }
}
