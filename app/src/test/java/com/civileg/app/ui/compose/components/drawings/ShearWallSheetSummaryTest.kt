package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.BoundaryElementType
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.ShearWallResult
import com.civileg.app.domain.ShearWallSafetyCheck
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The shear wall sheet's title block.
 *
 * The wall sheet drew no title block at all: the drawing declared a result summary and never read it, so a wall PDF
 * carried no status, no check count, no utilisation, no quantities, no code and no scale, and could not be read on its
 * own. This pins what the wall hands the block and what the block prints, row by row, against the shared
 * [sheetBlockLines] the beam and the tank already print through.
 *
 * The drawing-side half - that the block is actually drawn on the sheet, measured and anchored bottom-right - is a
 * visual fact and is read off the rendered sheet, not asserted here.
 */
class ShearWallSheetSummaryTest {

    private fun resFile(path: String): File {
        val candidates = listOf(File(path), File("app/$path"), File("../app/$path"))
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
    }

    /**
     * The file drew its own text with Paint.drawText and no Arabic branch, the only drawing in the package with a
     * private copy of the helper - so an Arabic label on this sheet rendered as disconnected letters. Arabic now goes
     * through the shared renderer; the Latin path is unchanged, which is why the branch is guarded rather than the
     * whole helper replaced.
     */
    @Test
    fun `the sheet's own text helper shapes Arabic through the shared renderer`() {
        val source = resFile("src/main/java/com/civileg/app/ui/components/drawings/ProfessionalShearWallDrawing.kt").readText()
        assertTrue("the Arabic branch is there",
            source.contains("drawTextAnnotatedStyled(text, x * density, y * density, color, textSize * density, center, bold, rotation)"))
        assertTrue("and it is guarded to Arabic only", source.contains("it.code in 0x0600..0x06FF"))
    }

    private fun rebar() = RebarResult(
        bars = 10, diameter = 16, spacing = 200,
        providedArea = 2010.0, requiredArea = 1800.0, ratio = 0.0025
    )

    private fun check(name: String, value: Double, limit: Double, safe: Boolean = true) =
        ShearWallSafetyCheck(name = name, value = value, limit = limit, unit = "kN", isSafe = safe)

    private val threeChecks = listOf(
        check("Shear", 800.0, 1000.0),
        check("Flexure", 500.0, 700.0),
        check("Slenderness", 20.0, 30.0)
    )

    private fun result(
        safe: Boolean = true,
        checks: List<ShearWallSafetyCheck> = threeChecks,
        unassessed: List<String> = emptyList(),
        concretePerStory: Double = 1.25,
        steelPerStory: Double = 80.0
    ) = ShearWallResult(
        isSafe = safe,
        utilizationRatio = 0.62,
        flexuralOk = safe,
        momentCapacity = 700.0,
        axialCapacity = 2000.0,
        compressionDepth = 120.0,
        verticalReinforcement = rebar(),
        boundaryElementType = BoundaryElementType.NONE,
        boundaryElementReinforcement = null,
        shearCapacity = 1000.0,
        concreteShearCapacity = 700.0,
        steelShearCapacity = 300.0,
        horizontalReinforcement = rebar(),
        slendernessOk = safe,
        slendernessRatio = 20.0,
        couplingBeamResult = null,
        concreteVolumePerStory = concretePerStory,
        steelWeightPerStory = steelPerStory,
        safetyChecks = checks,
        unassessed = unassessed
    )

    private fun block(result: ShearWallResult, stories: Int = 4) = sheetBlockLines(
        shearWallDrawingSummary(result, DesignCode.ECP, stories),
        "Shear Wall Detail",
        DesignCode.ECP.version
    )

