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
        "domain/calculations/FlatSlab318Core.kt" to 2,
        "domain/calculations/aci/ACIRetainingWall.kt" to 2,
        "domain/calculations/aci/ACIStaircase.kt" to 2,
        "domain/calculations/aci/ACITank.kt" to 3,
        "domain/calculations/base/WaffleBeamDesign.kt" to 3,
        "domain/calculations/ecp/ECPFlatSlab.kt" to 2,
        "domain/calculations/ecp/ECPRetainingWall.kt" to 3,
        // ECPShearWall.kt marks eight floors, each a provided >= required comparison: wall thickness 120 mm (6-5-1-1),
        // vertical steel total of both faces >= 0.40 % (Table 6-14), the bending row's tension-side ratio (Table 6-14),
        // the end-zone As,prov >= As,req, the horizontal steel ratio against the 0.25 % or 0.30 % minimum the fyv
        // column sets (Table 6-14), and the ductile wall's vertical minimum (0.25 %, 6-8-3-3-1). Two more joined with
        // the ECP wall rows: the flexural strength against the larger of Mcr and the applied moment (6-8-3-4 c), where
        // the provided side is Mn and the limit is that larger moment, and the diagonal bars per group against the
        // four 6-8-3-7 (d) requires. The horizontal spacing ceiling beside them is a maximum, so it does not count.
        "domain/calculations/ecp/ECPShearWall.kt" to 8,
        "domain/calculations/ecp/ECPStaircase.kt" to 6,
        // ECPTank.kt marks four floors: the wall's vertical row (each face against the band, the Table 6-14 tension-face
        // value and half of the table's 0.40% two-face total), the wall's horizontal row (the total of the two faces
        // against clause 6-5-2-2's 0.25% or 0.30%), and the circular wall's two - the hoop steel over both layers
        // against the same 0.25% or 0.30% floor, and the hoop bar diameter against the 8 mm floor the clause sets.
        // The spacing rows beside them are ceilings, so they take no mark, and the horizontal bar-diameter limit is
        // applied when the bar is chosen rather than carried as a row.
        // Two more joined with clause 6-5-2-2-1's vertical limits: the total vertical steel against 0.50% of Ac,req
        // (the section the design required, read as b x d_req at Table 4-1's kMax - an app reading the row states), and
        // the vertical bar diameter against the clause's 10 mm floor. The 4% of b.t cap and the 250 mm spacing row
        // beside them are ceilings and take no mark.
        // Eight: the two anchorage rows (the wall-base lap within the wall, the base bar's development within the base)
        // are floors measured against the design's own geometry.
        "domain/calculations/ecp/ECPTank.kt" to 8,
        // SBCShearWall.kt marks three floors: the web reinforcement row, rho_l and rho_t >= 0.0025 (SBC 18.10.2.1),
        // whose value is the smaller of the two provided ratios and whose limit is the 0.25 % the code sets, and the
        // two rows the Table 11.6.1 change added - the vertical and the horizontal minimum that govern a wall below
        // 0.5 phi Vc, each a provided ratio against the table's own row. The spacing rows beside them are ceilings.
        "domain/calculations/sbc/SBCShearWall.kt" to 3,
        "domain/calculations/sbc/SBCRetainingWall.kt" to 2,
        "domain/calculations/sbc/SBCStaircase.kt" to 2,
        // Two, not three: the uplift safety-factor row was removed, because SBC 304 prints no uplift, buoyancy or
        // flotation rule and a row with an app limit judges a tank against a number nobody printed. The ratio is stated
        // in the notes and on the sheet instead. The file's two remaining floors are the min-steel rows.
        "domain/calculations/sbc/SBCTank.kt" to 2,
        // The strap beam's two bar-placement rows joined this file with the report fix that made a refused row
        // fail the verdict. Both are floors - the value is the clear gap the chosen bars leave, the limit the
        // minimum the code requires - and no existing row in this file changed direction.
        "domain/calculations/utils/CalculatorEngine.kt" to 13,
        "utils/QualityControlEngine.kt" to 14,
        "utils/QualityControlEngineNew.kt" to 53,
        "viewmodel/RaftFoundationViewModel.kt" to 2,
        // The strip footing's flexure row joined this file: provided against required area, a floor whose limit is the
        // area the section needs. Its label names the rule that set the minimum when a minimum governs, which is a
        // statement about the same row, not a second row.
        "viewmodel/StripFoundationViewModel.kt" to 3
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
