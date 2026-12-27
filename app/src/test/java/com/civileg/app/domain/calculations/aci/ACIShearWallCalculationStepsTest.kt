// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult
import com.civileg.app.domain.WallType
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI wall page's calculation steps.
 *
 * The ECP engine's trace landed first; this one mirrors the same rule on the ACI route, whose numbers come from the
 * SBC 304 text and whose section reports phi at the strain it reaches. Every step is held against the result field it
 * explains, and every check the engine declines is a named NOT_RUN step carrying the engine's own sentence, because
 * the report prints that sentence and a screen without it would show less than the paper.
 */
class ACIShearWallCalculationStepsTest {

    // An ordinary wall: the ACI page's flexure and axial rows come from the shared SBC 304 flexure, and that route
    // declines a special wall outright ("placement of the concentrated end steel is not specified"). The special
    // case is its own test below, where the decline is what is being asserted.
    private fun wall() = ShearWallInput(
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
        fyv = 250.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        endZoneLength = 800.0,
        endBarCount = 6,
        endBarDiameter = 16.0,
        tieDiameter = 10.0
    )

    private fun stepTitled(res: ShearWallResult, title: String): CalculationStep =
        res.calculationSteps.firstOrNull { it.title == title }
            ?: throw AssertionError("no step titled '$title'; steps = ${res.calculationSteps.map { it.title }}")

    @Test
    fun aDesignedWallCarriesItsStepsNumberedWithoutAGap() {
        val res = ACIShearWall().designWall(wall())
        val steps = res.calculationSteps
        assertTrue("the page has no steps at all: $steps", steps.isNotEmpty())
        assertEquals(
            "step numbers are 1..n with no gap: ${steps.map { it.stepNumber }}",
            (1..steps.size).toList(),
            steps.map { it.stepNumber }
        )
        steps.forEach { step ->
            assertTrue("step ${step.stepNumber} has no title", step.title.contains("Step ${step.stepNumber}: "))
            assertTrue("step ${step.stepNumber} has no result", step.result.isNotBlank())
        }
    }

    @Test
    fun everyStepsNumberEqualsTheResultFieldItExplains() {
        val res = ACIShearWall().designWall(wall())

        val section = stepTitled(res, "Step 1: Section")
        assertTrue("Hw = 3000 mm x 10 stories: ${section.result}",
            section.result.contains("%.0f".format(3000.0 * 10)))

        val flexure = stepTitled(res, "Step 2: Flexural capacity")
        assertTrue("phi Mn: ${flexure.result}", flexure.result.contains("%.1f".format(res.momentCapacity)))
        assertTrue("c: ${flexure.result}", flexure.result.contains("%.1f".format(res.neutralAxisDepth)))
        assertTrue("a: ${flexure.result}", flexure.result.contains("%.1f".format(res.compressionDepth)))
        assertEquals(res.flexuralOk, flexure.isPass)

        val axial = stepTitled(res, "Step 3: Axial capacity")
        assertTrue("phi Pn,max: ${axial.result}", axial.result.contains("%.0f".format(res.axialCapacity)))

        val vertical = stepTitled(res, "Step 4: Vertical reinforcement")
        assertTrue("bars and spacing: ${vertical.result}",
            vertical.result.contains("${res.verticalReinforcement.bars} phi ${res.verticalReinforcement.diameter} @ ${res.verticalReinforcement.spacing} mm"))
        assertTrue("provided area: ${vertical.result}",
            vertical.result.contains("%.0f".format(res.verticalReinforcement.providedArea)))

        val horizontal = stepTitled(res, "Step 5: Horizontal reinforcement")
        assertTrue("bars and spacing: ${horizontal.result}",
            horizontal.result.contains("${res.horizontalReinforcement.bars} phi ${res.horizontalReinforcement.diameter} @ ${res.horizontalReinforcement.spacing} mm"))

        // The shear step repeats the row the shared SBC 304 function built; it does not compute a second capacity.
        val shearRow = res.safetyChecks.first { it.name.startsWith("Wall shear") }
        val shear = stepTitled(res, "Step 6: Wall shear")
        assertTrue("row value: ${shear.result}", shear.result.contains("%.3f".format(shearRow.value)))
        assertTrue("row limit: ${shear.result}", shear.result.contains("%.3f".format(shearRow.limit)))
        assertEquals(shearRow.isSafe, shear.isPass)

        // No step beyond the ones held above: a step cannot be added without a field assertion here.
        assertEquals(
            listOf(
                "Step 1: Section",
                "Step 2: Flexural capacity",
                "Step 3: Axial capacity",
                "Step 4: Vertical reinforcement",
                "Step 5: Horizontal reinforcement",
                "Step 6: Wall shear"
            ),
            res.calculationSteps.filter { it.status != StepStatus.NOT_RUN }.map { it.title }
        )
    }

    @Test
    fun everyDeclinedCheckIsANamedStepNotAGap() {
        val res = ACIShearWall().designWall(wall())
        val declined = res.calculationSteps.filter { it.status == StepStatus.NOT_RUN }
        assertTrue("the engine declined checks and the list does not show them: ${res.unassessed}",
            declined.isNotEmpty())
        // The same sentences the report prints, one step each, in the engine's order.
        assertEquals(res.unassessed, declined.map { it.result })
        declined.forEach { assertFalse("NOT_RUN must not read as a pass: ${it.title}", it.isPass) }
    }

    @Test
    fun aDeclinedFlexureIsANamedStepOnTheWallItDeclines() {
        // A special wall takes the other branch: the shared flexure declines it, so no flexure or axial step exists
        // and the reason is a NOT_RUN step rather than a gap where the row used to be.
        val res = ACIShearWall().designWall(wall().copy(wallType = WallType.SPECIAL))
        val titles = res.calculationSteps.map { it.title }
        assertFalse("no flexure step on a wall the flexure declined: $titles",
            titles.any { it.contains("Flexural capacity") })
        val declined = res.calculationSteps.filter { it.status == StepStatus.NOT_RUN }
        assertTrue("the decline is a named step: ${declined.map { it.result }}",
            declined.any { it.result.contains("placement of the concentrated end steel is not specified") })
        assertEquals(res.unassessed, declined.map { it.result })
    }
}
