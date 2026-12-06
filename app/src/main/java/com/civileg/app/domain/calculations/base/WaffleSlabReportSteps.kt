package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.RibDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import java.util.Locale

/**
 * The calculation steps the waffle page prints, built from what its engine actually ran.
 *
 * The reporter falls back to one generic slab list when a page passes no steps, and that list states a load
 * combination, moment coefficients and an effective depth. The ECP path computes a factored load and designs both
 * rib directions, so it lists those. The SBC and ACI paths compute no factored load at all: their reviews run
 * geometry limits and topping temperature steel, so their steps are the comparisons they ran, and no load
 * combination is printed for them.
 *
 * Every number here is read from the result or from the engine's own constants. Nothing is a copy of a literal, so
 * the printed text cannot drift from the number printed beside it.
 */
object WaffleSlabReportSteps {

    fun of(input: WaffleSlabInput, r: WaffleSlabResult): List<CalculationStep> {
        val raw = mutableListOf<CalculationStep>()

        r.refusalReason?.let { raw.add(step("Design not issued", "no number is computed", "", it)) }

        if (input.designCode == DesignCode.ECP && r.wu > 0.0) {
            // The same constants WaffleBeamDesign.run multiplies by.
            val gd = WaffleBeamDesign.GAMMA_D
            val gl = WaffleBeamDesign.GAMMA_L
            raw.add(
                step(
                    title = "Ultimate load",
                    formula = "wu = %.1f (DL + self weight) + %.1f LL".format(Locale.US, gd, gl),
                    values = "wu = %.1f x (%.2f + %.2f) + %.1f x %.2f = %.2f kN/m2".format(
                        Locale.US, gd, input.deadLoad, r.selfWeight, gl, input.liveLoad, r.wu
                    ),
                    result = "wu = %.2f kN/m2".format(Locale.US, r.wu),
                    unit = "kN/m2",
                    reference = "ECP 203-2025"
                )
            )
        }

        raw.addAll(ribSteps("X", r.ribDesign))
        raw.addAll(ribSteps("Y", r.ribDesignY))

        if (r.concreteVolume > 0.0) {
            raw.add(
                step(
                    title = "Concrete volume, actual geometry (not a complete BOQ)",
                    formula = "V = solid volume - voids",
                    values = "V = %.3f m3".format(Locale.US, r.concreteVolume),
                    result = "V = %.3f m3".format(Locale.US, r.concreteVolume),
                    unit = "m3"
                )
            )
        }

        if (input.designCode != DesignCode.ECP) {
            // The SBC and ACI reviews compute no load and no rib: the geometry limits are the calculation they run.
            for (c in r.safetyChecks) {
                if (c.informational) continue
                raw.add(
                    step(
                        title = c.name,
                        formula = if (c.unit.isBlank()) "actual % / limit %" else "actual / limit, ${c.unit}",
                        values = WaffleSlabDesign.checkRowText(c.calculated, c.limit, c.unit),
                        result = if (c.passed) "SAFE" else "NOT SAFE",
                        pass = c.passed,
                        check = true
                    )
                )
            }
        }

        if (raw.isEmpty()) {
            raw.add(
                step(
                    title = "No calculation step on this path",
                    formula = "not a calculation",
                    values = "",
                    result = "This page prints the checks listed in this report and computes no load combination, " +
                        "moment coefficient, effective depth or reinforcement."
                )
            )
        }

        return raw.mapIndexed { i, s -> s.copy(stepNumber = i + 1) }
    }

    private fun ribSteps(label: String, rib: RibDesignResult?): List<CalculationStep> {
        if (rib == null) return emptyList()
        val out = mutableListOf<CalculationStep>()
        val mu = if (rib.momentKnM.isFinite()) "%.2f".format(Locale.US, rib.momentKnM) else "not computed"
        val lim = if (rib.momentLimitKnM.isFinite()) "%.2f".format(Locale.US, rib.momentLimitKnM) else "not computed"
        out.add(
            step(
                title = "Rib design moment, ribs along $label",
                formula = "Mu = share x wu x S x L^2 / 8, simply supported",
                values = "Mu = $mu kN.m, single-reinforcement limit $lim kN.m, d = %.1f mm".format(Locale.US, rib.ribEffectiveDepthMm),
                result = WaffleSlabDesign.ribBarText(rib),
                pass = rib.flexureIsSafe
            )
        )
        if (rib.shearDemandKn.isFinite()) {
            val vc = rib.shearReinforcement.concreteShearCapacity
            out.add(
                step(
                    title = "Rib shear demand, ribs along $label",
                    formula = "Vu = share x wu x S x L / 2, concrete-only shear",
                    values = "Vu = %.2f kN".format(Locale.US, rib.shearDemandKn) +
                        (if (vc.isFinite()) ", concrete capacity %.2f kN".format(Locale.US, vc) else ""),
                    result = if (rib.shearReinforcement.isSafe) "SAFE" else "NOT SAFE",
                    pass = rib.shearReinforcement.isSafe,
                    check = true
                )
            )
        }
        return out
    }

    private fun step(
        title: String,
        formula: String,
        values: String,
        result: String,
        unit: String = "",
        reference: String = "",
        pass: Boolean = true,
        check: Boolean = false
    ): CalculationStep = CalculationStep(
        stepNumber = 0,
        title = title,
        formula = formula,
        formulaWithValues = values,
        result = result,
        unit = unit,
        codeReference = reference,
        isPass = pass,
        status = when {
            !pass -> StepStatus.CHECK_FAIL
            check -> StepStatus.CHECK_PASS
            else -> StepStatus.CALCULATION
        }
    )
}
