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
        DesignCode.ACI -> "AISC 360-16"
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
}
