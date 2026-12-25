package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode

/**
 * The exposure question, in the words of what the person is building.
 *
 * The pages used to ask for a code table's key: an ECP exposure class 1 to 4, and a row of Tables 2-21 to 2-23 out of
 * eleven printed rows. A number nobody can answer without the print is not an input an engineer can give, and a chip row
 * that starts unselected makes every design that needs it unestablished. These answers are the conditions the tables
 * actually key on, phrased so a person answers with their structure rather than with a table number; the app reads the
 * class and the row each code needs from the answer.
 *
 * The list is per code, because the codes do not ask the same questions - see [choicesFor]. A chip that a code does not
 * distinguish is not offered for that code, and a code that does not ask a question is not made undesignable by it.
 */
enum class ExposureChoice(val labelEn: String, val labelAr: String) {

    /** Indoors, heated, no water: the dry side of Table 2-21. */
    INTERIOR_DRY("inside a building, dry", "داخل مبنى، جاف"),

    /** Indoors but wet or humid: kitchens, laundries, pools, tanks. */
    INTERIOR_HUMID("inside a building, humid or wet", "داخل مبنى، رطب أو مبلل"),

    /** Outdoors in the weather, where rain wets and dries it. */
    EXTERIOR_WEATHER("outside, exposed to weather and rain", "خارج المبنى، معرض للجو والمطر"),

    /** Buried or against the soil, with no free water. */
    BURIED_DRY("buried or against soil, dry", "مدفون أو ملامس للتربة، جاف"),

    /** Buried or against the soil with water present, but no free chlorides. */
    BURIED_WET("buried or against soil, wet (water present)", "مدفون أو ملامس للتربة، مبلل (يوجد ماء)"),

    /**
     * Concrete cast straight against the soil, no blinding.
     *
     * SBC 304-CR-18 and ACI 318 Table 20.6.1.3.1 key a cover row on this. ECP does not: Tables 4-11 and 4-13 and clause
     * 2-4-3-2-7 key on humidity and on the exposure of the surface, never on how the concrete was cast, so ECP is not
     * asked this question and the chip is not offered there.
     */
    CAST_AGAINST_SOIL("cast directly against the soil, no blinding", "مصبوب مباشرة على التربة بدون خرسانة نظافة"),

    /**
     * Near the sea, in salt-laden air but not in the water: Table 2-23's "air carrying salts" row.
     *
     * Sea water and chlorides are four answers rather than two because their tables print three rows each and the rows
     * differ by up to 15 mm. One chip cannot select one row honestly: it would either print a row the structure is not
     * in, or take the mildest row and under-cover a jetty by 15 mm.
     */
    SEA_WATER_AIR("near the sea, in salt air (not in the water)", "قرب البحر، هواء محمل بالأملاح (خارج الماء)"),

    /**
     * In the sea water itself, immersed or in the tidal and wave zone: Table 2-23's harshest row, which covers both.
     *
     * This over-covers an immersed element: the print's immersed row is 50 mm and its tidal row 60 mm, and the answer
     * takes the 60. That is deliberate and it is the only direction this list rounds in - over-covering by 10 mm is
     * conservative and the sheet prints the row it read, while taking the immersed row would under-cover a tidal element
     * by 10 mm.
     */
    SEA_WATER_IMMERSED("in sea water, immersed or in the tidal and wave zone", "في ماء البحر، مغمور أو في منطقة المد والجزر والأمواج"),

    /** In chloride-bearing air but not wet with chlorides: Table 2-22's "moderate humidity air carrying chlorides". */
    CHLORIDES_AIR("in air carrying chlorides, but not wet with them", "في هواء محمل بالكلوريدات، غير مبلل بها"),

    /** Wet with chloride salts: pools, industrial waste, de-icing salts. Table 2-22's harshest row, which covers both wet rows. */
    CHLORIDES_WET("wet with chloride salts: pools, industrial waste, de-icing salts", "مبلل بأملاح الكلوريدات: أحواض سباحة، مخلفات صناعية، أملاح إذابة الجليد");

    companion object {

        /**
         * The answers this code asks for.
         *
         * ECP is asked the seven that its own tables key on - humidity on the two ECP axes, and the chloride and sea
         * water rows of Tables 2-22 and 2-23, which exist for exactly those structures. It is not asked the
         * cast-against question, because its code does not distinguish it.
         *
         * SBC and ACI are asked the six their one table keys on, including cast against ground, and not the chloride or
         * sea water answers: Table 20.6.1.3.1 has no row for them, so offering the chip would promise a distinction the
         * code does not make. The chip list is this filter, so a seventh answer cannot reach a footing or a column.
         */
        fun choicesFor(code: DesignCode): List<ExposureChoice> = when (code) {
            DesignCode.ECP -> entries.filter { it != CAST_AGAINST_SOIL }
            DesignCode.ACI, DesignCode.SBC -> entries.filter {
                it != SEA_WATER_AIR && it != SEA_WATER_IMMERSED && it != CHLORIDES_AIR && it != CHLORIDES_WET
            }
        }

        /**
         * The list a page offers: this code's own answers, in the order above.
         *
         * One function for every page, so a page cannot offer a chip another page does not.
         */
        fun offeredOnPages(code: DesignCode): List<ExposureChoice> = choicesFor(code)
    }
}

