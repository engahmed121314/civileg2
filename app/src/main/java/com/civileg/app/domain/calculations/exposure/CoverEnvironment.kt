package com.civileg.app.domain.calculations.exposure

/**
 * The environment a member stands in, as the eight conditions a user can look at a member and answer.
 *
 * The durability tables print twelve rows of code prose - relative-humidity bands, chloride concentrations, precast
 * against cast in place - and those rows were being offered as the choice itself. That asks an engineer to read the
 * code to enter a number. This is the short form: eight names, each resolved to the table row the app reads, with the
 * value, the table and the row printed on the result so a reviewer can trace it without the control ever showing a
 * table.
 *
 * Every name keeps its own row because its cover is its own, except one deliberate merge: the two 50 mm sea-water
 * rows differ only by precast against cast in place, and the cover does not change between them. Merging any other
 * pair would choose a cover the code distinguishes - the carbonation rows share 35 mm but their conditions differ,
 * and the chloride and sea-water rows run 45, 50 and 60 - so they stay apart.
 */
enum class CoverEnvironment(
    val labelEn: String,
    val labelAr: String,
    val row: EcpDurabilityRow
) {
    VERY_DRY(
        "very dry",
        "شديد الجفاف",
        EcpDurabilityRow.CARBONATION_VERY_DRY
    ),
    DRY_OR_PERMANENTLY_WET(
        "dry, or permanently wet without chlorides or sulphates",
        "جاف، أو بلل دائم بدون كلوريدات أو كبريتات",
        EcpDurabilityRow.CARBONATION_DRY
    ),
    MODERATE_HUMIDITY(
        "moderate humidity",
        "رطوبة معتدلة",
        EcpDurabilityRow.CARBONATION_MODERATE
    ),
    CONTINUOUSLY_HUMID(
        "continuously humid or in contact with water",
        "بلل شبه مستمر أو ملامسة للماء",
        EcpDurabilityRow.CARBONATION_HUMID
    ),
    WETTING_AND_DRYING(
        "wetting and drying cycles",
        "دورات بلل وجفاف",
        EcpDurabilityRow.CARBONATION_WET_DRY
    ),
    /** Airborne chlorides and airborne salts share 45 mm; the chloride row is the one named on the result. */
    AIRBORNE_CHLORIDES(
        "air carrying chlorides or salts",
        "هواء محمل بالكلوريدات أو الأملاح",
        EcpDurabilityRow.CHLORIDES_MODERATE
    ),
    /** Immersed sea water at 50 mm; the cast-in-place row is the one named, and precast shares its cover. */
    IMMERSED_CHLORIDES_OR_SEA_WATER(
        "immersed in chlorides or sea water",
        "غمر في كلوريدات أو ماء بحر",
        EcpDurabilityRow.SEA_WATER_IMMERSED_CAST_IN_PLACE
    ),
    TIDAL_OR_WAVE_ACTION(
        "tidal or wave action",
        "مد وجزر أو تلاطم أمواج",
        EcpDurabilityRow.SEA_WATER_TIDAL
    );

    companion object {
        fun of(name: String?): CoverEnvironment? = entries.firstOrNull { it.name == name }
    }
}
