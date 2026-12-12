package com.civileg.app.utils.exporters

import com.civileg.app.domain.entities.CheckDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guard for the limit-direction census behind the report's check table.
 *
 * The table prints one limit cell per row under a single "Value | Limit" header. A row whose limit is a
 * floor (provided >= required, a factor of safety, a minimum thickness) has to carry
 * [CheckDirection.MINIMUM], or its cell prints a bare number that reads as a ceiling and a passing row
 * looks like an arithmetic contradiction: "0.23 | 0.21 PASS".
 *
 * [floorRowsPerFile] is the census read from the engines: for each file, how many rows accept on a floor.
 * The counts are exact in both directions. Removing a mark from a listed row drops the count and fails
 * here; adding a floor row raises it and also fails until the census is extended, so no row can join or
 * leave the list silently.
 *
 * The total is derived from the map, never typed. [every file that marks MINIMUM is in the census] walks the
 * whole source tree and fails when a file outside the map carries a mark, or a listed file loses all of
 * them. The occurrence counts are text counts, not proof: a comment naming CheckDirection.MINIMUM, or two
 * marks on one line, moves a count without a row changing. They are a coarse guard, not an exact one.
 *
 * What this does not catch: a brand-new floor row added with no mark at all. Deciding a row's direction is
 * a reading of its predicate, and the source cannot be searched for it reliably (ColumnDesignEngine's
 * "Axial Capacity" passes on ">=" too, with its cells in the other order), so that judgement stays with
 * the reviewer and this table is where it is recorded.
 */
class LimitDirectionCensusTest {

    /** Path under app/src/main/java/com/civileg/app/ to the number of floor-type rows built there. */
    private val floorRowsPerFile = mapOf(
        "domain/calculations/BeamDesignEngine.kt" to 2,
        "domain/calculations/FlatSlab318Core.kt" to 2,
        "domain/calculations/aci/ACIRetainingWall.kt" to 2,
        "domain/calculations/aci/ACIStaircase.kt" to 2,
        "domain/calculations/aci/ACITank.kt" to 3,
        "domain/calculations/base/WaffleBeamDesign.kt" to 3,
        "domain/calculations/ecp/ECPFlatSlab.kt" to 2,
        "domain/calculations/ecp/ECPRetainingWall.kt" to 3,
        // ECPShearWall.kt marks four floors, each a provided >= required comparison: wall thickness 120 mm (6-5-1-1),
        // vertical steel total of both faces >= 0.40 % (Table 6-14), the bending row's tension-side ratio (Table 6-14),
        // and the end-zone As,prov >= As,req. The middle two arrived with the stress-state row, and the value in both is
        // the provided steel, so both are floors: two rows joined the file and the census follows them.
        "domain/calculations/ecp/ECPShearWall.kt" to 4,
        "domain/calculations/ecp/ECPStaircase.kt" to 6,
        // ECPTank.kt marks nine floors and every one of them is a provided >= required comparison: the two cover rows
        // (Table 4-13 and Table 2-21 both set minima, and the cover is in no case less than the largest bar), the
        // horizontal steel of both faces and the circular wall's two hoop layers (clause 6-5-2-2-2, 0.25 % or 0.30 % of
        // b.t), the face reinforcement ratio and the vertical steel of both faces (clause 6-5-2-2-1 with Table 6-14,
        // 0.40 % on the two faces), the 0.50 % of Ac,req floor, and the vertical and hoop bar diameter minimums. Eight of
        // the nine joined with the horizontal-steel, hoop-row and vertical-limit commits, which raised the count without
        // raising the census; this line follows them.
        "domain/calculations/ecp/ECPTank.kt" to 9,
        "domain/calculations/sbc/SBCRetainingWall.kt" to 2,
        "domain/calculations/sbc/SBCStaircase.kt" to 2,
        "domain/calculations/sbc/SBCTank.kt" to 3,
        // The strap beam's two bar-placement rows joined this file with the report fix that made a refused row
        // fail the verdict. Both are floors - the value is the clear gap the chosen bars leave, the limit the
        // minimum the code requires - and no existing row in this file changed direction.
        "domain/calculations/utils/CalculatorEngine.kt" to 13,
        "utils/QualityControlEngine.kt" to 14,
        "utils/QualityControlEngineNew.kt" to 53,
        "viewmodel/RaftFoundationViewModel.kt" to 2,
        "viewmodel/StripFoundationViewModel.kt" to 2
    )

    @Test
    fun `every row in the census is marked minimum`() {
        val root = sourceRoot()
        var total = 0
        floorRowsPerFile.forEach { (path, expected) ->
            val file = File(root, path)
            assertTrue("census file is missing: " + file.absolutePath, file.isFile)
            val marked = Regex("CheckDirection\\.MINIMUM").findAll(file.readText()).count()
            assertEquals(
                path + ": floor-type rows marked MINIMUM (a removed mark, or a new row, means the census changed)",
                expected,
                marked
            )
            total += marked
        }
        assertEquals("floor-type rows across the census", floorRowsPerFile.values.sum(), total)
    }

    @Test
    fun `every file that marks MINIMUM is in the census`() {
        val root = sourceRoot()
        val marked = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.readText().contains("CheckDirection.MINIMUM") }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .toSet()
        val listed = floorRowsPerFile.keys
        assertEquals(
            "files marking MINIMUM but missing from the census: " + (marked - listed) +
                "; census files with no mark left: " + (listed - marked),
            listed,
            marked
        )
        val rows = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sumOf { Regex("CheckDirection\\.MINIMUM").findAll(it.readText()).count() }
        assertEquals("MINIMUM marks across the source tree", floorRowsPerFile.values.sum(), rows)
    }

    @Test
    fun `a minimum limit prints its direction and a capacity limit stays bare`() {
        val minimum = ProfessionalEnglishPdfReporter.SafetyCheck(
            name = "Wall Reinforcement Ratio", calculated = 0.23, limit = 0.21, unit = "%", passed = true,
            direction = CheckDirection.MINIMUM
        )
        assertEquals("≥ 0.21", ProfessionalEnglishPdfReporter.limitCellText(minimum))

        val capacity = ProfessionalEnglishPdfReporter.SafetyCheck(
            name = "Wall Shear", calculated = 18.40, limit = 192.48, unit = "kN", passed = true
        )
        assertEquals("192.48", ProfessionalEnglishPdfReporter.limitCellText(capacity))

        val unassessed = ProfessionalEnglishPdfReporter.SafetyCheck(
            name = "Not assessed", calculated = Double.NaN, limit = Double.NaN, unit = "", passed = false,
            notAssessed = true
        )
        assertEquals("---", ProfessionalEnglishPdfReporter.limitCellText(unassessed))
    }

    private fun sourceRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/civileg/app"),
            File("app/src/main/java/com/civileg/app"),
            File("../app/src/main/java/com/civileg/app")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError(
                "source tree not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
    }
}