/**
 * The member a cover is being read for.
 *
 * Table 20.6.1.3.1 prints its cover by member, and most of its rows say "All members": cast against ground and the
 * exposed block apply to a footing exactly as they do to a column, so those answers need no member at all. The one block
 * that does not is the not-exposed block, which names slabs, joists, walls, beams, columns, pedestals and tension ties and
 * names no footing - so a footing read off that block has to say which line it was read on. That is the whole of what the
 * member decides, and it is why the parameter is here rather than a second reader of the same table.
 *
 * ECP does not split by member: Table 4-13's general group is "all elements except walls and solid slabs", which is both
 * a column and a footing.
 */
enum class CoverMember(val labelEn: String, val labelAr: String) {
    COLUMN("column", "عمود"),
    FOOTING("footing", "قاعدة")
}

/**
 * The cover each code reads from an [ExposureChoice], for a named member.
 *
 * One place: the answer is turned into the inputs that code's own table needs - an exposure class and a durability row
 * for ECP, a block of Table 20.6.1.3.1 for SBC and ACI - and the reading itself stays in the rules that already own it,
 * [EcpColumnCover] and [ColumnCoverRule]. The result is the existing [CoverOutcome], so the number, the table and the row
 * sentence travel together and a sheet prints them verbatim.
 */
object ExposureChoiceCover {

    private const val TABLE_SBC_ACI = "Table 20.6.1.3.1"

    /**
     * The third block of Table 20.6.1.3.1 names no footing. A footing under it is read on the beam, column, pedestal and
     * tension tie line, and the sentence says that it is a reading rather than a footing row.
     */
    private const val ROW_FOOTING_NOT_EXPOSED_READING =
        "not exposed to weather or in contact with ground: the block names no footing, so this reads the beam, column, " +
            "pedestal and tension tie line, primary reinforcement"

    /**
     * The ECP inputs an answer selects: the class of the tension surface in Table 4-11 and the durability row in
     * Tables 2-21 to 2-23, both named here so the sheet can print which row gave the cover.
     */
    fun ecpInputs(choice: ExposureChoice, fcuNmm2: Double): EcpColumnInputs? = when (choice) {
        // Class 1 is Table 4-11's "surfaces protected: interior elements, elements permanently buried or permanently
        // dry". A dry interior and a dry buried element are both named there, and Table 2-21's dry row (RH 30-50%)
        // is the carbonation condition both sit in.
        ExposureChoice.INTERIOR_DRY ->
            EcpColumnInputs(EcpExposureClass.FIRST, fcuNmm2, EcpDurabilityRow.CARBONATION_DRY)
        ExposureChoice.BURIED_DRY ->
            EcpColumnInputs(EcpExposureClass.FIRST, fcuNmm2, EcpDurabilityRow.CARBONATION_DRY)

        // Class 3 is "harmful factors: high relative humidity, repeated condensation, water tanks", and Table 2-21's
        // continuously humid row is the condition it describes.
        ExposureChoice.INTERIOR_HUMID ->
            EcpColumnInputs(EcpExposureClass.THIRD, fcuNmm2, EcpDurabilityRow.CARBONATION_HUMID)

        // Class 2 is "unprotected surfaces: open air, damp that cannot be isolated". Weather wets and dries the
        // surface, which is Table 2-21's wetting-and-drying row; soil water that cannot be isolated is its
        // continuously humid row.
        ExposureChoice.EXTERIOR_WEATHER ->
            EcpColumnInputs(EcpExposureClass.SECOND, fcuNmm2, EcpDurabilityRow.CARBONATION_WET_DRY)
        ExposureChoice.BURIED_WET ->
            EcpColumnInputs(EcpExposureClass.SECOND, fcuNmm2, EcpDurabilityRow.CARBONATION_HUMID)

        // Table 2-23 prints one row per condition, and the answer states the condition: salt air is its airborne
        // row, and water immersion takes its harshest row (tidal and wave action, 60 mm), which covers both the
        // immersed and the tidal rows rather than picking one and under-covering the other.
        ExposureChoice.SEA_WATER_AIR ->
            EcpColumnInputs(EcpExposureClass.FOURTH, fcuNmm2, EcpDurabilityRow.SEA_WATER_AIRBORNE)
        // The tidal row (60) is taken for both immersed and tidal water, so an immersed element is over-covered by
        // 10 mm on purpose - see SEA_WATER_IMMERSED. The sheet prints the row, so a reader sees which one was read.
        ExposureChoice.SEA_WATER_IMMERSED ->
            EcpColumnInputs(EcpExposureClass.FOURTH, fcuNmm2, EcpDurabilityRow.SEA_WATER_TIDAL)
        ExposureChoice.CHLORIDES_AIR ->
            EcpColumnInputs(EcpExposureClass.FOURTH, fcuNmm2, EcpDurabilityRow.CHLORIDES_MODERATE)
        ExposureChoice.CHLORIDES_WET ->
            EcpColumnInputs(EcpExposureClass.FOURTH, fcuNmm2, EcpDurabilityRow.CHLORIDES_WET_DRY)

        // Not a question ECP asks: no class, no row, and nothing invented in their place.
        ExposureChoice.CAST_AGAINST_SOIL -> null
    }

