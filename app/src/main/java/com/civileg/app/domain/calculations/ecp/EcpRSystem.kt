package com.civileg.app.domain.calculations.ecp

/**
 * The twelve rows of ECP 201 Table 8-A (Annex 8-A), the response modification factor R by structural system.
 *
 * The order is the table's own, top to bottom: bearing walls, then simple frames whose lateral resistance comes
 * from walls or bracing, then moment-resisting frames, then the dual system, then the other structures. The
 * first row is therefore the bearing-wall system with reinforced concrete shear walls at R = 4.5, because that
 * is the row the print opens with - not because it is the commonest building.
 *
 * The page shows this list instead of a typed number: R is a value the code tabulates, and a field that takes
 * any number above 1.0 lets an engineer compute a base shear at an R no code value stands for. The value is
 * printed beside the name so it can be checked against the table, but it is not what the engineer types.
 *
 * A value that is not in this table is not offered here. The page carries one extra row, outside this enum,
 * for a factor taken from a special study, and when that row is chosen the result and the sheet say the factor
 * is not from Table 8-A and name the basis the engineer gave.
 */
enum class EcpRSystem(
    val groupEn: String,
    val groupAr: String,
    val nameEn: String,
    val nameAr: String,
    val r: Double
) {
    BEARING_RC_SHEAR_WALLS(
        "Bearing walls", "حوائط حاملة",
        "reinforced concrete shear walls", "حوائط قص من الخرسانة المسلحة", 4.5
    ),
    BEARING_REINFORCED_MASONRY(
        "Bearing walls", "حوائط حاملة",
        "reinforced masonry shear walls", "حوائط قص من المبانى المسلحة", 3.5
    ),
    BEARING_UNREINFORCED_MASONRY(
        "Bearing walls", "حوائط حاملة",
        "unreinforced masonry shear walls", "حوائط قص من المبانى غير المسلحة", 2.0
    ),
    SIMPLE_FRAME_RC_SHEAR_WALLS(
        "Simple frames, lateral resistance from walls or bracing", "إطارات فراغية بسيطة",
        "reinforced concrete shear walls", "حوائط قص من الخرسانة المسلحة", 5.0
    ),
    SIMPLE_FRAME_REINFORCED_MASONRY(
        "Simple frames, lateral resistance from walls or bracing", "إطارات فراغية بسيطة",
        "reinforced masonry shear walls", "حوائط قص من المبانى المسلحة", 4.5
    ),
    SIMPLE_FRAME_BRACED(
        "Simple frames, lateral resistance from walls or bracing", "إطارات فراغية بسيطة",
        "braced frames", "إطارات مزودة بشكالات", 4.5
    ),
    MOMENT_FRAME_ADEQUATE(
        "Moment-resisting frames", "إطارات فراغية مقاومة للعزوم",
        "adequate ductility", "ذات مطاولية كافية", 7.0
    ),
    MOMENT_FRAME_LIMITED(
        "Moment-resisting frames", "إطارات فراغية مقاومة للعزوم",
        "limited ductility", "ذات مطاولية محدودة", 5.0
    ),
    DUAL_ADEQUATE(
        "Dual system of moment frames and shear walls", "نظام مركب من إطارات مقاومة للعزوم وحوائط القص",
        "adequate ductility", "ذات مطاولية كافية", 6.0
    ),
    DUAL_LIMITED(
        "Dual system of moment frames and shear walls", "نظام مركب من إطارات مقاومة للعزوم وحوائط القص",
        "limited ductility", "ذات مطاولية محدودة", 5.0
    ),
    OTHER_LATTICE_TOWERS(
        "Other structures", "المنشآت الأخرى",
        "lattice towers", "الأبراج الشبكية", 3.0
    ),
    OTHER_MINARETS_CHIMNEYS_SILOS(
        "Other structures", "المنشآت الأخرى",
        "minarets, chimneys and silos", "المآذن والمداخن والصوامع", 3.5
    );

    /** The row as the dropdown shows it: the factor first so it can be checked, then the system it belongs to. */
    fun label(arabic: Boolean): String =
        if (arabic) "R = ${format(r)} — $groupAr: $nameAr"
        else "R = ${format(r)} — $groupEn: $nameEn"

    private fun format(value: Double): String =
        if (value == value.toInt().toDouble()) "%.1f".format(java.util.Locale.US, value)
        else "%.2f".format(java.util.Locale.US, value)
}
