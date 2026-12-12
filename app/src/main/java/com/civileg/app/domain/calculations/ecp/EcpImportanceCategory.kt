package com.civileg.app.domain.calculations.ecp

/**
 * The four importance categories of ECP 201 Table 8-9 (clause 8-7-6), with the importance factor each one gives.
 *
 * The table has four rows and nothing between them, so the page offers the four categories rather than a factor
 * field: a field that takes any number from 0.5 to 2.0 lets an engineer compute a base shear at an importance
 * factor the code does not tabulate, and nothing on the page or the sheet can say so. What the code asks the
 * engineer to decide is which category the structure is in - what it has to do during and after the earthquake -
 * and the factor follows from that decision.
 *
 * No category is preselected: the choice is the engineer's, and the page refuses the run until he makes it.
 */
enum class EcpImportanceCategory(
    val numeral: String,
    val nameEn: String,
    val nameAr: String,
    val factor: Double
) {
    I(
        "I",
        "must remain in service during and after the earthquake: hospitals, fire stations, power stations, " +
            "police and emergency centres, communications",
        "يجب أن يبقى في الخدمة أثناء الزلزال وبعده: المستشفيات ومحطات الإطفاء ومحطات القوى ومراكز الشرطة والطوارئ والاتصالات",
        1.40
    ),
    II(
        "II",
        "whose collapse would cause loss of life: schools, assembly halls, theatres, clinics, cultural centres, " +
            "reservoirs, minarets, silos",
        "الذي يؤدي انهياره إلى فقد الأرواح: المدارس وقاعات التجمع والمسارح والعيادات والمراكز الثقافية والخزانات والمآذن والصوامع",
        1.20
    ),
    III(
        "III",
        "ordinary structures",
        "المنشآت العادية",
        1.00
    ),
    IV(
        "IV",
        "of low importance: agricultural and temporary structures",
        "منشآت ذات أهمية منخفضة: المنشآت الزراعية والمؤقتة",
        0.80
    );

    /** The row as the dropdown shows it: the factor first so it can be checked, then the category it belongs to. */
    fun label(arabic: Boolean): String =
        if (arabic) "I = ${format(factor)} — فئة $numeral: $nameAr"
        else "I = ${format(factor)} — category $numeral: $nameEn"

    private fun format(value: Double): String =
        "%.2f".format(java.util.Locale.US, value)
}
