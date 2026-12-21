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
 *  - The structural factor's own inputs are asked for only when C_s is not 1.00 by one of Annex 7-1's A-2 cases.
 *    A page that asks a 40 m building for its damping ratio and natural frequency is asking for numbers that
 *    cannot change the result.
 *  - n1 may be the print's estimate, 30/h (item A-2b), but only when the engineer says so: the result then carries
 *    that it was estimated rather than taken from a dynamic analysis.
 */
object EcpWindPage {

    /** Every field the page holds, as text, so the screen can bind a text field to each one without parsing. */
    data class Inputs(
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
        val naturalFrequencyWasEstimated: Boolean
    ) {
        val ready: Boolean get() = result != null && missingEn.isEmpty()
    }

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

        val v = parse(inputs.basicWindSpeedText)
        if (v == null) {
            missingEn += "the basic wind speed V (m/s), from ECP 201 Table 1-7"
            missingAr += "سرعة الرياح الأساسية V (م/ث) من جدول 1-7"
        }
        if (inputs.topography == null) {
            missingEn += "the site case of Table 2-7, which gives the topographic factor C_t"
            missingAr += "حالة سطح الأرض من جدول 2-7 التي تحدد معامل طبوغرافية الأرض C_t"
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
            missingEn += "where the openings are, the case of Table 4-7 that gives C_i"
            missingAr += "مواضع الفتحات، وهي حالة جدول 4-7 التي تحدد C_i"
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
                missingEn += "the damping ratio beta (steel 0.01, composite 0.015, concrete 0.02 per Annex 7-1)"
                missingAr += "نسبة التخميد β (الصلب 0.01، المركب 0.015، الخرسانة 0.02 حسب الملحق 7-1)"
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
                naturalFrequencyWasEstimated = estimated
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
            // A printed input exists but the code cannot carry it - a height above Table 3-7's last band, or a
            // frequency whose ln(T nu) is not positive. Say which rather than showing nothing.
            val outOfTable = listOfNotNull(zExt, zInt).any { z -> inputs.exposure?.kAt(z) == null }
            val en = if (outOfTable) {
                listOf("Table 3-7 stops at 240 m and starts at 0 m: one of the two heights is outside it")
            } else {
                listOf("The calculation could not be formed from these inputs; check the heights and the structural factor's terms")
            }
            val ar = if (outOfTable) {
                listOf("جدول 3-7 ينتهي عند 240 م ويبدأ من 0 م: أحد الارتفاعين خارج حدوده")
            } else {
                listOf("لم تتكون الحسابات من هذه المدخلات؛ راجع الارتفاعين وحدود معامل المنشأ")
            }
            return State(
                result = null, basisEn = emptyList(), basisAr = emptyList(),
                missingEn = en, missingAr = ar,
                needsStructuralInputs = structuralNeeded,
                naturalFrequencyWasEstimated = estimated
            )
        }

        val basisEn = EcpWindPressure.sheetBasis(result).toMutableList()
        val basisAr = EcpWindPressure.sheetBasisAr(result).toMutableList()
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
            naturalFrequencyWasEstimated = estimated
        )
    }
}
