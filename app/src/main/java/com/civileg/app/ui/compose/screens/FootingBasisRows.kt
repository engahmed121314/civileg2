package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.viewmodel.FootingViewModel
import java.util.Locale

/**
 * One row of the footing's calculation basis: a label, the value the record holds, and the clause that value was checked against.
 * [isInput] separates what the reader typed from what the engine derived, so the section can order and style them differently.
 */
data class FootingBasisRow(
    val labelEn: String,
    val labelAr: String,
    val value: String,
    val clause: String? = null,
    val isInput: Boolean = false
)

/** The code the basis belongs to, stated once at the head of the section. No edition year: nothing this app prints carries one. */
fun footingBasisHead(code: DesignCode): String = when (code) {
    DesignCode.ECP -> "ECP 203"
    DesignCode.SBC -> "SBC 304"
    DesignCode.ACI -> "ACI 318"
    else -> ""
}

/**
 * The calculation basis as rows, built from the record and the inputs the page ran - never from the engine's note strings, so the
 * section cannot say anything the result does not hold. The rows run in the order the calculation ran: the inputs it consumed, the
 * plan it produced, then the engine's own steps, then the verdict. Every value is wrapped in LRM marks so it renders left to right
 * inside an Arabic label and identically in English.
 *
 * A refused result has no basis: the page shows the refusal reason where this section would be.
 */
fun footingBasisRows(
    r: CalculatorEngine.FootingResult,
    inputs: FootingViewModel.FootingSolvedInputs?
): List<FootingBasisRow> {
    if (r.refusalReason != null) return emptyList()
    val rows = mutableListOf<FootingBasisRow>()

    fun ltr(text: String) = "\u200E$text\u200E"
    fun num(x: Double, digits: Int = 1) = ltr(String.format(Locale.US, "%.${digits}f", x))

    if (inputs != null) {
        rows += FootingBasisRow("Concrete fcu", "الخرسانة fcu", ltr("${num(inputs.fcu)} MPa"), isInput = true)
        rows += FootingBasisRow("Steel fy", "الحديد fy", ltr("${num(inputs.fy, 0)} MPa"), isInput = true)
        rows += FootingBasisRow("Column", "العمود", ltr("${num(inputs.colB, 0)} x ${num(inputs.colT, 0)} mm"), isInput = true)
        rows += FootingBasisRow("Factored load Pu", "الحمل المصمم Pu", ltr("${num(inputs.pu)} kN"), isInput = true)
        inputs.ps?.let { rows += FootingBasisRow("Service load Ps", "حمل الخدمة Ps", ltr("${num(it)} kN"), isInput = true) }
        rows += FootingBasisRow("Allowable bearing", "قدرة تحمل التربة", ltr("${num(inputs.soil)} kPa"), isInput = true)
    }

    rows += FootingBasisRow("Footing plan", "أبعاد القاعدة", ltr("${num(r.width, 0)} x ${num(r.length, 0)} mm"))
    rows += FootingBasisRow("Thickness", "السماكة", ltr("${num(r.thickness, 0)} mm"), "ECP 203 6-7-1 item 5")
    rows += FootingBasisRow("Cover", "الغطاء", ltr("${num(r.coverMm, 0)} mm"))
    rows += FootingBasisRow(
        "Reinforcement, first direction", "التسليح، الاتجاه الأول",
        ltr("phi${r.barDiameter} @ ${num(r.reinforcementBottom.spacing, 0)} mm, ${r.barsX} bars")
    )
    if (r.barDiameterY > 0) {
        rows += FootingBasisRow(
            "Reinforcement, second direction", "التسليح، الاتجاه الثاني",
            ltr("phi${r.barDiameterY} @ ${num(r.barSpacingY, 0)} mm, ${r.barsY} bars")
        )
    }

    // The engine's own steps, in the order it numbered them. Their titles and substitutions are the engine's numbers, not a
    // re-derivation here.
    r.calculationSteps.sortedBy { it.stepNumber }.forEach { step ->
        rows += FootingBasisRow(
            labelEn = step.title,
            labelAr = step.title,
            value = ltr(if (step.formulaWithValues.isNotBlank()) step.formulaWithValues else step.result),
            clause = step.codeReference.takeIf { it.isNotBlank() }
        )
    }

    rows += FootingBasisRow(
        "Verdict", "النتيجة",
        ltr(if (r.isSafe) "safe" else "not safe"),
        clause = null
    )
    return rows
}
