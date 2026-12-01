package com.civileg.core.text

import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** Proof that com.civileg.core.text.format matches java.util.Formatter(Locale.US) for every shape the engines use. */
class FormatParityTest {
    private fun java(fmt: String, vararg a: Any?) = String.format(Locale.US, fmt, *a)
    private fun mine(fmt: String, vararg a: Any?) = formatUs(fmt, a)

    private val doubles = listOf(
        0.0, -0.0, 0.5, 1.5, 2.5, 0.05, 0.15, 0.25, 0.35, 1.005, 2.675, 999.95, 999999.5, 0.04, -0.04, -0.05, 1e-7, 123456789.987654321,
        1e15, 1e21, 12345.0, 0.1 + 0.2, 9.999, 99.995, 9.5, 0.95, 19.99, 3.14159265, -273.15, 1234567.891, 0.001, 0.0005, 0.00049, 1e-5, 4.35, 8.345, 1.0E10, 100.0,
        Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE, Double.MIN_VALUE
    )

    @Test fun fixedAndExp() {
        for (v in doubles) for (d in 0..6) {
            assertEquals("%.${d}f v=$v", java("%.${d}f", v), mine("%.${d}f", v))
            assertEquals("%,.${d}f v=$v", java("%,.${d}f", v), mine("%,.${d}f", v))
            if (v.isFinite()) {
                assertEquals("%.${d}e v=$v", java("%.${d}e", v), mine("%.${d}e", v))
                assertEquals("%.${d}E v=$v", java("%.${d}E", v), mine("%.${d}E", v))
            }
        }
    }

    @Test fun widthAndFlags() {
        for (v in doubles.filter { it.isFinite() }) for (spec in listOf("%8.2f", "%-8.2f|", "%08.2f", "%+.1f", "% .1f", "%+08.3f", "%12.4f", "%-12.0f|", "%f", "%.3e", "%12.3e")) {
            assertEquals("$spec v=$v", java(spec, v), mine(spec, v))
        }
        for (n in listOf(0, 1, -1, 7, 42, -42, 12345, -12345, 1234567, Int.MAX_VALUE, Int.MIN_VALUE)) for (spec in listOf("%d", "%5d", "%-5d|", "%05d", "%02d", "%+d", "% d", "%,d", "%x", "%X", "%04X", "%08x")) {
            assertEquals("$spec n=$n", java(spec, n), mine(spec, n))
        }
        for (n in listOf(0L, 5L, -5L, 123456789012L, Long.MAX_VALUE, Long.MIN_VALUE)) for (spec in listOf("%d", "%,d", "%20d", "%x")) {
            assertEquals("$spec n=$n", java(spec, n), mine(spec, n))
        }
        for (s in listOf("", "abc", "kN.m", "ع")) for (spec in listOf("%s", "%5s", "%-5s|", "%.2s", "%S")) {
            assertEquals("$spec s=$s", java(spec, s), mine(spec, s))
        }
        assertEquals(java("100%% of %s", "x"), mine("100%% of %s", "x"))
        assertEquals(java("%s and %s", 1.5, 2), mine("%s and %s", 1.5, 2))
        assertEquals(java("%2\$s %1\$s", "a", "b"), mine("%2\$s %1\$s", "a", "b"))
        assertEquals(java("a%nb"), mine("a%nb"))
    }

    /** Every literal format string found in the engines, with generated arguments of the type each conversion needs. */
    @Test fun corpusOfRealFormatStrings() {
        val lines = javaClass.getResourceAsStream("/format-corpus.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }
        val r = Random(11)
        val conv = Regex("%(?:(\\d+)\\$)?[-0+ ,]*\\d*(?:\\.\\d+)?([a-zA-Z%])")
        var checked = 0
        for (raw in lines) {
            val fmt = raw.replace("\\\"", "\"").replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\")
            val convs = conv.findAll(fmt).map { it.groupValues[2] }.filter { it != "%" && it != "n" }.toList()
            if (convs.any { it !in listOf("f", "e", "E", "d", "s", "S", "x", "X") }) continue
            repeat(40) {
                val args: Array<Any> = convs.map<String, Any> { c ->
                    when (c) {
                        "f", "e", "E" -> (r.nextDouble() - 0.3) * java.lang.Math.pow(10.0, r.nextInt(-5, 9).toDouble())
                        "d", "x", "X" -> r.nextInt(-1000, 100000)
                        else -> if (r.nextBoolean()) "txt${r.nextInt(100)}" else r.nextDouble() * 100
                    }
                }.toTypedArray()
                assertEquals("fmt=$fmt args=${args.toList()}", java(fmt, *args), mine(fmt, *args))
                checked++
            }
        }
        println("FORMATPARITY corpus=${lines.size} checks=$checked")
        assert(checked > 5000) { "corpus too small: $checked" }
    }

    @Test fun randomFixed() {
        val r = Random(7)
        var bad = 0
        repeat(300_000) {
            val v = (r.nextDouble() - 0.5) * java.lang.Math.pow(10.0, r.nextInt(-6, 12).toDouble())
            val d = r.nextInt(0, 7)
            val spec = if (r.nextBoolean()) "%.${d}f" else "%,.${d}f"
            if (java(spec, v) != mine(spec, v)) bad++
        }
        assertEquals(0, bad)
    }

    @Test fun extensionShapes() {
        assertEquals("1.50 kN", "%.2f kN".format(1.5))
        assertEquals("12", String.format("%d", 12))
    }
}
