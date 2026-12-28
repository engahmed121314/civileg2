package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shear wall page's calculation steps.
 *
 * The page rendered none: the engine built no list, the screen had no card and the report had nothing to print,
 * while seventeen other pages carried the same card. The steps are the engine's own numbers, so the test holds
 * every step against the result field it explains rather than against a sentence. A check the engine declined is a
 * named NOT_RUN step, not a gap: the report prints that sentence in `unassessed`, and a screen that dropped it would
 * show less than the paper.
 */
class ECPShearWallCalculationStepsTest {

    private fun ductileWall(
        clearHeight: Double? = 3000.0,
        tieDiameter: Double? = 10.0,
        tieDiameterCleared: Boolean = false,
        // The effective depth the Eq 6-65 stress check needs. The code defines no wall d for qu = Q/(bw d),
        // so the page takes it as an input; without it the engine declines that row and says so.
        shearDepth: Double? = 3200.0
    ) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 5000.0,
        shearForce = 800.0,
        bendingMoment = 3000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        clearHeight = clearHeight,
        shearDepth = shearDepth,
        endZoneLength = 800.0,
        endBarCount = 6,
        endBarDiameter = 16.0,
        tieDiameter = tieDiameter,
        tieDiameterCleared = tieDiameterCleared
    )

    private fun stepTitled(res: ShearWallResult, title: String): CalculationStep =
        res.calculationSteps.firstOrNull { it.title == title }
            ?: throw AssertionError("no step titled '$title'; steps = ${res.calculationSteps.map { it.title }}")

    private fun hasStepTitled(res: ShearWallResult, title: String): Boolean =
        res.calculationSteps.any { it.title == title }

    /** A step by what it explains, whatever its number: a declined check changes how many steps come before it. */
    private fun hasStepEndingWith(res: ShearWallResult, title: String): Boolean =
        res.calculationSteps.any { it.title.endsWith(": $title") }

    @Test
    fun aDesignedWallCarriesItsStepsNumberedWithoutAGap() {
        val res = ECPShearWall().designWall(ductileWall())
        val steps = res.calculationSteps
        assertTrue("the page has no steps at all: $steps", steps.isNotEmpty())
        assertEquals(
            "step numbers are 1..n with no gap: ${steps.map { it.stepNumber }}",
            (1..steps.size).toList(),
            steps.map { it.stepNumber }
        )
        // Every step says something a reader can check: a title and a result, and no step without either.
        steps.forEach { step ->
            assertTrue("step ${step.stepNumber} has no title", step.title.contains("Step ${step.stepNumber}: "))
            assertTrue("step ${step.stepNumber} has no result", step.result.isNotBlank())
        }
    }

    @Test
    fun everyStepsNumberEqualsTheResultFieldItExplains() {
        val res = ECPShearWall().designWall(ductileWall())

        val section = stepTitled(res, "Step 1: Section")
        assertTrue("Hw = 3000 mm x 10 stories: ${section.result}",
            section.result.contains("%.0f".format(3000.0 * 10)))

        val flexure = stepTitled(res, "Step 2: Flexural capacity")
        assertTrue("c: ${flexure.result}", flexure.result.contains("%.1f".format(res.neutralAxisDepth)))
        assertTrue("a: ${flexure.result}", flexure.result.contains("%.1f".format(res.compressionDepth)))
        assertTrue("Mn: ${flexure.result}", flexure.result.contains("%.1f".format(res.momentCapacity)))
        assertEquals(res.flexuralOk, flexure.isPass)

        val vertical = stepTitled(res, "Step 3: Vertical reinforcement")
        assertTrue("bars and spacing: ${vertical.result}",
            vertical.result.contains("${res.verticalReinforcement.bars}Φ${res.verticalReinforcement.diameter} @ ${res.verticalReinforcement.spacing} mm"))
        assertTrue("provided area: ${vertical.result}",
            vertical.result.contains("%.0f".format(res.verticalReinforcement.providedArea)))

        val horizontal = stepTitled(res, "Step 4: Horizontal reinforcement")
        assertTrue("bars and spacing: ${horizontal.result}",
            horizontal.result.contains("${res.horizontalReinforcement.bars}Φ${res.horizontalReinforcement.diameter} @ ${res.horizontalReinforcement.spacing} mm"))
        assertTrue("provided area: ${horizontal.result}",
            horizontal.result.contains("%.0f".format(res.horizontalReinforcement.providedArea)))

        val shearRow = res.safetyChecks.first { it.name.startsWith("Wall shear") }
        val shear = stepTitled(res, "Step 5: Wall shear, critical zone")
        assertTrue("qu: ${shear.result}", shear.result.contains("%.3f".format(shearRow.value)))
        assertTrue("qumax: ${shear.result}", shear.result.contains("%.3f".format(shearRow.limit)))
        assertEquals(shearRow.isSafe, shear.isPass)

        val be = res.boundaryElementReinforcement!!
        val boundary = stepTitled(res, "Step 6: Boundary element")
        assertTrue("zone length: ${boundary.result}",
            boundary.result.contains("%.0f".format(res.boundaryElementLength)))
        assertTrue("end-bar area: ${boundary.result}",
            boundary.result.contains("%.0f".format(be.providedArea)))
        // The sheet prints phi two rows away for the strength-reduction factor, so the bar count and diameter in the
        // values line carry the diameter sign; the numbers stay asserted here so the sign cannot be bought with them.
        assertTrue("end bars and diameter: ${boundary.formulaWithValues}",
            boundary.formulaWithValues.contains("${be.bars}Φ${be.diameter}"))
        assertEquals(be.ratio >= 1.0, boundary.isPass)

        val slenderness = stepTitled(res, "Step 7: Slenderness")
        assertTrue("hu/bw: ${slenderness.result}",
            slenderness.result.contains("%.2f".format(res.slendernessRatio)))
        assertEquals(res.slendernessOk, slenderness.isPass)

        // No step beyond the ones held above: a new step cannot be added without a field assertion here.
        assertEquals(
            listOf(
                "Step 1: Section",
                "Step 2: Flexural capacity",
                "Step 3: Vertical reinforcement",
                "Step 4: Horizontal reinforcement",
                "Step 5: Wall shear, critical zone",
                "Step 6: Boundary element",
                "Step 7: Slenderness"
            ),
            res.calculationSteps.map { it.title }
        )
    }

    @Test
    fun aDeclinedTieSpacingIsANamedStepNotAGap() {
        val res = ECPShearWall().designWall(ductileWall(tieDiameter = null, tieDiameterCleared = true))
        val declined = res.calculationSteps.filter { it.status == StepStatus.NOT_RUN }
        assertTrue("the refusal is a step: ${res.calculationSteps.map { it.title }}", declined.isNotEmpty())
        assertTrue("the step names the tie spacing it refused: ${declined.map { it.result }}",
            declined.any { it.result.contains("Tie spacing s0") })
        // The same sentence the report prints, so the screen and the paper cannot say different things.
        assertTrue("the step repeats the result's own reason",
            declined.any { step -> res.unassessed.any { it == step.result } })
        // A step that reports no check is not a pass.
        declined.forEach { assertFalse("NOT_RUN must not read as a pass: ${it.title}", it.isPass) }
        // The boundary element step is still there: declining the tie spacing did not delete the design.
        assertTrue(hasStepEndingWith(res, "Boundary element"))
    }

    @Test
    fun aDeclinedSlendernessCheckIsANamedStepNotAGap() {
        val res = ECPShearWall().designWall(ductileWall(clearHeight = null))
        assertFalse("no hu, no ratio: the check did not run", res.slendernessRatio.isFinite())
        val declined = res.calculationSteps.filter { it.status == StepStatus.NOT_RUN }
        assertTrue("the missing storey height is a step: ${declined.map { it.result }}",
            declined.any { it.result.contains("clear storey height hu not entered") })
    }

    @Test
    fun anOrdinaryWallGetsNoShearStrengthStepBecauseItHasNoSuchResult() {
        // 6-5 states no in-plane shear strength for a reinforced wall, so the engine makes no such check and the
        // result carries no such field. A step saying "not assessed" would read as a check a user could satisfy.
        val ordinary = ShearWallInput(
            wallType = WallType.ORDINARY,
            wallLength = 4000.0,
            wallThickness = 300.0,
            wallHeight = 3000.0,
            numberOfStories = 10,
            axialLoad = 5000.0,
            shearForce = 800.0,
            bendingMoment = 3000.0,
            fcu = 30.0,
            fy = 400.0,
            fyv = 240.0,
            clearCover = 25.0,
            clearHeight = 3000.0,
            endZoneLength = 800.0,
            endBarCount = 6,
            endBarDiameter = 16.0
        )
        val res = ECPShearWall().designWall(ordinary)
        assertTrue("the page still traces what it did compute", res.calculationSteps.isNotEmpty())
        assertFalse("no shear strength step on an ordinary wall: ${res.calculationSteps.map { it.title }}",
            hasStepTitled(res, "Step 5: Wall shear, critical zone"))
        assertFalse("no shear step under another title either",
            res.calculationSteps.any { it.title.contains("shear", ignoreCase = true) })
    }

    @Test
    fun theCodesWhoseEngineBuildsNoStepsAreTheOnesThePageSaysSoOn() {
        // The page offers three codes and CalculationFactory.getShearWallDesign (CalculationFactory.kt:214) hands
        // each its own engine. All three engines build their traces now, so no code reaches the page's "not built for
        // this code yet" notice: the notice stays for a code that has none, and this test is what says the three that
        // exist do not need it.
        val aci = ACIShearWall().designWall(ductileWall())
        val sbc = SBCShearWall().designWall(ductileWall())
        assertFalse("ACI builds its steps now: ${aci.calculationSteps.map { it.title }}",
            aci.calculationSteps.isEmpty())
        assertFalse("SBC builds its steps now: ${sbc.calculationSteps.map { it.title }}",
            sbc.calculationSteps.isEmpty())
    }
}
