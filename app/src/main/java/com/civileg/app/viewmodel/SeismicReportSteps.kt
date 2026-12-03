package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.sbc.SbcElfResult
import com.civileg.app.domain.entities.CalculationStep

/**
 * Calculation steps printed in the seismic PDF: the equations the seismic page actually used, with the
 * numbers of the run. The shared report template falls back to a generic list that matches neither code,
 * so the page passes these steps instead. Every number comes from the result on screen.
 */
internal object SeismicReportSteps {

    private fun f(v: Double, d: Int) = "%.${d}f".format(java.util.Locale.US, v)

    /** ECP 201: T1 = Ct H^0.75, Sd(T1) from the Type 1 spectrum, Fb = Sd(T1) x lambda x W, Fi by height. */
    fun ecp(
        ct: Double, heightM: Double, periodS: Double, ag: Double, soilS: Double, importance: Double, r: Double,
        sdG: Double, weightKn: Double, baseShearKn: Double, baseShearFormula: String, reference: String,
        floorForces: List<Double>
    ): List<CalculationStep> = listOf(
        CalculationStep(
            stepNumber = 1, title = "Fundamental period",
            formula = "T1 = Ct x H^0.75",
            formulaWithValues = "T1 = ${f(ct, 3)} x ${f(heightM, 1)}^0.75 = ${f(periodS, 3)} s",
            result = "T1 = ${f(periodS, 3)}", unit = "s", codeReference = "ECP 201-2012"
        ),
        CalculationStep(
            stepNumber = 2, title = "Design spectrum at T1",
            formula = "Sd(T1) from the Type 1 design spectrum: ag (Table 8-1), S, TB, TC, TD (Table 8-3), I, R",
            formulaWithValues = "ag = ${f(ag, 3)} g, S = ${f(soilS, 2)}, I = ${f(importance, 2)}, R = ${f(r, 1)}",
            result = "Sd(T1) = ${f(sdG, 4)}", unit = "g", codeReference = "ECP 201-2012"
        ),
        CalculationStep(
            stepNumber = 3, title = "Base shear",
            formula = "Fb = Sd(T1) x lambda x W",
            // The PDF font drops the Greek letter, so the report spells it out.
            formulaWithValues = "${baseShearFormula.replace("\u03bb", "lambda")}, W = ${f(weightKn, 0)} kN",
            result = "Fb = ${f(baseShearKn, 2)}", unit = "kN", codeReference = reference
        ),
        CalculationStep(
            stepNumber = 4, title = "Vertical distribution (equal floor weights)",
            formula = "Fi = Fb x (Wi x hi) / sum(Wj x hj)",
            formulaWithValues = if (floorForces.isEmpty()) "" else
                "F1 = ${f(floorForces.first(), 2)} kN, F${floorForces.size} = ${f(floorForces.last(), 2)} kN",
            result = "sum Fi = ${f(floorForces.sum(), 2)}", unit = "kN", codeReference = "ECP 201-2012"
        ),
        CalculationStep(
            stepNumber = 5, title = "Storey drift: not checked",
            formula = "Interstorey drift needs the elastic analysis deflections",
            formulaWithValues = "The displacement on the page is an indicative SDOF estimate, not a drift check",
            result = "Not assessed"
        )
    )

    /** SBC 301-CR-2018 equivalent lateral force steps, from the engine result. */
    fun sbc(elf: SbcElfResult, ss: String, s1: String, weightKn: Double): List<CalculationStep> = listOf(
        CalculationStep(
            stepNumber = 1, title = "Design spectral accelerations",
            formula = "SDS = 2/3 Fa Ss, SD1 = 2/3 Fv S1",
            formulaWithValues = "Fa = ${f(elf.fa, 2)}, Fv = ${f(elf.fv, 2)}, Ss = $ss g, S1 = $s1 g",
            result = "SDS = ${f(elf.sds, 3)}, SD1 = ${f(elf.sd1, 3)}", unit = "g",
            codeReference = "SBC 301-CR-2018 Tables 11-1, 11-2"
        ),
        CalculationStep(
            stepNumber = 2, title = "Seismic design category",
            formula = "More severe of Table 11-3 (SDS) and Table 11-4 (SD1)",
            formulaWithValues = elf.sdcNote, result = "SDC ${elf.sdc}",
            codeReference = "SBC 301-CR-2018 11.6.2"
        ),
        CalculationStep(
            stepNumber = 3, title = "Period",
            formula = "T <= Cu Ta, Ta = Ct hn^x",
            formulaWithValues = elf.periodNote + ", Cu = ${f(elf.cu, 2)}",
            result = "T = ${f(elf.t, 3)}", unit = "s", codeReference = "SBC 301-CR-2018 12.8.2"
        ),
        CalculationStep(
            stepNumber = 4, title = "Seismic response coefficient",
            formula = "Cs = SDS/(R/Ie), limited by Eq 12-14 to 12-17",
            formulaWithValues = "R = ${f(elf.r, 1)}, Ie = ${f(elf.ie, 2)}, governing: ${elf.csGoverning}",
            result = "Cs = ${f(elf.cs, 4)}", codeReference = "SBC 301-CR-2018 Eq 12-13 to 12-17"
        ),
        CalculationStep(
            stepNumber = 5, title = "Base shear",
            formula = "V = Cs W",
            formulaWithValues = "V = ${f(elf.cs, 4)} x ${f(weightKn, 1)} kN",
            result = "V = ${f(elf.v, 2)}", unit = "kN", codeReference = "SBC 301-CR-2018 Eq 12-12"
        ),
        CalculationStep(
            stepNumber = 6, title = "Vertical distribution",
            formula = "Fx = Cvx V, Cvx = wx hx^k / sum(wi hi^k)",
            formulaWithValues = "k = ${f(elf.k, 3)}",
            result = if (elf.levelForces.isEmpty()) "" else "Ftop = ${f(elf.levelForces.last(), 2)}", unit = "kN",
            codeReference = "SBC 301-CR-2018 Eq 12-21 to 12-23"
        ),
        CalculationStep(
            stepNumber = 7, title = "Height limit of the system",
            formula = "hn <= limit in Table 12-1 for the SDC",
            formulaWithValues = elf.systemNote,
            result = when (elf.heightLimitOk) { true -> "Within limit"; false -> "FAIL"; null -> "Not assessed" },
            codeReference = "SBC 301-CR-2018 Table 12-1"
        )
    )
}
