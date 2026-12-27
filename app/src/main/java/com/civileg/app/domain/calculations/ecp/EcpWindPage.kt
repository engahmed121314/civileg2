// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

/**
 * What the ECP wind page holds and what it does with it, kept out of the screen so the rules can be tested.
 *
 * The rules this file enforces, and why each one is here rather than in the composable:
 *  - Nothing is defaulted. Every field starts empty and every printed case starts unselected, because the least
 *    severe value on each printed page (C_t = 1.00, the open exposure, the windward-openings row) is also the one
 *    that would go unnoticed on a page that prefilled it.
 *  - The two heights are two fields. 7-5-4 reads k at the point's height for the external pressure and 7-5-5 reads
 *    it at a different height for the internal one, so a page that reuses one height is wrong in a way nobody sees.
 *  - The structural factor's own inputs are asked for only when C_s is not 1.00 by one of Annex 7-A's A-2 cases.
 *    A page that asks a 40 m building for its damping ratio and natural frequency is asking for numbers that
 *    cannot change the result.
 *  - n1 may be the print's estimate, 30/h (item A-2b), but only when the engineer says so: the result then carries
 *    that it was estimated rather than taken from a dynamic analysis.
 */
object EcpWindPage {

    /** Every field the page holds, as text, so the screen can bind a text field to each one without parsing. */
    data class Inputs(
        /**
         * The location the site is, taken from ECP 201 Table 7-1. Null until the engineer picks one: the table names
         * twenty-one places and the page cannot know which of them the site is.
         */
        val location: EcpWindTable71.Location? = null,
        /**
         * The engineer states the site is not a location Table 7-1 names, which is the only case in which the page
         * takes a typed speed. It is a statement about the site, not a convenience switch, because the result has to
         * say which of the two routes produced the number.
         */
        val locationNotInTable: Boolean = false,
        /** The typed speed, used only when [locationNotInTable] is set. */
        val basicWindSpeedText: String = "",
        val topography: EcpWindPressure.Topography? = null,
        val exposure: EcpWindPressure.Exposure? = null,
        val externalHeightText: String = "",
        val internalHeightText: String = "",
        val openings: EcpWindPressure.Openings? = null,
        val buildingHeightText: String = "",
        val leastPlanDimensionText: String = "",
        val dampingText: String = "",
        val naturalFrequencyText: String = "",
        val naturalFrequencyEstimated: Boolean = false,
        val zrText: String = ""
    )

    /**
     * What the page shows. [missingEn] and [missingAr] name every input that is still needed, in one message, so
     * pressing the button tells the engineer everything at once instead of one field per press.
     */
    data class State(
        val result: EcpWindPressure.Result?,
        val basisEn: List<String>,
        val basisAr: List<String>,
        val missingEn: List<String>,
        val missingAr: List<String>,
        val needsStructuralInputs: Boolean,
        val naturalFrequencyWasEstimated: Boolean,
        /** Which route produced V: a Table 7-1 row, or the engineer's typed number. Null while neither is stated. */
        val speedRoute: SpeedRoute? = null,
        /**
         * The route sentence on its own, English and Arabic, kept apart from [basisEn]/[basisAr] so the sheet can
         * carry exactly this line without re-wording it: the exported sheet is the thing that leaves the app, and a
         * sheet that prints V with no provenance says less than the page does.
         */
        val speedBasisEn: List<String> = emptyList(),
        val speedBasisAr: List<String> = emptyList()
    ) {
        val ready: Boolean get() = result != null && missingEn.isEmpty()
    }

    /** Where V came from, printed on the page and on the sheet so the number always has a route back to its source. */
    enum class SpeedRoute { TABLE_7_1, TYPED_NOT_IN_TABLE }

    private fun Double?.positive(): Double? = if (this != null && isFinite() && this > 0.0) this else null

    private fun parse(text: String): Double? = text.trim().toDoubleOrNull().positive()

    /**
     * Whether the structural factor needs its own inputs. True when the building is outside every A-2 case, which
     * needs the height and the least plan dimension; while either is unknown the answer is "not yet known", which
     * this reports as false so the page does not demand damping from a building whose height is still blank.
     */
    fun needsStructuralInputs(inputs: Inputs): Boolean {
        val h = parse(inputs.buildingHeightText) ?: return false
        val b = parse(inputs.leastPlanDimensionText) ?: return false
        return h >= 60.0 && h >= 4.0 * b
    }