    /** The ECP class of the tension surface an answer selects, or null when ECP does not ask the question. */
    fun ecpClass(choice: ExposureChoice): EcpExposureClass? = when (choice) {
        ExposureChoice.INTERIOR_DRY, ExposureChoice.BURIED_DRY -> EcpExposureClass.FIRST
        ExposureChoice.EXTERIOR_WEATHER, ExposureChoice.BURIED_WET -> EcpExposureClass.SECOND
        ExposureChoice.INTERIOR_HUMID -> EcpExposureClass.THIRD
        // Class 4's own row names sea water ("tanks, sewers and structures exposed to sea water"), and it is the clause
        // about factors with a certain harmful effect from corrosion of the steel. Chlorides are that effect at its most
        // certain and the table does not name them: the app reads them under that same clause, because class 3's chemical
        // clause is the one qualified "of non-severe effect" and reading chlorides there would set the crack limit for
        // exactly the mechanism they cause. A reading, stated as one.
        ExposureChoice.SEA_WATER_AIR, ExposureChoice.SEA_WATER_IMMERSED,
        ExposureChoice.CHLORIDES_AIR, ExposureChoice.CHLORIDES_WET -> EcpExposureClass.FOURTH
        ExposureChoice.CAST_AGAINST_SOIL -> null
    }

    /** The surface an answer selects for SBC 304-CR-18 and ACI 318 Table 20.6.1.3.1. */
    fun surface(choice: ExposureChoice): SurfaceExposure? = when (choice) {
        ExposureChoice.INTERIOR_DRY, ExposureChoice.INTERIOR_HUMID -> SurfaceExposure.INTERIOR
        ExposureChoice.EXTERIOR_WEATHER -> SurfaceExposure.EXPOSED_TO_WEATHER
        ExposureChoice.BURIED_DRY, ExposureChoice.BURIED_WET -> SurfaceExposure.IN_CONTACT_WITH_GROUND
        ExposureChoice.CAST_AGAINST_SOIL -> SurfaceExposure.CAST_AGAINST_GROUND
        // Table 20.6.1.3.1 has no chloride or sea water row, and those chips are not offered for these codes.
        ExposureChoice.SEA_WATER_AIR, ExposureChoice.SEA_WATER_IMMERSED,
        ExposureChoice.CHLORIDES_AIR, ExposureChoice.CHLORIDES_WET -> null
    }

    /**
     * The cover this answer gives under [code] for [member], with the table and the row that gave it.
     *
     * The member decides one thing only: a footing read off the not-exposed block gets that block's sentence said as the
     * reading it is. Every other row the table prints for these answers says "All members" and applies to both members
     * unchanged, which is why there is no second table reader here.
     */
    fun cover(
        code: DesignCode,
        member: CoverMember,
        choice: ExposureChoice,
        barDiameterMm: Double,
        fcuNmm2: Double
    ): CoverOutcome = when (code) {
        DesignCode.ECP -> {
            val inputs = ecpInputs(choice, fcuNmm2)
                ?: return CoverOutcome.Refused(
                    reasonEn = "ECP 203 does not key cover on this condition, and this design states none.",
                    reasonAr = "الكود المصري 203 لا يعتمد الغطاء على هذا الشرط، ولا يُذكر غطاء لهذا التصميم."
                )
            // Table 4-13's general group is both a column and a footing: the table splits by walls and solid slabs, not by
            // the member this function is asked about.
            EcpColumnCover.cover(
                inputs.exposureClass, inputs.fcuNmm2, barDiameterMm, inputs.durability, EcpCoverGroup.GENERAL
            )
        }
        DesignCode.ACI, DesignCode.SBC -> {
            val surface = surface(choice)
                ?: return CoverOutcome.Refused(
                    reasonEn = "Table $TABLE_SBC_ACI keys cover on where the surface is, and this answer has no row in it.",
                    reasonAr = "جدول $TABLE_SBC_ACI يعتمد الغطاء على موضع السطح، وهذا الجواب ليس له صف فيه."
                )
            val read = ColumnCoverRule.cover(code, Exposure(surface), barDiameterMm)
            if (member == CoverMember.FOOTING && surface == SurfaceExposure.INTERIOR && read is CoverOutcome.Cover) {
                // The not-exposed block names no footing: keep its 40 mm, but say which line it was read on.
                CoverOutcome.Cover(read.mm, read.governingTable, ROW_FOOTING_NOT_EXPOSED_READING)
            } else read
        }
    }
}
