package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.domain.entities.StepStatus
import java.util.Locale

/**
 * The calculation steps the Hordi review page prints.
 *
 * The page takes its design moment and design shear as entered actions, and no engine on this path builds a load
 * combination, a span ratio and direction, a moment coefficient or an effective depth, so none of those is printed:
 * the report used to state all four from its generic slab list. What the review does run is the flexural section at
 * the entered moment, the concrete-only shear at the entered shear and the minimum thickness limit, and those are
 * the steps below. Each equation is the comparison the engine made, not a formula borrowed from another code.
 *
 * The first line is not a calculation. It says where the actions come from, because the Inputs section prints an
 * entered moment, an entered shear and the user's own load-combination label next to each other, and a reader takes
 * the moment for something derived from that label. It carries no formula and no code reference.
 */
object HordiSlabReportSteps {

    fun of(designMomentKnM: Double, designShearKn: Double, totalThicknessMm: Double, r: SlabDesignResult): List<CalculationStep> =
        listOf(
            CalculationStep(
                stepNumber = 1,
                title = "Design moment and design shear are entered actions; no load combination is applied on this page.",
                formula = "",
                formulaWithValues = "",
                result = "",
                status = StepStatus.INFO
            ),
            step(
                2,
                "Flexural steel for the entered design moment",
                "As,provided >= As,required, minimum included",
                "Mu = %.2f kN.m/rib, As,required = %.0f mm2, As,provided = %.0f mm2, bar diameter %.0f mm".format(
                    Locale.US, designMomentKnM, r.requiredReinforcement, r.providedReinforcement, r.barDiameter
                ),
                "As,required = %.0f mm2/rib".format(Locale.US, r.requiredReinforcement),
                "mm2"
            ),
            step(
                3,
                "Concrete-only shear at the entered design shear",
                "Vc >= Vu, concrete only",
                "Vu = %.2f kN/rib, Vc = %.1f kN".format(Locale.US, designShearKn, r.shearCapacity),
                "Vc = %.1f kN".format(Locale.US, r.shearCapacity),
                "kN"
            ),
            step(
                4,
                "Minimum thickness",
                "t >= t,minimum",
                "t = %.0f mm, t,minimum = %.0f mm".format(Locale.US, totalThicknessMm, r.minThickness),
                "t,minimum = %.0f mm".format(Locale.US, r.minThickness),
                "mm"
            )
        )

    private fun step(
        number: Int,
        title: String,
        formula: String,
        values: String,
        result: String,
        unit: String
    ): CalculationStep = CalculationStep(
        stepNumber = number,
        title = title,
        formula = formula,
        formulaWithValues = values,
        result = result,
        unit = unit,
        status = StepStatus.CALCULATION
    )
}
