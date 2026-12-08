package com.civileg.app.domain.calculations.exposure

/**
 * ECP 203-2025 Table 2-21, «متطلبات الخرسانة المسلحة والخرسانة سابقة الإجهاد التي تتعرض للصدأ الناتج من الكربنة»:
 * the minimum cover against carbonation-induced corrosion, keyed on the environmental condition of the element.
 *
 * This is not the axis Table 4-11 uses. Table 4-11 classes an element by what protects its tension surface and gives
 * the cover in Table 4-13; Table 2-21 keys the durability floor on the humidity and the wetting the element sees, and
 * clause 2-4-3-2-7 makes the larger of the two govern. No exposure class can produce a row here, which is why the page
 * asks both questions.
 *
 * Read from the print, PDF 60, printed page 32-2. The cover column prints a plain value and a bracketed one, and the
 * table's footnote ** says the bracketed value is for prestressed concrete, so a reinforced column takes the plain
 * one: 20, 25, 35, 35 and 40 mm.
 *
 * Not read here: Table 2-22, the chloride table, and Table 2-23, which clause 2-4-3-2-2 adds for combined attack. A
 * column exposed to chlorides needs one of those, and this page does not ask for it yet.
 */
enum class EcpCarbonationCondition(val labelEn: String, val labelAr: String, val coverMm: Double) {
    SEVERE_DRYNESS(
        "severe dryness, relative humidity below 30 percent",
        "بيئة شديدة الجفاف (رطوبة نسبية أقل من 30%)",
        20.0
    ),
    DRY_OR_PERMANENTLY_WET(
        "dryness, relative humidity 30 to 50 percent, or permanently under water",
        "جفاف (رطوبة نسبية من 30 إلى 50%) أو بابل دائم",
        25.0
    ),
    NEAR_CONTINUOUS_WET(
        "near-continuous wet, rarely dry",
        "بيل شبه مستمر ونادر الجفاف",
        35.0
    ),
    MODERATE_HUMIDITY(
        "moderate humidity, relative humidity 50 to 70 percent",
        "رطوبة معتدلة (رطوبة نسبية من 50 إلى 70%)",
        35.0
    ),
    WET_AND_DRY_CYCLES(
        "wet and dry cycles",
        "دورات من البلل والجفاف",
        40.0
    );

    /** The durability cover this row gives, with the table and the row it came from, for the cover rule's greater. */
    val durability: DurabilityCover
        get() = DurabilityCover(coverMm, TABLE, labelEn)

    companion object {
        const val TABLE = "Table 2-21"
    }
}