    @Test
    fun `the block carries the status, the check count, the utilisation and the quantities`() {
        val rows = block(result()).map { it.first }
        assertEquals("STATUS: SAFE", rows[0])
        assertTrue("the status row is bold: $rows", block(result())[0].second)
        assertTrue("checks row: $rows", rows.contains("CHECKS: 3/3 PASS"))
        assertTrue("utilisation row: $rows", rows.contains("UTIL: 62.0%"))
        assertTrue("concrete row: $rows", rows.contains("CONC: 5.00 m3"))
        assertTrue("steel row: $rows", rows.contains("STEEL: 320.0 kg"))
        assertTrue("the steel figure says what it covers: $rows",
            rows.contains("BASIS: designed bars, per storey x 4 storeys"))
    }

    @Test
    fun `the block carries the title, the code and the scale`() {
        val rows = block(result()).map { it.first }
        assertTrue("title row: $rows", rows.contains("CivilEG - Shear Wall Detail"))
        assertTrue("code row: $rows", rows.contains("CODE: ${DesignCode.ECP.version}"))
        assertTrue("scale row: $rows", rows.contains("SCALE: NTS"))
    }

    @Test
    fun `the basis sentence fits the block's line and says it is per storey`() {
        // SHEET_BLOCK_CHARS is 46 and the row is printed as "BASIS: " + sentence, so the sentence gets 39 characters.
        // A wrapped basis row reads as two facts; this pins one line and the multiplication in it.
        for (stories in listOf(1, 4, 10, 24)) {
            val basisRow = block(result(), stories).map { it.first }.single { it.startsWith("BASIS:") }
            assertTrue("one line at $stories storeys: $basisRow", basisRow.length <= 46)
            assertTrue("says per storey: $basisRow", basisRow.contains("per storey x $stories storeys"))
        }
    }

    @Test
    fun `the storey figure is scaled to the storeys drawn`() {
        // The sheet draws every storey the input gave, so the quantity on it is the storey figure times the storeys.
        val one = block(result(concretePerStory = 1.25, steelPerStory = 80.0), stories = 1).map { it.first }
        assertTrue("one storey concrete: $one", one.contains("CONC: 1.25 m3"))
        assertTrue("one storey steel: $one", one.contains("STEEL: 80.0 kg"))
        val six = block(result(concretePerStory = 1.25, steelPerStory = 80.0), stories = 6).map { it.first }
        assertTrue("six storeys concrete: $six", six.contains("CONC: 7.50 m3"))
        assertTrue("six storeys steel: $six", six.contains("STEEL: 480.0 kg"))
    }

    @Test
    fun `a check the engine declined makes the assessment incomplete and reads UNVERIFIED`() {
        val rows = block(result(unassessed = listOf("Torsion"))).map { it.first }
        assertEquals("STATUS: UNVERIFIED", rows[0])
        // The declined check is not a row on the sheet and not a denominator: the block counts the checks that ran,
        // and says that what it counted is the listed set and not the whole assessment.
        assertTrue("checks row: $rows", rows.contains("CHECKS: 3/3 PASS (LISTED ONLY)"))
    }

    @Test
    fun `a failing check reads UNSAFE whatever the engine's overall says`() {
        val failed = listOf(
            check("Shear", 1200.0, 1000.0, safe = false),
            check("Flexure", 500.0, 700.0),
            check("Slenderness", 20.0, 30.0)
        )
        val rows = block(result(safe = true, checks = failed)).map { it.first }
        assertEquals("STATUS: UNSAFE", rows[0])
        assertTrue("checks row: $rows", rows.contains("CHECKS: 2/3 PASS"))
    }

    @Test
    fun `a wall with no checks reads N A rather than a zero out of zero`() {
        val rows = block(result(checks = emptyList())).map { it.first }
        assertTrue("checks row: $rows", rows.contains("CHECKS: N/A"))
    }

    @Test
    fun `the block a sheet without a summary prints carries the title rows only`() {
        // What the wall sheet printed before this change: it passed no summary, so the block had no result rows.
        val before = sheetBlockLines(null, "Shear Wall Detail", DesignCode.ECP.version).map { it.first }
        assertTrue("no status row without a summary: $before", before.none { it.startsWith("STATUS:") })
        assertTrue("title row only: $before", before.contains("CivilEG - Shear Wall Detail"))
    }
}
