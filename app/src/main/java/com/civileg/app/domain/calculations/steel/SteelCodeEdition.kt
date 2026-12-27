// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.entities.DesignCode

/**
 * The steel reference each selection actually runs on, as one string for the whole app: the member report, the weld
 * and bolt reports and the warehouse bracing sheet all read it from here, so no two screens can name two editions.
 *
 * No edition year is printed. The year is printed only where a code copy in hand settles it, and none does for the
 * steel engines today; a year that cannot be grounded is the same defect as a value that cannot be grounded.
 */
object SteelCodeEdition {
    fun of(code: DesignCode): String = when (code) {
        DesignCode.ACI -> "AISC 360"
        DesignCode.SBC -> "SBC 306"
        DesignCode.ECP -> "ECP 205"
    }

    /**
     * The reference the bolted card and its report actually compute with. It is the AISC J3 form whichever code is
     * selected: `SteelConnectionDesign.designBoltedConnection` is called for every selection and holds no ECP and no
     * SBC bolted rules, so a card that printed the selected code over those numbers named a reference the numbers do
     * not follow. The basis is stated instead, with the code that is missing from it named in the same sentence.
     *
     * English, for the PDF report, which prints one language.
     */
    fun boltedBasisOf(code: DesignCode): String = when (code) {
        DesignCode.ACI -> "${of(DesignCode.ACI)} J3"
        DesignCode.ECP -> "${of(DesignCode.ACI)} J3 (adopted basis; ECP 205 chapter 8 is not implemented)"
        DesignCode.SBC -> "${of(DesignCode.ACI)} J3 (adopted basis; SBC 306 J3 is not wired to this card)"
    }

    /** The same basis on the page, in the app language. */
    fun boltedBasisArOf(code: DesignCode): String = when (code) {
        DesignCode.ACI -> "${of(DesignCode.ACI)} J3"
        DesignCode.ECP -> "${of(DesignCode.ACI)} J3 (الأساس المعتمد؛ الفصل الثامن من الكود المصري 205 غير مُنفَّذ)"
        DesignCode.SBC -> "${of(DesignCode.ACI)} J3 (الأساس المعتمد؛ الفصل J3 من الكود السعودي 306 غير موصول بهذه البطاقة)"
    }

    /**
     * The reference the welded card actually computes with, which is not the same for every selection: the card runs
     * `SteelConnectionDesign.designEcpWeldedConnection` when ECP is selected and `designWeldedConnection` (the AISC J2
     * form) otherwise. SBC is the case that needed saying: the card printed SBC numbers under an SBC selection while
     * every number on it was the AISC form.
     */
    fun weldedBasisOf(code: DesignCode): String = when (code) {
        DesignCode.ACI -> "${of(DesignCode.ACI)} J2"
        DesignCode.ECP -> "ECP 205 weld chapter (LRFD basis)"
        DesignCode.SBC -> "${of(DesignCode.ACI)} J2 (adopted basis; SBC 306 weld rules are not wired to this card)"
    }

    /** The same welded basis on the page, in the app language. */
    fun weldedBasisArOf(code: DesignCode): String = when (code) {
        DesignCode.ACI -> "${of(DesignCode.ACI)} J2"
        DesignCode.ECP -> "الفصل الخاص باللحام من الكود المصري 205 (أساس LRFD)"
        DesignCode.SBC -> "${of(DesignCode.ACI)} J2 (الأساس المعتمد؛ قواعد اللحام في الكود السعودي 306 غير موصولة بهذه البطاقة)"
    }

    /**
     * What the bolted card's numbers would read on the selected code's own basis, stated beside the basis line.
     *
     * These are the differences a reader of the card has to know before comparing this card with an ECP sheet: the
     * ECP block shear clause selects one of two expressions at 0.70 where this card takes the smaller of two at 0.75,
     * and it is the one check that can come out higher here or lower here depending on the tension area against the
     * shear area; and the ECP rupture factors for the connected element are 0.70 where this card applies 0.75 to the
     * same terms. Both come from the ECP 205 LRFD copy held in the reference folder, not from memory.
     *
     * Empty for ACI, whose basis these numbers already are, and for SBC, whose sentence is in the basis line itself.
     */
    fun boltedBasisNotesOf(code: DesignCode): List<String> = when (code) {
        DesignCode.ECP -> listOf(
            "ECP 205: block shear takes one of two expressions at 0.70; this card takes the smaller of two at 0.75, so block shear can read higher or lower here than on the ECP basis for the same geometry.",
            "ECP 205: shear and tension rupture of the connected element are taken at 0.70; this card applies 0.75 to the same terms."
        )
        DesignCode.ACI, DesignCode.SBC -> emptyList()
    }

    /** The same notes on the page, index-parallel with [boltedBasisNotesOf]. */
    fun boltedBasisNotesArOf(code: DesignCode): List<String> = when (code) {
        DesignCode.ECP -> listOf(
            "الكود المصري 205: مقاومة القص الكتلي تُؤخذ من تعبير واحد عند 0.70، وهذه البطاقة تأخذ أصغر تعبيرين عند 0.75، فقد تُقرأ هنا أعلى أو أقل من الأساس المصري لنفس الأبعاد.",
            "الكود المصري 205: مقاومة التمزق في القص والشد للعنصر الموصول عند 0.70، وهذه البطاقة تطبق 0.75 على نفس الحدود."
        )
        DesignCode.ACI, DesignCode.SBC -> emptyList()
    }

    /**
     * What the welded card's numbers would read on the selected code's own basis.
     *
     * On the ECP basis the electrode is not a strength input: the weld strength comes from 0.4 of the base metal
     * strength and the electrode strength does not appear in it, so the electrode selected above is checked against
     * the matching requirement only. On the AISC form it is the strength input. Same dropdown, opposite role, and the
     * card says which one it is.
     */
    fun weldedBasisNotesOf(code: DesignCode): List<String> = when (code) {
        DesignCode.ECP -> listOf(
            "ECP 205: the weld strength is taken from 0.4 of the base metal strength, and the electrode strength does not enter it; the electrode selected here is checked for matching and is not a strength input."
        )
        DesignCode.ACI, DesignCode.SBC -> emptyList()
    }

    /** The same notes on the page, index-parallel with [weldedBasisNotesOf]. */
    fun weldedBasisNotesArOf(code: DesignCode): List<String> = when (code) {
        DesignCode.ECP -> listOf(
            "الكود المصري 205: مقاومة اللحام تُؤخذ من 0.4 من مقاومة المعدن الأساس، ولا تدخل مقاومة القطب في الحساب؛ فالقطب المختار هنا يُفحص للمطابقة فقط وليس إدخال مقاومة."
        )
        DesignCode.ACI, DesignCode.SBC -> emptyList()
    }
}
