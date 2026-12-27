// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankSheetClauses
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank sheet's notes block prints the clause lines the engine applied, from the result.
 *
 * It used to print a hardcoded per-code list kept in the ViewModel, and on the ECP rectangular path that list named
 * Table 4-13 as the cover source - the table that gives 25 mm at fcu 30, while the 35 mm printed two lines above on
 * the same sheet came from Table 2-21 - and called the minimum-steel rule "APP VALUE, TABLE 6-14 HAS NO THICKNESS
 * RULE" while the design applies clause 4-3-2-7 item 1, which is a thickness rule. The ACI and SBC sheets called
 * their minimum steel an app value while those engines apply Table 11.6.1, 9.6.1.2 and Table 7.6.1.1.
 *
 * These assertions pin the sheet's lines to the engine that produced the numbers, so a document an engineer hands
 * over cannot cite a table the number on it did not come from.
 */
class TankSheetClauseLinesTest {

    private val ecpRect = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private val ecpCirc = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
    private val aciRect = ACITank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private val sbcRect = SBCTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)

    private fun line(result: com.civileg.app.domain.calculations.base.TankResult, prefix: String) =
        result.codeRefs.firstOrNull { it.startsWith(prefix) }
            ?: throw AssertionError("no sheet line starts with \"$prefix\" in ${result.codeRefs}")

    @Test
    fun theCoverLineNamesTheTableTheCoverCameFrom() {
        val cover = line(ecpRect, "COVER ")
        // The engine takes 35 mm from Table 2-21 (near-continuous wetting and drying); Table 4-13 Section 3 gives 25.
        assertTrue("the printed cover is the cover the engine used: $cover",
            cover.startsWith("COVER ${ecpRect.coverMm.toInt()} mm:"))
        assertTrue(cover, cover.contains("TABLE 2-21"))
        assertFalse("Table 4-13 is not the source of the 35 mm printed above it: $cover", cover.startsWith("COVER 35 mm: ECP 203-2025 TABLE 4-13"))
        assertTrue("the row Table 4-13 does give is still stated, so the reader sees the comparison: $cover",
            cover.contains("TABLE 4-13 SECTION 3 (25 mm AT fcu 30)"))
    }

    @Test
    fun theMinimumSteelLineNamesTheClauseTheDesignApplied() {
        val minSteel = line(ecpRect, "MIN STEEL")
        assertTrue(minSteel, minSteel.contains("CLAUSE 4-3-2-7 ITEM 1"))
        assertFalse("the design applies a thickness rule, so the sheet may not call it an app value: $minSteel",
            minSteel.contains("TABLE 6-14"))
        // clause 4-3-2-7 item 1 at t = 300 mm: 0.15% + 0.15% x (300 - 200) / 400 = 0.1875%, hand-computed here and
        // printed as a percentage, which is the unit the row uses.
        val expected = "%.3f".format((0.0015 + 0.0015 * (ecpRect.wallThickness - 200.0) / 400.0) * 100.0) + "%"
        assertTrue("expected $expected in $minSteel", minSteel.contains("$expected OF b x t"))
        assertTrue(minSteel, minSteel.contains("AT t = ${ecpRect.wallThickness.toInt()} mm"))
    }

    @Test
    fun eachCodeNamesItsOwnTablesAndNotAnotherCodes() {
        val ecp = ecpRect.codeRefs.joinToString("\n")
        // The sheet names the code and does not print its edition: the export guard refuses an edition year on a
        // sheet and its baseline may only shrink, so this assertion used to require the one string the guard now
        // fails on. Both directions are pinned: the code is named, the year is not.
        assertTrue(ecp, ecp.contains("ECP 203"))
        assertFalse("the ECP sheet may not print the edition year: $ecp", ecp.contains("ECP 203-2025"))
        assertFalse("the ECP sheet may not borrow an ACI table: $ecp", ecp.contains("TABLE 11.6.1"))

        val aci = aciRect.codeRefs.joinToString("\n")
        assertTrue(aci, aci.contains("ACI 318 TABLE 11.6.1"))
        assertTrue(aci, aci.contains("TABLE 7.6.1.1"))
        assertTrue(aci, aci.contains("TABLE 24.3.2"))
        assertFalse("the ACI sheet may not print the ECP cover table: $aci", aci.contains("TABLE 2-21"))
        assertFalse("the ACI sheet may not print the ECP minimum-steel clause: $aci", aci.contains("4-3-2-7"))

        val sbc = sbcRect.codeRefs.joinToString("\n")
        assertTrue(sbc, sbc.contains("SBC 304 TABLE 11.6.1"))
        assertTrue(sbc, sbc.contains("TABLE 7.6.1.1"))
        assertFalse("the SBC sheet may not print the ECP cover table: $sbc", sbc.contains("TABLE 2-21"))
    }

    @Test
    fun theSbcAndAciSheetsSayTanksAreOutsideTheCode() {
        // The engine already carries this as its Code Scope row; the sheet has to print the same sentence.
        assertTrue(aciRect.codeRefs.any { it.contains("1.4.8") && it.contains("EXCLUDES TANKS") })
        assertTrue(sbcRect.codeRefs.any { it.contains("1.4.8") && it.contains("EXCLUDES TANKS") })
        assertFalse("ECP 203 covers water-retaining structures, so its sheet claims no exclusion",
            ecpRect.codeRefs.any { it.contains("EXCLUDES TANKS") })
    }

    @Test
    fun theCircularSheetNamesTheHoopClausesInsteadOfTheWallClauses() {
        val circ = ecpCirc.codeRefs.joinToString("\n")
        assertTrue(circ, circ.contains("HOOP MIN STEEL"))
        assertTrue(circ, circ.contains("CLAUSE 4-3-2-7 ITEM 1"))
        assertFalse("a circular wall has no rectangular wall/base clause line: $circ", circ.contains("BASE BOTTOM FACE"))
    }

    @Test
    fun everySheetLineIsAsciiEnglish() {
        // R5: the exports are English only. A line the DXF cannot print is not a citation.
        val all = ecpRect.codeRefs + ecpCirc.codeRefs + aciRect.codeRefs + sbcRect.codeRefs
        assertTrue("the sheet must carry lines at all", all.isNotEmpty())
        all.forEach { l ->
            assertFalse("non-ASCII in \"$l\"", l.any { it.code > 127 })
            assertFalse("Arabic in \"$l\"", l.any { it.code in 0x0600..0x06FF })
        }
    }

    @Test
    fun theOldHandKeptWordingIsGone() {
        val all = (ecpRect.codeRefs + ecpCirc.codeRefs + aciRect.codeRefs + sbcRect.codeRefs).joinToString("\n")
        assertFalse(all, all.contains("TABLE 6-14 HAS NO THICKNESS RULE"))
        assertFalse(all, all.contains("MIN STEEL: APP VALUE, NO SBC TANK RULE LOCATED"))
        assertFalse(all, all.contains("MIN STEEL: APP VALUE, NO ACI 350 TANK RULE LOCATED"))
        assertFalse(all, all.contains("COVER: ECP 203-2025 TABLE 4-13 (SECTION 3, WATER-RETAINING)"))
    }

    @Test
    fun aResultThatRecordedNothingSaysSoInsteadOfGuessing() {
        // A row saved before the field existed carries the default: no lines. The sheet then prints one line that says
        // nothing was recorded, which is what TankSheetClauses.lines is for; it never prints an empty block.
        assertEquals(listOf(TankSheetClauses.NOT_RECORDED), TankSheetClauses.lines(emptyList()))
        assertEquals(ecpRect.codeRefs, TankSheetClauses.lines(ecpRect.codeRefs))
        assertTrue(ecpRect.codeRefs.isNotEmpty())
    }
}