    fun evaluate(inputs: Inputs): State {
        val missingEn = mutableListOf<String>()
        val missingAr = mutableListOf<String>()

        // V has two routes and the result says which one produced it. The table is the primary route: its rows are the
        // printed values, and the page does not average between them. The typed field is only for a site Table 7-1 does
        // not name, and 7-4-2's nearest-location rule is not applied here - "nearest" needs a distance rule the app has
        // not adopted, so the typed number is stated as the engineer's rather than dressed as the table's.
        val speedBasisEn = mutableListOf<String>()
        val speedBasisAr = mutableListOf<String>()
        val typed = parse(inputs.basicWindSpeedText)
        val route: SpeedRoute?
        val v: Double?
        // A local val, so the row is smart-cast once rather than three times through a nullable property.
        val chosen = inputs.location
        when {
            chosen != null -> {
                v = chosen.speedMs
                route = SpeedRoute.TABLE_7_1
                speedBasisEn += "V = ${"%.0f".format(java.util.Locale.US, chosen.speedMs)} m/s from ECP 201 Table 7-1, " +
                    "the ${chosen.nameEn} row, which is the value the table prints for it (no interpolation between rows)"
                speedBasisAr += "V = ${"%.0f".format(java.util.Locale.US, chosen.speedMs)} م/ث من جدول 7-1 من الكود المصري 201، " +
                    "سطر ${chosen.nameAr}، وهي القيمة المطبوعة له في الجدول (دون استقراء بين السطور)"
                if (typed != null) {
                    speedBasisEn += "A speed of ${"%.0f".format(java.util.Locale.US, typed)} m/s was also typed and is not " +
                        "used: the selected Table 7-1 row decides V"
                    speedBasisAr += "أُدخلت سرعة ${"%.0f".format(java.util.Locale.US, typed)} م/ث أيضاً ولم تُستخدم: " +
                        "سطر جدول 7-1 المختار هو الذي يحدد V"
                }
            }
            inputs.locationNotInTable -> {
                v = typed
                route = SpeedRoute.TYPED_NOT_IN_TABLE
                if (typed == null) {
                    missingEn += "the basic wind speed V (m/s) for the site that ECP 201 Table 7-1 does not name"
                    missingAr += "سرعة الرياح الأساسية V (م/ث) للموقع غير المذكور في جدول 7-1"
                } else {
                    speedBasisEn += "V = ${"%.0f".format(java.util.Locale.US, typed)} m/s entered for a site ECP 201 Table 7-1 " +
                        "does not name. This page does not apply 7-4-2's nearest-listed-location rule, so the number is the " +
                        "engineer's, not the table's"
                    speedBasisAr += "V = ${"%.0f".format(java.util.Locale.US, typed)} م/ث أُدخلت لموقع غير مذكور في جدول 7-1. " +
                        "ولا تُطبَّق هنا قاعدة البند 7-4-2 (أقرب موقع مذكور)، فالرقم من المهندس وليس من الجدول"
                }
            }
            else -> {
                v = null
                route = null
                missingEn += "the basic wind speed V (m/s): choose the location from ECP 201 Table 7-1, or state that the " +
                    "site is not in the table and enter V"
                missingAr += "سرعة الرياح الأساسية V (م/ث): اختر الموقع من جدول 7-1، أو بيّن أن الموقع غير مذكور في الجدول وأدخل V"
            }
        }
        if (inputs.topography == null) {
            missingEn += "the site case of Table 7-2, which gives the topographic factor C_t"
            missingAr += "حالة سطح الأرض من جدول 7-2 التي تحدد معامل طبوغرافية الأرض C_t"
        }
        if (inputs.exposure == null) {
            missingEn += "the exposure area of 7-5-2"
            missingAr += "منطقة التعرض من البند 7-5-2"
        }
        val zExt = parse(inputs.externalHeightText)
        if (zExt == null) {
            missingEn += "the height the external pressure is read at (7-5-4)"
            missingAr += "الارتفاع الذي يُحسب عنده الضغط الخارجي (بند 7-5-4)"
        }
        val zInt = parse(inputs.internalHeightText)
        if (zInt == null) {
            missingEn += "the height the internal pressure is read at (7-5-5) - a different height from the external one"
            missingAr += "الارتفاع الذي يُحسب عنده الضغط الداخلي (بند 7-5-5) - وهو ارتفاع مختلف عن ارتفاع الضغط الخارجي"
        }
        if (inputs.openings == null) {
            missingEn += "where the openings are, the case of Table 7-4 that gives C_i"
            missingAr += "مواضع الفتحات، وهي حالة جدول 7-4 التي تحدد C_i"
        }
        val h = parse(inputs.buildingHeightText)
        if (h == null) {
            missingEn += "the building height H (m)"
            missingAr += "ارتفاع المبنى H (م)"
        }
        val b = parse(inputs.leastPlanDimensionText)
        if (b == null) {
            missingEn += "the least plan dimension b (m)"
            missingAr += "أقل بعد أفقي في المسقط b (م)"
        }

        val structuralNeeded = needsStructuralInputs(inputs)
        var estimated = false
        var structural: EcpWindPressure.StructuralInput? = null
        if (structuralNeeded && h != null && b != null) {
            val damping = parse(inputs.dampingText)
            if (damping == null) {
                missingEn += "the damping ratio beta (steel 0.01, composite 0.015, concrete 0.02 per Annex 7-A)"
                missingAr += "نسبة التخميد β (الصلب 0.01، المركب 0.015، الخرسانة 0.02 حسب الملحق 7-أ)"
            }
            estimated = inputs.naturalFrequencyEstimated
            val n1 = if (estimated) parse(inputs.buildingHeightText)?.let { 30.0 / it } else parse(inputs.naturalFrequencyText)
            if (n1 == null) {
                missingEn += "the natural frequency n1 (Hz), or the print's estimate 30/H stated as an estimate"
                missingAr += "التردد الطبيعي n1 (هرتز)، أو تقدير الكود 30/H مع النص على أنه تقدير"
            }
            val zr = parse(inputs.zrText)
            if (zr == null) {
                missingEn += "the reference height zr of Figure A-7 (Annex 7-A)"
                missingAr += "الارتفاع المرجعي zr من شكل أ-7 (الملحق 7-أ)"
            }
            if (damping != null && n1 != null && zr != null) {
                structural = EcpWindPressure.StructuralInput(
                    buildingHeightM = h,
                    leastPlanDimensionM = b,
                    dampingRatio = damping,
                    naturalFrequencyHz = n1,
                    naturalFrequencyIsEstimated = estimated,
                    zrM = zr
                )
            }
        }

        if (missingEn.isNotEmpty()) {
            return State(
                result = null, basisEn = emptyList(), basisAr = emptyList(),
                missingEn = missingEn, missingAr = missingAr,
                needsStructuralInputs = structuralNeeded,
                naturalFrequencyWasEstimated = estimated,
                speedRoute = route,
                speedBasisEn = speedBasisEn,
                speedBasisAr = speedBasisAr
            )
        }

        val result = EcpWindPressure.calculate(
            EcpWindPressure.Input(
                basicWindSpeedMs = v!!,
                topography = inputs.topography,
                exposure = inputs.exposure,
                externalHeightM = zExt,
                internalHeightM = zInt,
                openings = inputs.openings,
                structural = structural
            )
        )

        if (result == null) {
            // A printed input exists but the code cannot carry it - a height above Table 7-3's last band, or a
            // frequency whose ln(T nu) is not positive. Say which rather than showing nothing.
            val outOfTable = listOfNotNull(zExt, zInt).any { z -> inputs.exposure?.kAt(z) == null }
            val en = if (outOfTable) {
                listOf("Table 7-3 stops at 240 m and starts at 0 m: one of the two heights is outside it")
            } else {
                listOf("The calculation could not be formed from these inputs; check the heights and the structural factor's terms")
            }
            val ar = if (outOfTable) {
                listOf("جدول 7-3 ينتهي عند 240 م ويبدأ من 0 م: أحد الارتفاعين خارج حدوده")
            } else {
                listOf("لم تتكون الحسابات من هذه المدخلات؛ راجع الارتفاعين وحدود معامل المنشأ")
            }
            return State(
                result = null, basisEn = emptyList(), basisAr = emptyList(),
                missingEn = en, missingAr = ar,
                needsStructuralInputs = structuralNeeded,
                naturalFrequencyWasEstimated = estimated,
                speedRoute = route,
                speedBasisEn = speedBasisEn,
                speedBasisAr = speedBasisAr
            )
        }

        val basisEn = EcpWindPressure.sheetBasis(result).toMutableList()
        val basisAr = EcpWindPressure.sheetBasisAr(result).toMutableList()
        // Appended, not prepended: the block's first line stays the sheet's own header, which the page test reads.
        basisEn += speedBasisEn
        basisAr += speedBasisAr
        if (result.structuralFactor.basis == EcpWindPressure.CsBasis.EQUATION_A_1 && estimated) {
            basisEn += "n1 = 30/H = ${"%.4f".format(java.util.Locale.US, result.structuralFactor.let { 30.0 / (h ?: 1.0) })} Hz, estimated as the print permits in item A-2b and not taken from a dynamic analysis"
            basisAr += "n1 = 30/H = ${"%.4f".format(java.util.Locale.US, 30.0 / (h ?: 1.0))} هرتز، تقديراً كما يجيز البند أ-2ب وليس من تحليل ديناميكي"
        }

        return State(
            result = result,
            basisEn = basisEn,
            basisAr = basisAr,
            missingEn = emptyList(),
            missingAr = emptyList(),
            needsStructuralInputs = structuralNeeded,
            naturalFrequencyWasEstimated = estimated,
            speedRoute = route,
            speedBasisEn = speedBasisEn,
            speedBasisAr = speedBasisAr
        )
    }
}
