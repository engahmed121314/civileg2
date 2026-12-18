package com.civileg.app.db

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.JointLoadingType
import com.civileg.app.domain.entities.JointTransverseBeams
import com.civileg.app.domain.entities.LoadCombinationFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A saved frame record states the settings it was computed with, and what it does not state is reported rather
 * than filled in with today's defaults.
 *
 * The defect this covers: saveFrameAnalysisDesign wrote no settings at all, so a reopened design took whatever the
 * session held. Braced and unbraced pick different rows of ECP Tables 6-7 and 6-8, so the same record could reopen
 * with a different slenderness verdict than the one it was designed under, while still looking complete.
 *
 * The trap that shapes the reader: Gson instantiates a class without its constructor, so a field absent from old
 * JSON arrives as the JVM default - null for an enum - and not as the Kotlin default. Starting from
 * FrameAnalysisSettings() and copying only the keys the record carries is what keeps "never saved" apart from
 * "saved as the default".
 */
class FrameSettingsCodecTest {

    private fun bracedSbc() = FrameAnalysisSettings(
        designCode = DesignCode.SBC,
        steelFy = 420.0,
        eColumn = 26e6,
        eSteel = 210e6,
        includeSelfWeight = true,
        jointLoadingType = JointLoadingType.TypeII,
        columnBracing = ColumnBracing.Braced,
        columnBracingMinor = ColumnBracing.Unbraced,
        isPartOfSfrs = true,
        seismicSystemCode = "C4",
        loadCombinations = listOf(
            LoadCombinationFrame("1.4DL + 1.7LL", 1.4, 1.7, 0.0, "1.4D + 1.7L"),
            LoadCombinationFrame("1.2DL + 1.6LL + 1.0WL", 1.2, 1.6, 1.0, "1.2D + 1.6L + 1.0W", requiresSpecialCheck = true)
        ),
        jointTransverseBeams = listOf(JointTransverseBeams(nodeId = 3, count = 2, widthMm = 250.0))
    )

    private fun unbracedEcp() = FrameAnalysisSettings(
        designCode = DesignCode.ECP,
        columnBracing = ColumnBracing.Unbraced,
        columnBracingMinor = ColumnBracing.Braced,
        includeSelfWeight = false
    )

    @Test
    fun `a saved record round trips every setting it carries`() {
        val original = bracedSbc()
        val decoded = FrameSettingsCodec.decode(FrameSettingsCodec.encode(original))

        assertTrue("a record written by encode must read back as a settings block", decoded.hadBlock)
        assertEquals("nothing should be reported missing", emptyList<String>(), decoded.missing)
        assertEquals("nothing should be reported invalid", emptyList<String>(), decoded.invalid)
        assertFalse("a complete record needs no review", decoded.needsReview)
        assertFalse("a complete record must not block a verdict", decoded.blocksVerdict)

        assertEquals(original, decoded.settings)
        assertEquals("the in-plane bracing is the input that reverted", ColumnBracing.Braced, decoded.settings.columnBracing)
        assertEquals("the minor axis is a separate declaration", ColumnBracing.Unbraced, decoded.settings.columnBracingMinor)
        assertTrue("self weight changes the analysis", decoded.settings.includeSelfWeight)
        assertEquals("the ULS set is an input", 2L, decoded.settings.loadCombinations.size.toLong())
        assertEquals(1.7, decoded.settings.loadCombinations[0].llFactor, 0.0)
        assertEquals("C4", decoded.settings.seismicSystemCode)
    }

    @Test
    fun `a record written before the settings block reports every key as missing and keeps the Kotlin defaults`() {
        val decoded = FrameSettingsCodec.decode(null)

        assertFalse("no block was written, which is not the same as an empty one", decoded.hadBlock)
        assertEquals(FrameSettingsCodec.KEYS.sorted(), decoded.missing.sorted())
        assertTrue(decoded.needsReview)
        assertTrue("the verdict depends on these", decoded.blocksVerdict)
        assertTrue(
            "the bracing axes must be named as unrestored",
            decoded.blocking.containsAll(listOf("columnBracing", "columnBracingMinor"))
        )
        assertTrue(
            "the joint and seismic inputs change the checks, so they are load-bearing as well",
            decoded.blocking.containsAll(
                listOf("jointLoadingType", "jointTransverseBeams", "isPartOfSfrs", "seismicSystemCode", "eSteel")
            )
        )
        assertFalse(
            "eColumn is read by nothing - the engine computes Ec from fcu per member",
            decoded.blocking.contains("eColumn")
        )
        assertFalse(
            "steelFy has its own key in the record, so its absence here is not a silent default",
            decoded.blocking.contains("steelFy")
        )
        assertEquals(
            "the reader falls back to the Kotlin default, and says so by listing the key as missing",
            FrameAnalysisSettings().columnBracing, decoded.settings.columnBracing
        )
    }

