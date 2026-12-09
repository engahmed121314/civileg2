package com.civileg.app.domain.calculations.utils

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stock-length label and the not-calculated sentence are shown on the raft page, so both languages must carry them.
 * A plain JVM test has no resource table: the two strings.xml files are read as text, which is what the app ships.
 */
class RaftStockStringsTest {
    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    private fun value(xml: File, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(xml.readText())?.groupValues?.get(1)

    private val keys = listOf(
        "raft_stock_length_optional", "raft_cut_not_calculated",
        "raft_steel_weight_includes_laps", "raft_boq_steel_includes_laps"
    )

    @Test
    fun bothLanguagesCarryTheStockLengthStrings() {
        val en = res("main/res/values/strings.xml")
        val ar = res("main/res/values-ar/strings.xml")
        keys.forEach { k ->
            val e = value(en, k)
            val a = value(ar, k)
            assertTrue("$k missing in values", e != null && e.isNotBlank())
            assertTrue("$k missing in values-ar", a != null && a.isNotBlank())
            assertTrue("$k carries the English text in values-ar", a != e)
            assertTrue("$k has no Arabic letters in values-ar", a!!.any { it in '\u0600'..'\u06FF' })
        }
    }
}
