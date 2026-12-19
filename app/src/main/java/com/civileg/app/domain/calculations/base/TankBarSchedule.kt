package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * The tank page's one bar schedule: the list the screen's card and the PDF's schedule section both read.
 *
 * [BbsGenerator.generateTankBbs] was written, tested and never called by the app: TankScreen and TankViewModel each
 * passed an empty list, so a designed tank printed no bar schedule anywhere and its only steel figure was the
 * [TankSteelBasis] ratio. Reading this object in both places is what keeps the card and the report on one schedule,
 * the way the strap footing and retaining wall pages already do it.
 */
object TankBarSchedule {

    /** The member mark the tank's bars carry on the page, on the sheet and in the schedule. */
    const val MEMBER_MARK: String = "T1"

    /**
     * The designed schedule for [result].
     *
     * Empty when the generator refuses the case, which today is the circular tank (hoop and radial layouts are not
     * modelled and the generator throws rather than issuing a schedule it cannot back). The caller then draws no card
     * and prints no schedule section, so nothing is claimed for that tank.
     */
    fun entries(result: CalculatorEngine.TankResult): List<BbsEntry> {
        // No recorded cover, no schedule: the generator cuts every bar at its own 50 mm fallback, which is the same cover
        // the sheet refuses to print for this design. The page then shows no schedule rather than one built on a cover
        // nobody computed.
        if (result.coverMm <= 0.0) return emptyList()
        return runCatching { BbsGenerator.generateTankBbs(MEMBER_MARK, result) }.getOrDefault(emptyList())
    }

    /**
     * The one line the schedule area carries when the table cannot say it by itself.
     *
     * Two cases, and both were silent before: a design with no schedule at all (the circular tank, which the generator
     * refuses) and a schedule whose total leaves designed bars out (the rectangular tank's wall horizontal bars). An
     * absent table with no line under it reads as a tank with no steel.
     */
    fun statement(result: CalculatorEngine.TankResult, arabic: Boolean): String? {
        if (entries(result).isEmpty()) {
            return if (arabic)
                "لا يصدر جدول تسليح لهذا الخزان: الحلقات والأسياخ الرأسية مصممة ومرسومة على اللوحة، لكن تخطيط الحلقات والشبكة القطرية غير مُنمذج في التطبيق، فلا يُدّعى إجمالي حديد لهذا الشكل."
            else
                "No bar schedule is issued for this tank: the hoops and vertical bars are designed and drawn on the sheet, but the hoop and radial layout is not modelled in the app, so no steel total is claimed for this shape."
        }
        val partial = if (withheld(result).isEmpty()) null else if (arabic)
            "الإجمالي أعلاه جزئي: يشمل أسياخ الحائط الرأسية وشبكة القاعدة السفلية فقط. غير مشمول: أسياخ الحائط الأفقية في كل وجه، وهي مصممة ومرسومة على اللوحة."
        else
            "The total above is partial: it covers the wall vertical bars and the base bottom mat only. Not included: the wall horizontal bars, each face, which are designed and drawn on the sheet."
        // The wall bar's cut carries the lap the engine recorded at the wall-base joint, the same lap the sheet draws and
        // labels. A length that quietly contains a lap is a length a reader will cut short, so the schedule says it.
        val lapMm = result.bondLengths.wallVerticalLapMm.takeIf { result.bondLengths.isRecorded && it > 0.0 }
        val lap = if (lapMm == null) null else if (arabic)
            "طول قص أسياخ الحائط يشمل وصلة واحدة عند وصلة الحائط بالقاعدة: ${Math.round(lapMm)} مم (1.3 Ld، بند 4-2-5-4-1)."
        else
            "The wall bar cut includes one lap at the wall-base joint: ${Math.round(lapMm)} mm (1.3 Ld, ECP 203 clause 4-2-5-4-1)."
        return listOfNotNull(partial, lap).joinToString(" ").ifEmpty { null }
    }

    /**
     * Bar groups the design holds but the schedule does not issue, so the total it prints reads as partial.
     *
     * Printed under the schedule in the report, in the shape [BbsGenerator.combinedFootingBbsWithheld] established.
     * A group the design does not hold is not reported: there is no bar to schedule.
     */
    fun withheld(result: CalculatorEngine.TankResult): List<String> = buildList {
        if (entries(result).isEmpty()) return@buildList  // no schedule at all: there is no total to qualify
        val horizontal = result.wallHorizontalBar
        if (horizontal.diameter > 0 && horizontal.spacing > 0.0) {
            add(
                "Wall horizontal bars, each face " +
                    "(\u00d8${horizontal.diameter} @ ${String.format(java.util.Locale.US, "%.0f", horizontal.spacing)} mm): " +
                    "designed by the engine and drawn on the sheet, not in this schedule, so the total above is the " +
                    "wall vertical bars and the base bottom mat only."
            )
        }
    }
}