    @Test
    fun `a partial block restores what it states and names what it does not`() {
        val decoded = FrameSettingsCodec.decode("""{"designCode":"ECP","columnBracing":"Braced"}""")

        assertTrue(decoded.hadBlock)
        assertEquals("the stated bracing is restored", ColumnBracing.Braced, decoded.settings.columnBracing)
        assertTrue("a key the record does not carry is missing", decoded.missing.contains("columnBracingMinor"))
        assertTrue("a key the record does not carry is missing", decoded.missing.contains("loadCombinations"))
        assertFalse("a key the record does carry is not missing", decoded.missing.contains("columnBracing"))
        assertTrue("a missing load-bearing key blocks a verdict", decoded.blocksVerdict)
    }

    @Test
    fun `an unreadable value is reported invalid and never guessed`() {
        val decoded = FrameSettingsCodec.decode("""{"columnBracing":"braced-ish","designCode":"ECP"}""")

        assertTrue("a value that is not one of the enum's names is invalid", decoded.invalid.contains("columnBracing"))
        assertEquals(
            "an unreadable bracing must not be guessed into a choice the record never made",
            FrameAnalysisSettings().columnBracing, decoded.settings.columnBracing
        )
        assertTrue(decoded.blocksVerdict)
    }

    @Test
    fun `two records with different settings decode to their own settings, in either order`() {
        val braced = FrameSettingsCodec.decode(FrameSettingsCodec.encode(bracedSbc()))
        val unbraced = FrameSettingsCodec.decode(FrameSettingsCodec.encode(unbracedEcp()))

        assertEquals(ColumnBracing.Braced, braced.settings.columnBracing)
        assertEquals(
            "the second record must not inherit the first: this is the same-session defect",
            ColumnBracing.Unbraced, unbraced.settings.columnBracing
        )
        assertEquals(
            "the minor axis differs between the two records and must follow each record",
            ColumnBracing.Unbraced, braced.settings.columnBracingMinor
        )
        assertEquals(ColumnBracing.Braced, unbraced.settings.columnBracingMinor)
        assertEquals(DesignCode.ECP, unbraced.settings.designCode)
    }

    @Test
    fun `confirming one key leaves the others blocking`() {
        val decoded = FrameSettingsCodec.decode(null)

        val afterOne = FrameSettingsCodec.remainingBlocking(decoded, setOf("columnBracing"))
        assertFalse("the confirmed key drops out", afterOne.contains("columnBracing"))
        assertTrue("the other bracing axis still blocks", afterOne.contains("columnBracingMinor"))
        assertTrue("the ULS set still blocks", afterOne.contains("loadCombinations"))

        val afterAll = FrameSettingsCodec.remainingBlocking(decoded, decoded.blocking.toSet())
        assertTrue("every load-bearing key confirmed leaves nothing blocking", afterAll.isEmpty())
    }

    @Test
    fun `a damaged block is reported, not read as an empty one`() {
        val decoded = FrameSettingsCodec.decode("{not json")

        assertTrue("the block was written, so it is not absent", decoded.hadBlock)
        assertTrue("every key it failed to state is named", decoded.invalid.isNotEmpty())
        assertTrue(decoded.blocksVerdict)
        assertEquals(FrameAnalysisSettings().columnBracing, decoded.settings.columnBracing)
    }
    @Test
    fun missingCombinationsPreviewTheRecordedCodesDefaultsWithoutConfirmingThem() {
        val decoded = FrameSettingsCodec.decode("""{"designCode":"ACI"}""")
        assertEquals(DesignCode.ACI, decoded.settings.designCode)
        assertEquals(FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ACI), decoded.settings.loadCombinations)
        assertTrue("loadCombinations" in decoded.blocking)
    }
}
