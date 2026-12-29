package com.civileg.core.engineering

import kotlin.math.*

/**
 * محرك تصميم القواعد الشريطية (Strap / Cantilever Footing) — Unified Engine
 *
 * يُستخدم عندما تكون القاعدة الخارجية عند حد الجار (property line) وتنتقل محصّلتها
 * عبر الكاميرا الرابطة (Strap Beam) إلى القاعدة الداخلية.
 *
 * المنهجية المعتمدة (طريقة الضغط المنتظم / resultant alignment):
 *  1. تحديد موقع محصلة الأحمال، ثم تحقيق توازن العزوم حول العمود الداخلي لإنتاج
 *     ردَّي فعل منتظمَي التوزيع تحت كل قاعدة.
 *  2. تصميم أبعاد كل قاعدة على ضغط التربة المسموح (service loads).
 *  3. تحديد سماكة القواعد من قص الاختراق (punching shear) عند العمود.
 *  4. تصميم تسليح الانحناء للقواعد عند وجه العمود.
 *  5. تصميم الكاميرا الرابطة للحمل الحيوي (العزم الناتج من لا-مركزية رد الفعل + القص).
 *
 * الوحدات: mm للأبعاد، m للبحور، kN/kN.m، kPa (kN/m²)، MPa، mm².
 *
 * ملاحظة: الأحمال المُدخلة تُعتبر أحمال خدمة (service) لتقدير مساحات القواعد، ويُطبَّق
 * معامل تحميل واحد محافظ `γ = max(γD, γL)` لتصميم القطاعات الخرسانية.
 */
object StrapFootingDesignEngine {

    data class Inputs(
        val column1Load: Double,             // kN (External/Edge column)
        val column2Load: Double,             // kN (Internal column)
        val distanceBetweenColumns: Double,  // mm (Center to center)
        val column1Width: Double,            // mm
        val column1Depth: Double,            // mm
        val column2Width: Double,            // mm
        val column2Depth: Double,            // mm
        val soilBearingCapacity: Double,     // kPa (kN/m²)
        val fcu: Double,                     // MPa
        val fy: Double,                      // MPa
        val strapBeamWidth: Double = 400.0,  // mm
        val deadLoadFactor: Double = 1.4,
        val liveLoadFactor: Double = 1.6,
        /** Code hook: punching concrete stress capacity, MPa, from (fcu, d, b0, colB, colT, edgeColumn). When null the legacy ACI-style 0.33*sqrt(fcu) is used. */
        val punchingQcup: ((Double, Double, Double, Double, Double, Boolean) -> Double)? = null,
        /** Code hook: required tension steel mm2 for (Mu kN.m, b, d, fcu, fy); NaN when the section is over-reinforced. When null the legacy phi/Rn method is used. */
        val flexureAs: ((Double, Double, Double, Double, Double) -> Double)? = null,
        /** Code hook: concrete shear stress MPa used for the strap beam with stirrups. When null the legacy 0.17*sqrt(fcu) is used. */
        val beamQcu: Double? = null,
        /** Strap beam depth, mm. When null, derived from Ms and beamRnMax, min 600 mm. */
        val strapBeamDepth: Double? = null,
        /** Max usable section stress for sizing the strap beam depth, MPa (code-provided: ECP = kLimit(fy)*fcu of Table 4-1/Eq 4-4; SBC/ACI = phi*Mn/bd^2 of the balanced section). Default 4.0 MPa is an app value. */
        val beamRnMax: Double? = null,
        /* Clear cover to reinforcement for concrete cast against ground, mm. Design input: SBC 304-CR-18 Table 20.6.1.3.1 gives 75 mm for concrete cast against ground. ECP 203-2025 has one cover rule, Table 4-13 by exposure class floored at the largest bar diameter, and assigns no exposure class to a footing; the ECP value this app uses is an app rule for a member cast in ground (FootingCover), not a clause value. */
        val cover: Double = 75.0,
        /** Minimum flexural steel ratio on the gross area b*h for the two FOOTING slabs (code table value). When null the legacy 0.0015 is used. Not applied to the strap beam. */
        val footingMinSteelRatio: Double? = null,
        /** When true the footing thickness is also at least the smaller column dimension (ECP 203-2025 6-7-1 item 5, printed). Default false: no such rule is sourced for the other codes here. */
        val footingNotThinnerThanColumn: Boolean = false,
        /** Minimum steel area per metre width for the two FOOTING slabs, mm2/m, on top of the ratio (ECP 203-2025 6-7-1 item 2: 5 phi 12 per metre). Default 0. Not applied to the strap beam. */
        val footingMinSteelAreaPerM: Double = 0.0,
        /** Code hook: the cited minimum CLEAR distance between adjacent bars of one row, mm, for a given bar diameter.
         *  ECP: 25 mm (the design reference, the value BeamBarLayout.clearSpacing holds for ECP); SBC 304-CR 2018
         *  25.2.1 and ACI 318M-14 25.2.1: the greatest of 25 mm, the bar diameter and 4/3 of the maximum aggregate.
         *  When null no cited rule is available and only the physical fit is checked: the bars must not overlap. */
        val clearSpacingMm: ((Double) -> Double)? = null,
        /** What that rule rests on, in the words the refusal sentence prints - the clause, and the nominal maximum
         *  aggregate it assumed. The aggregate is not a design input, so a verdict that depends on it has to name it
         *  where the verdict prints, not only in a commit body. */
        val clearSpacingBasis: String? = null,
        /** Code hook: the factor on fy·Av·d/s in the strap beam's stirrup term, which is how each code reduces the
         *  stirrup steel. ECP 203-2025 divides it by gamma_s = 1.15, so the factor is 1/1.15; ACI 318M-14 11.4.7.2
         *  gives Vs = Av·fyt·d/s and 9.3.2.3 reduces it by phi = 0.75, and SBC 304-CR-18 takes the same phi. When null
         *  the line keeps the 1/1.15 it carried before the factor was a parameter: a caller that names no code gets
         *  ECP's number and no claim, which is why every code lane passes its own. */
        val stirrupSteelFactor: Double? = null
    )

    data class ReinforcementResult(
        val numberOfBars: Int,
        val barDiameter: Double,
        val isSafe: Boolean = true,
        val areaRequired: Double = 0.0,   // mm²
        val areaProvided: Double = 0.0,   // mm²
        val spacing: Double = 0.0,        // mm on centres over the GROSS width (the pitch a schedule prints)
        /** The clear distance the bars actually leave, mm, measured inside cover and stirrup. */
        val clearSpacingMm: Double = 0.0,
        /** The width left for the bars: the section width less cover and stirrup on both faces, mm. */
        val usableWidthMm: Double = 0.0,
        /** The cited minimum clear spacing this diameter was held to, mm. 0 when no rule was available. */
        val minClearSpacingMm: Double = 0.0,
        /** FALSE when this row cannot be placed in the section. No surface may print a bar schedule for it; the
         *  refusal text is [placementProblem] and the row is not a design. */
        val placeable: Boolean = true,
        /** Why the row cannot be placed, with the section width that would place it, or null when it fits. */
        val placementProblem: String? = null
    )

    data class FootingDimension(
        val width: Double,       // mm
        val length: Double,      // mm
        val thickness: Double,   // mm
        /** The row whose bars run along the length and are spaced across the width: [length] is its span. */
        val reinforcement: ReinforcementResult,
        /**
         * The row whose bars run across the width and are spaced along the length. A pad bends in both directions and
         * each has its own moment, its own rate and its own dimension; one row for both states one direction's steel
         * in the other direction's layout.
         *
         * On a strap pad this and `transverseBottom` state the same row twice: the sheet reads `transverseBottom`, and
         * this field is the witness the test holds equal to it, not a second source that could print something else.
         * Two statements of one row are one fact written down twice, and the test is what keeps them the same fact.
         */
        val reinforcementAcross: ReinforcementResult
    )

    data class StrapBeamResult(
        val width: Double,       // mm
        val depth: Double,       // mm
        val topReinforcement: ReinforcementResult,
        val bottomReinforcement: ReinforcementResult,
        val maxMoment: Double,   // kN.m
        val maxShear: Double,    // kN
        val stirrupSpacing: Double = 0.0,
        val stirrupDiameter: Double = 8.0
    )

    data class Result(
        val footing1: FootingDimension,
        val footing2: FootingDimension,
        val strapBeam: StrapBeamResult,
        val reactions: Pair<Double, Double>, // R1, R2 (kN)
        val isSafe: Boolean,
        val warnings: List<String> = emptyList(),
        /** English twin of [warnings], one string per warning at the same position. */
        val warningsEn: List<String> = emptyList(),
        /** False when a reaction was substituted for a geometry the equilibrium does not resolve: the bearing checks
         *  compare pressures nobody computed and are reported as not assessed. */
        val reactionsComputed: Boolean = true,
        /** False when no depth up to the 2000 mm search ceiling satisfied punching under that footing. */
        val footing1ThicknessSatisfied: Boolean = true,
        val footing2ThicknessSatisfied: Boolean = true,
        /** Labels of the flexure designs whose section depth is too small for the moment (K > K_bal). */
        val flexureDepthTooSmall: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        // ── تفاصيل الفحوصات (تُستخدم لبناء safetyChecks في الواجهة) ──
        val soilPressure1: Double = 0.0,        // kPa
        val soilPressure2: Double = 0.0,        // kPa
        val allowableSoilPressure: Double = 0.0, // kPa
        val punchingShear1: Double = 0.0,       // kN
        val punchingCapacity1: Double = 0.0,    // kN
        val punchingShear2: Double = 0.0,       // kN
        val punchingCapacity2: Double = 0.0,    // kN
        val strapMoment: Double = 0.0,          // kN.m
        val strapShear: Double = 0.0,           // kN
        val strapAsRequired: Double = 0.0,      // mm²
        val strapAsProvided: Double = 0.0,      // mm²
        val strapShearCapacity: Double = 0.0,   // kN
        val calculationSteps: List<String> = emptyList()
    )

    private const val PI = Math.PI
    private const val PHI_FLEXURE = 0.90

    private fun barArea(dia: Double): Double = PI / 4.0 * dia * dia
    private fun roundUp(value: Double, step: Double): Double = ceil(value / step) * step
    private fun roundDown(value: Double, step: Double): Double = floor(value / step) * step

    /**
     * Area of flexural steel for a strip of width b (mm) at effective depth d (mm), and whether the section is too
     * shallow for the moment.
     *
     * depthTooSmall is the K > K_bal case: the section cannot carry the moment at any steel area, so no steel area is
     * the answer - the depth is. This used to return 4 per cent of b x d, the most steel the section could physically
     * hold, which is a cap and not a design: on a 7350 mm pad at K 0.1407 against a 0.126 limit it sized 951 dia16 at
     * 7.7 mm centres and 17,323 kg of steel in one footing, and that quantity reached the page, the PDF, the BOQ row
     * and the saved record as if it were designed. The area returned here is the code minimum the section carries
     * anyway, and the caller reports the row as not assessed so no reader takes it for a designed quantity.
     */
    private data class FlexSteel(val area: Double, val depthTooSmall: Boolean)

    /** تصميم تسليح الانحناء لشريط عرضه b (mm) وعمقه الفعّال d (mm). */
    private fun flexureSteel(
        mu: Double, b: Double, d: Double, h: Double, fy: Double, fcu: Double,
        hook: ((Double, Double, Double, Double, Double) -> Double)? = null,
        fails: MutableList<String>? = null, label: String = "", minRatio: Double = 0.0015, minAreaPerM: Double = 0.0
    ): FlexSteel {
        val asMin = max(minRatio * b * h, minAreaPerM * b / 1000.0)
        if (mu <= 0.0) return FlexSteel(asMin, false)
        if (hook != null) {
            val req = hook(mu, b, d, fcu, fy)
            if (req.isNaN()) {
                // A non-number never reaches a bar count. The section's own minimum stands in its place, flagged.
                fails?.add("$label: K > K_bal, increase the depth")
                return FlexSteel(asMin, true)
            }
            return FlexSteel(max(req, asMin), false)
        }
        val rn = mu * 1e6 / (PHI_FLEXURE * b * d * d) // MPa
        val term = 2.0 * rn / (0.85 * fcu)
        if (term >= 1.0) {
            // Above balanced the closed form has no root: the depth, not the steel, is the answer. This branch used to
            // return the 4% ceiling with no reason at all, so the row read as a steel failure and nothing said why.
            fails?.add("$label: K > K_bal, increase the depth")
            return FlexSteel(asMin, true)
        }
        val rho = (0.85 * fcu / fy) * (1.0 - sqrt(1.0 - term))
        return FlexSteel(max(rho * b * d, asMin), false)
    }

    /**
     * يختار عدد وقطر الأسياخ لتغطية مساحة الحديد المطلوبة على عرض معيّن.
     *
     * The count that satisfies the area is a floor. It used to be overwritten by ceil(width / minSpacing) whenever the required
     * spacing came out below the minimum, which silently placed FEWER bars than the design needs: the combined report showed
     * "6508 mm²/m -> 59D16@100" for a footing 5.9 m wide that needs 191 bars (38397 mm²), a third of the steel, printed at a
     * spacing that looks compliant. The minimum spacing is its own check: it is reported here and the result is unsafe, but the
     * bars are never reduced to fit it. (ceil(width/minSpacing) also lands just UNDER the minimum by construction.)
     */
    private fun chooseBars(
        asRequiredMm2: Double, widthMm: Double, dia: Double,
        minSpacing: Double, maxSpacing: Double,
        sideMm: Double, minClear: (Double) -> Double, clearBasis: String?,
        fails: MutableList<String>? = null, label: String = ""
    ): ReinforcementResult {
        // As مطلوب على العرض الكامل: a TOTAL area for the whole width, never an area per metre. The two callers hold
        // their steel in different units - the footings compute an area per metre of a 1 m strip, the strap beam
        // computes the area for its whole width - and this function used to multiply by widthMm/1000.0 regardless,
        // so the strap beam was detailed at widthMm/1000 of the steel its moment needs: 40 per cent at 400 mm,
        // correct only at 1000 mm, and isSafe was then decided against that fraction. Callers convert to a total at
        // the call site, where the unit is visible, and this function never scales.
        val total = asRequiredMm2
        var n = ceil(total / barArea(dia)).toInt()
        n = max(n, ceil(widthMm / maxSpacing).toInt())
        n = max(n, 2)
        val spacing = widthMm / n
        val spacingTooSmall = minSpacing > 0.0 && spacing < minSpacing - 1e-9
        // The row is placed inside the USABLE width: the section width less cover and stirrup on both faces. The
        // spacing above is a pitch over the gross width, which is not a distance any bar sits at; this clear distance
        // is. On the medium strap case - 400 mm beam, 75 mm cover, Ø8 stirrup, usable 234 mm - 12Ø20 leave -0.5 mm,
        // the bars overlapping, while the gross pitch reads 33.3 mm and looked placeable.
        val usable = widthMm - 2.0 * sideMm
        val clear = if (n <= 1) usable else (usable - n * dia) / (n - 1)
        val minClearMm = minClear(dia)
        val notPlaceable = if (minClearMm > 0.0) clear < minClearMm - 1e-9 else clear < 0.0
        if (spacingTooSmall) {
            // The remedy is computed, not guessed: the smallest standard diameter that carries the same steel at or above the minimum spacing.
            var remedy = "no diameter up to Ø32 fits this steel at ${"%.0f".format(minSpacing)} mm - increase the depth"
            for (d2 in doubleArrayOf(20.0, 25.0, 32.0)) {
                val n2 = max(ceil(total / barArea(d2)).toInt(), 2)
                val s2 = widthMm / n2
                if (s2 >= minSpacing - 1e-9) {
                    remedy = "Ø${d2.toInt()} would give $n2 bars at ${"%.0f".format(s2)} mm"
                    break
                }
            }
            fails?.add(
                "$label: ${"%.0f".format(asRequiredMm2)} mm² over ${"%.0f".format(widthMm)} mm needs ${n}Ø${dia.toInt()} at " +
                    "${"%.1f".format(spacing)} mm, below the ${"%.0f".format(minSpacing)} mm minimum; $remedy"
            )
        }
        val problem = if (notPlaceable) placementProblem(total, widthMm, n, dia, sideMm, minClear, clearBasis) else null
        if (problem != null) fails?.add("$label: $problem")
        val provided = n * barArea(dia)
        return ReinforcementResult(
            numberOfBars = n,
            barDiameter = dia,
            isSafe = provided >= total && !spacingTooSmall && !notPlaceable,
            areaRequired = total,
            areaProvided = provided,
            spacing = spacing,
            clearSpacingMm = clear,
            usableWidthMm = usable,
            minClearSpacingMm = minClearMm,
            placeable = !notPlaceable,
            placementProblem = problem
        )
    }

    /**
     * يرفض القاعدة مرة واحدة: الاتجاهان معًا، لا تحذير لكل اتجاه.
     *
     * A pad is one design. When either direction cannot be placed, the pad is refused once: both directions'
     * requirements in the same sentence, so the reader can see which one drove it, then the widest set that fits -
     * the smallest standard diameter above the one selected whose bars sit inside the usable width at or above the
     * minimum spacing and clear distance and still carry the requirement - with what it carries against what was
     * required. Two per-direction warnings would leave the conclusion for the reader to assemble.
     */
    private fun padRefusal(
        pad: String,
        alongRequiredMm2: Double, alongWidthMm: Double,
        acrossRequiredMm2: Double, acrossWidthMm: Double,
        alongBars: ReinforcementResult, acrossBars: ReinforcementResult,
        sideMm: Double, minSpacing: Double, minClear: (Double) -> Double
    ): String? {
        if (alongBars.isSafe && acrossBars.isSafe) return null
        fun remedy(required: Double, widthMm: Double): String {
            val usable = widthMm - 2.0 * sideMm
            for (d2 in STANDARD_DIAMETERS) {
                val n = max(ceil(required / barArea(d2)).toInt(), 2)
                val spacing = widthMm / n
                val clear = if (n <= 1) usable else (usable - n * d2) / (n - 1)
                val carries = n * barArea(d2)
                if (spacing >= minSpacing - 1e-9 && clear >= minClear(d2) - 1e-9 && carries >= required - 1e-9) {
                    return "Ø${d2.toInt()} at $n bars over ${"%.0f".format(widthMm)} mm, carrying " +
                        "${"%.0f".format(carries)} mm² against the ${"%.0f".format(required)} mm² required"
                }
            }
            return "no set up to Ø32 fits ${"%.0f".format(required)} mm² over ${"%.0f".format(widthMm)} mm at " +
                "${"%.0f".format(minSpacing)} mm - increase the pad depth"
        }
        val along = "along the length needs ${"%.0f".format(alongRequiredMm2)} mm² over ${"%.0f".format(alongWidthMm)} mm"
        val across = "across the width needs ${"%.0f".format(acrossRequiredMm2)} mm² over ${"%.0f".format(acrossWidthMm)} mm"
        val acrossDrives = !acrossBars.isSafe && (alongBars.isSafe || acrossRequiredMm2 >= alongRequiredMm2)
        val driverRequired = if (acrossDrives) acrossRequiredMm2 else alongRequiredMm2
        val driverWidth = if (acrossDrives) acrossWidthMm else alongWidthMm
        val asDesigned = listOfNotNull(
            if (!alongBars.isSafe) "${alongBars.numberOfBars}Ø${alongBars.barDiameter.toInt()} at ${"%.1f".format(alongBars.spacing)} mm along the length" else null,
            if (!acrossBars.isSafe) "${acrossBars.numberOfBars}Ø${acrossBars.barDiameter.toInt()} at ${"%.1f".format(acrossBars.spacing)} mm across the width" else null
        ).joinToString(" and ")
        return "$pad cannot be placed as designed: $along and $across; as designed $asDesigned, below the " +
            "${"%.0f".format(minSpacing)} mm minimum. The widest set that fits is ${remedy(driverRequired, driverWidth)}."
    }

    /** The diameters a placement remedy is computed over: the two this engine selects and the next one up. */
    private val STANDARD_DIAMETERS = doubleArrayOf(20.0, 25.0, 32.0)

    /**
     * The row cannot be placed in [widthMm]. The sentence carries what a user can act on: the clear distance the bars
     * actually leave, the minimum they were held to, and the section width each standard diameter would need. It never
     * offers a diameter at a pitch computed on the gross width, because that diameter does not fit either.
     */
    private fun placementProblem(
        total: Double, widthMm: Double, n: Int, dia: Double,
        sideMm: Double, minClear: (Double) -> Double, clearBasis: String?
    ): String {
        val usable = widthMm - 2.0 * sideMm
        val clear = if (n <= 1) usable else (usable - n * dia) / (n - 1)
        fun barsFor(d2: Double) = max(ceil(total / barArea(d2)).toInt(), 2)
        fun widthFor(d2: Double) = barsFor(d2) * d2 + (barsFor(d2) - 1) * minClear(d2) + 2.0 * sideMm
        val fits = STANDARD_DIAMETERS.firstOrNull { widthFor(it) <= widthMm + 1e-9 }
        val tail = if (fits != null)
            "Ø${fits.toInt()} would place ${barsFor(fits)} bars in this width"
        else
            "no diameter up to Ø32 places this steel in ${"%.0f".format(widthMm)} mm: " +
                STANDARD_DIAMETERS.joinToString("; ") { d2 ->
                    "Ø${d2.toInt()} ${barsFor(d2)} bars need ${"%.0f".format(widthFor(d2))} mm"
                }
        val heldTo = if (minClear(dia) > 0.0)
            "the ${"%.1f".format(minClear(dia))} mm minimum clear spacing" +
                (clearBasis?.let { " ($it)" } ?: "")
        else "the bars not overlapping"
        return "cannot be placed in a ${"%.0f".format(widthMm)} mm section: ${n}Ø${dia.toInt()} leave " +
            "${"%.1f".format(clear)} mm clear inside the ${"%.0f".format(usable)} mm usable width, against $heldTo; $tail"
    }

    /** Net punching force and concrete capacity (kN) at depth d. edge = column face on the footing edge (3-sided perimeter). */
    private fun punchVuVc(
        pu: Double, colB: Double, colT: Double, d: Double, qu: Double, fcu: Double,
        hook: ((Double, Double, Double, Double, Double, Boolean) -> Double)?, edge: Boolean
    ): Pair<Double, Double> {
        if (hook == null) {
            val perimeter = 2.0 * ((colB + d) + (colT + d))          // mm
            val vu = pu - qu * ((colB + d) * (colT + d)) / 1e6       // kN
            val vc = 0.33 * sqrt(fcu) * perimeter * d / 1000.0       // kN
            return vu to vc
        }
        // colT is the column side perpendicular to the footing edge. For the edge column the footing edge is flush with
        // the column face, so only the inner side extends d/2 and the edge side of the perimeter is absent.
        val along = if (edge) colT + d / 2.0 else colT + d
        val across = colB + d
        val bo = if (edge) 2.0 * along + across else 2.0 * (along + across)  // mm
        val vu = pu - qu * (along * across) / 1e6
        val qcup = hook(fcu, d, bo, colB, colT, edge)
        return vu to qcup * bo * d / 1000.0
    }

    /**
     * السماكة المطلوبة من قص الاختراق (punching) عند العمود.
     *
     * Returns the thickness and whether the search found a depth that satisfies punching. False means the 2000 mm
     * ceiling was reached with nothing satisfied: the thickness returned is the ceiling, not a requirement, so the
     * caller must not print the punching row as a failure at that depth.
     */
    private fun requiredThickness(
        pu: Double, colB: Double, colT: Double, qu: Double, fcu: Double,
        hook: ((Double, Double, Double, Double, Double, Boolean) -> Double)?, edge: Boolean, cover: Double,
        notThinnerThanColumn: Boolean = false
    ): Pair<Double, Boolean> {
        var d = 150.0
        var satisfied = false
        while (d <= 2000.0) {
            val (vu, vc) = punchVuVc(pu, colB, colT, d, qu, fcu, hook, edge)
            if (vc >= vu) { satisfied = true; break }
            d += 10.0
        }
        return roundUp(d + cover, 25.0).coerceAtLeast(300.0).coerceAtLeast(if (notThinnerThanColumn) roundUp(min(colB, colT), 25.0) else 0.0) to satisfied
    }

    fun design(inputs: Inputs): Result {
        val warnings = mutableListOf<String>()
        // English twin of warnings, one string per warning at the same position: the page prints one list or the other
        // by locale, and a warning with no twin would print Arabic on an English sheet.
        val warningsEn = mutableListOf<String>()
        fun warn(ar: String, en: String) { warnings.add(ar); warningsEn.add(en) }
        val codeNotes = mutableListOf<String>()
        val steps = mutableListOf<String>()
        // False once a reaction had to be substituted for a geometry the equilibrium does not resolve: the bearing
        // checks then compare pressures nobody computed, and the page reports them as not assessed.
        var reactionsComputed = true
        // Labels of the flexure designs whose section depth is too small for the moment (K > K_bal).
        val depthTooSmall = mutableListOf<String>()

        val p1 = inputs.column1Load
        val p2 = inputs.column2Load
        val qAllow = inputs.soilBearingCapacity
        val fcu = inputs.fcu
        val fy = inputs.fy
        val loadFactor = max(inputs.deadLoadFactor, inputs.liveLoadFactor)
        val flexFails = mutableListOf<String>()

        // ── 1. الهندسة ──
        val dcc = inputs.distanceBetweenColumns / 1000.0     // m, c-c
        val x1 = inputs.column1Depth / 2000.0                // m, property line → col1 center
        val x2 = x1 + dcc                                    // m, property line → col2 center
        val col1Half = inputs.column1Depth / 2000.0
        val proj1 = max(0.60, x1)
        val l1 = roundUp(max(x1 + col1Half + proj1, 1.50), 0.05) // m, footing 1 length
        val c1 = l1 / 2.0                                    // m, footing 1 centroid

        // ── 2. ردود الفعل (توازن العزوم حول العمود الداخلي) ──
        val denom = x2 - c1
        var r1: Double
        if (denom > 0.10) {
            r1 = p1 * dcc / denom
        } else {
            warn("تباعد الأعمدة صغير جدًا مقارنة بأبعاد القاعدة الخارجية — تحقق من المدخلات.",
                "Column spacing is too small against the outer footing dimensions - check the inputs.")
            r1 = p1 * 3.0
            reactionsComputed = false
        }
        if (r1 <= 0.0 || !r1.isFinite()) {
            warn("ردّ فعل القاعدة الخارجية غير منطقي — تم فرض قيمة حدّية.",
                "The outer footing reaction is not a sensible number - a limiting value was forced.")
            r1 = p1
            reactionsComputed = false
        }
        var r2 = (p1 + p2) - r1
        if (r2 <= 0.0) {
            warn("ردّ فعل القاعدة الداخلية سالب — راجع أبعاد القاعدة الخارجية.",
                "The inner footing reaction came out negative - review the outer footing dimensions.")
            r2 = kotlin.math.max(p2, 1.0)
            r1 = (p1 + p2) - r2
            reactionsComputed = false
        }

        steps.add("R1 = P1·L/(x2−c1) = ${"%.1f".format(p1)}·${"%.2f".format(dcc)}/(${"%.2f".format(x2)}−${"%.2f".format(c1)}) = ${"%.1f".format(r1)} kN")
        steps.add("R2 = (P1+P2) − R1 = ${"%.1f".format(p1 + p2)} − ${"%.1f".format(r1)} = ${"%.1f".format(r2)} kN")

        // ── 3. أبعاد القواعد (service) ──
        val a1 = roundUp(max(r1 / qAllow / l1, 1.00), 0.05)   // m width
        val area1 = l1 * a1
        val q1 = r1 / area1                                  // kPa

        val a2 = roundUp(max(sqrt(r2 / qAllow) * 1.10, 1.00), 0.05)
        val b2 = a2
        val area2 = a2 * b2
        val q2 = r2 / area2                                  // kPa

        steps.add("Footing 1: A = R1/q = ${"%.1f".format(r1)}/${"%.1f".format(qAllow)} = ${"%.2f".format(r1 / qAllow)} m² → ${"%.2f".format(l1)}×${"%.2f".format(a1)} m (q = ${"%.1f".format(q1)} kPa)")
        steps.add("Footing 2: A = R2/q = ${"%.2f".format(r2 / qAllow)} m² → ${"%.2f".format(a2)}×${"%.2f".format(b2)} m (q = ${"%.1f".format(q2)} kPa)")

        // ── 4. السماكة من قص الاختراق ──
        // Vu = Pu(column) − qu·A_crit, where qu is the factored SOIL PRESSURE under each footing = R·γ/A
        // (strap action makes R1 > P1 and R2 < P2, so qu is NOT Pu/A).
        val cover = inputs.cover
        val pu1 = p1 * loadFactor
        val pu2 = p2 * loadFactor
        val qu1 = r1 * loadFactor / area1
        val qu2 = r2 * loadFactor / area2
        val (h1, thickness1Satisfied) = requiredThickness(pu1, inputs.column1Width, inputs.column1Depth, qu1, fcu, inputs.punchingQcup, true, cover, inputs.footingNotThinnerThanColumn)
        val (h2, thickness2Satisfied) = requiredThickness(pu2, inputs.column2Width, inputs.column2Depth, qu2, fcu, inputs.punchingQcup, false, cover, inputs.footingNotThinnerThanColumn)
        val d1 = h1 - cover
        val d2 = h2 - cover

        steps.add("Thickness 1 (punching) = ${"%.0f".format(h1)} mm ; Thickness 2 = ${"%.0f".format(h2)} mm")

        // ── 5. فحص الاختراق الفعلي ──
        val punch1 = punching(pu1, inputs.column1Width, inputs.column1Depth, h1, qu1, fcu, inputs.punchingQcup, true, cover)
        val punch2 = punching(pu2, inputs.column2Width, inputs.column2Depth, h2, qu2, fcu, inputs.punchingQcup, false, cover)

        // ── 6. تسليح القواعد (انحناء عند وجه العمود) ──
        val pOut1 = max(x1 - col1Half, 0.05)
        val pIn1 = max(l1 - x1 - col1Half, 0.05)
        // STRAP-4: flexure in BOTH directions; the short-direction cantilever at the column face usually governs.
        val mu1Len = qu1 * max(pOut1, pIn1).pow(2) / 2.0                          // kN.m/m, length direction
        val mu1W = qu1 * (a1 - inputs.column1Width / 1000.0).pow(2) / 8.0          // kN.m/m, width direction: 2·q·proj²/2 over 1 m
        // One moment per direction, one rate per direction, one total per direction. The old max(mu1Len, mu1W)
        // collapsed the two into one rate and multiplied it by the width for both, so whichever moment governed, one
        // of the two rows was the other direction's steel in this direction's layout.
        val steel1 = flexureSteel(mu1Len, 1000.0, d1, h1, fy, fcu, inputs.flexureAs, flexFails, "Footing 1 along the length", inputs.footingMinSteelRatio ?: 0.0015, inputs.footingMinSteelAreaPerM)
        val steel1Across = flexureSteel(mu1W, 1000.0, d1, h1, fy, fcu, inputs.flexureAs, flexFails, "Footing 1 across the width", inputs.footingMinSteelRatio ?: 0.0015, inputs.footingMinSteelAreaPerM)
        if (steel1.depthTooSmall || steel1Across.depthTooSmall) depthTooSmall.add("Footing 1")
        val as1 = steel1.area
        val as1Across = steel1Across.area
        // The cited clear-spacing rule the code lane injected; with none, only the physical fit is checked.
        val clearRule: (Double) -> Double = inputs.clearSpacingMm ?: { 0.0 }
        // The length-direction steel is spaced across the pad's width (a1); the width-direction steel is spaced along
        // its length (l1). Each total is its own rate times the dimension its bars are spaced on.
        val bar1 = chooseBars(as1 * a1, a1 * 1000.0, 16.0, 100.0, 200.0, cover, clearRule, inputs.clearSpacingBasis, null, "Footing 1 along the length")
        val bar1Across = chooseBars(as1Across * l1, l1 * 1000.0, 16.0, 100.0, 200.0, cover, clearRule, inputs.clearSpacingBasis, null, "Footing 1 across the width")

        val p2Proj = max((a2 - inputs.column2Depth / 1000.0) / 2.0, 0.05)
        val p2ProjAcross = max((b2 - inputs.column2Width / 1000.0) / 2.0, 0.05)
        val mu2 = qu2 * p2Proj.pow(2) / 2.0
        val mu2Across = qu2 * p2ProjAcross.pow(2) / 2.0
        val steel2 = flexureSteel(mu2, 1000.0, d2, h2, fy, fcu, inputs.flexureAs, flexFails, "Footing 2 along the length", inputs.footingMinSteelRatio ?: 0.0015, inputs.footingMinSteelAreaPerM)
        val steel2Across = flexureSteel(mu2Across, 1000.0, d2, h2, fy, fcu, inputs.flexureAs, flexFails, "Footing 2 across the width", inputs.footingMinSteelRatio ?: 0.0015, inputs.footingMinSteelAreaPerM)
        if (steel2.depthTooSmall || steel2Across.depthTooSmall) depthTooSmall.add("Footing 2")
        val as2 = steel2.area
        val as2Across = steel2Across.area
        // Square or not, both directions are designed and each states its own row.
        val bar2 = chooseBars(as2 * b2, b2 * 1000.0, 16.0, 100.0, 200.0, cover, clearRule, inputs.clearSpacingBasis, null, "Footing 2 along the length")
        val bar2Across = chooseBars(as2Across * a2, a2 * 1000.0, 16.0, 100.0, 200.0, cover, clearRule, inputs.clearSpacingBasis, null, "Footing 2 across the width")

        // A pad is one design: a pad whose steel cannot be placed is refused once, naming both directions' requirements
        // and the widest set that fits, rather than once per direction, which leaves the reader to assemble the verdict.
        padRefusal("Footing 1", as1 * a1, a1 * 1000.0, as1Across * l1, l1 * 1000.0, bar1, bar1Across, cover, 100.0, clearRule)?.let { flexFails.add(it) }
        padRefusal("Footing 2", as2 * b2, b2 * 1000.0, as2Across * a2, a2 * 1000.0, bar2, bar2Across, cover, 100.0, clearRule)?.let { flexFails.add(it) }

        // The step used to pair a per-metre area with a whole-width bar count and no width, which reads as if 59 D16 covered 6508 mm²/m.
        fun barStep(name: String, asPerM: Double, widthMm: Double, bar: ReinforcementResult, minSpacing: Double, notAssessed: Boolean = false): String {
            val verdict = if (bar.spacing < minSpacing - 1e-9)
                " — BELOW the ${"%.0f".format(minSpacing)} mm minimum: this steel does not fit at Ø${bar.barDiameter.toInt()}" else ""
            // A section too shallow for its moment has no designed area, so the line says what the number is instead
            // of presenting the section minimum as a flexure result.
            val basis = if (notAssessed)
                " — flexure NOT ASSESSED (K > K_bal, increase the depth): ${"%.0f".format(asPerM)} mm²/m is the code minimum, not a designed area" else ""
            return "As $name = ${"%.0f".format(asPerM)} mm²/m × ${"%.0f".format(widthMm)} mm = ${"%.0f".format(bar.areaRequired)} mm² " +
                "→ ${bar.numberOfBars}Ø${bar.barDiameter.toInt()}@${"%.1f".format(bar.spacing)} mm$verdict$basis"
        }
        steps.add(barStep("footing 1 along the length", as1, a1 * 1000.0, bar1, 100.0, steel1.depthTooSmall))
        steps.add(barStep("footing 1 across the width", as1Across, l1 * 1000.0, bar1Across, 100.0, steel1Across.depthTooSmall))
        steps.add(barStep("footing 2 along the length", as2, b2 * 1000.0, bar2, 100.0, steel2.depthTooSmall))
        steps.add(barStep("footing 2 across the width", as2Across, a2 * 1000.0, bar2Across, 100.0, steel2Across.depthTooSmall))

        // ── 7. تصميم الكاميرا الرابطة ──
        val e1 = abs(c1 - x1)
        val ms = r1 * e1 * loadFactor            // kN.m
        val vs = abs(p1 - r1) * loadFactor       // kN
        val strapW = inputs.strapBeamWidth
        // STRAP-5: beam depth derived from Ms: d_req = sqrt(Ms·1e6/(Rn,max·b)), rounded up to 50 mm, min 600 mm.
        val rBal = inputs.beamRnMax ?: 4.0
        val dReq = sqrt(max(ms, 1e-9) * 1e6 / (rBal * strapW))
        val strapDepth = inputs.strapBeamDepth ?: roundUp(max(dReq + cover, 600.0), 50.0)
        val ds = strapDepth - cover
        val steelStrap = flexureSteel(ms, strapW, ds, strapDepth, fy, fcu, inputs.flexureAs, flexFails, "Strap beam")
        if (steelStrap.depthTooSmall) depthTooSmall.add("Strap beam")
        val asStrap = steelStrap.area
        // The strap beam carries no pitch floor: the 60 mm that stood here was an app value with no source, and a pitch
        // over the gross width is not the distance the bars sit at. What decides the row is the cited CLEAR spacing
        // inside cover and stirrup, and the row is refused when it does not fit.
        val stirrupDia = 8.0
        val sideStrap = cover + stirrupDia
        val strapTop = chooseBars(asStrap, strapW, 20.0, 0.0, 200.0, sideStrap, clearRule, inputs.clearSpacingBasis, flexFails, "Strap beam top")
        val asStrapBottom = max(0.2 * asStrap, 0.0015 * strapW * strapDepth)
        val strapBottom = chooseBars(asStrapBottom, strapW, 16.0, 0.0, 200.0, sideStrap, clearRule, inputs.clearSpacingBasis, flexFails, "Strap beam bottom")

        val vcStrap = (inputs.beamQcu ?: (0.17 * sqrt(fcu))) * strapW * ds / 1000.0 // kN
        val stirrupArea = 2.0 * barArea(stirrupDia)
        // 0.87 is 1/1.15, ECP's gamma_s, and this line applied it on every code. On the ACI and SBC lanes the concrete
        // term above already carries phi = 0.75, so 0.87 made the stirrup term 16% larger than phi·Vs and the sum added
        // a factored Vc to an unfactored Vs. A capacity that reads high passes a section the code fails and issues
        // stirrup spacing wider than the code allows, so the factor comes from the code, not from this line.
        val stirrupSteel = inputs.stirrupSteelFactor ?: (1.0 / 1.15)
        val stirrupSpacing: Double = if (vs > vcStrap) {
            val sReq = stirrupSteel * fy * stirrupArea * ds / ((vs - vcStrap) * 1000.0)
            roundDown(min(sReq, 200.0), 25.0).coerceAtLeast(75.0)
        } else 200.0
        val stirrupShearCapacity = stirrupSteel * fy * stirrupArea * ds / (stirrupSpacing * 1000.0)
        val totalStrapShearCapacity = vcStrap + stirrupShearCapacity

        steps.add("Strap: M = R1·|c1−x1|·γ = ${"%.1f".format(r1)}×${"%.2f".format(e1)}×${"%.1f".format(loadFactor)} = ${"%.1f".format(ms)} kN.m")
        steps.add("Strap: V = |P1−R1|·γ = ${"%.1f".format(vs)} kN ; Asₜ = ${"%.0f".format(asStrap)} mm² → " +
            if (strapTop.placeable) "${strapTop.numberOfBars}Ø${strapTop.barDiameter.toInt()}"
            else "no bar layout: the required row does not fit the ${strapW.toInt()} mm beam")
        steps.add("Strap stirrups: Ø${stirrupDia.toInt()}@${"%.0f".format(stirrupSpacing)} mm; Vn = Vc + ${"%.2f".format(stirrupSteel)}·fy·Av·d/s = ${"%.1f".format(totalStrapShearCapacity)} kN")

        // ── 8. التقييم ──
        val bearingOk = q1 <= qAllow * 1.001 && q2 <= qAllow * 1.001
        val punchingOk = punch1.first <= punch1.second && punch2.first <= punch2.second
        val flexureOk = bar1.isSafe && bar1Across.isSafe && bar2.isSafe && bar2Across.isSafe &&
            strapTop.isSafe && strapBottom.isSafe && flexFails.isEmpty()
        val shearOk = vs <= totalStrapShearCapacity
        val isSafe = bearingOk && punchingOk && flexureOk && shearOk

        if (!bearingOk) warn("ضغط التربة يتجاوز المسموح — زد أبعاد القواعد.",
            "Soil pressure exceeds the allowable - increase the footing dimensions.")
        if (!punchingOk) warn("قص الاختراق يتجاوز المقاومة — زد سماكة القاعدة.",
            "Punching shear exceeds the resistance - increase the footing thickness.")
        // flexFails entries are already English; the twin list carries the same strings at the same positions.
        warnings.addAll(flexFails); warningsEn.addAll(flexFails)
        if (!flexureOk) warn("تسليح الانحناء غير كافٍ — زد التسليح أو العمق.",
            "Flexural steel is insufficient - increase the steel or the depth.")
        if (!shearOk) warn("مقاومة القص للكمر الرابط غير كافية — زد التسليح العرضي أو العمق.",
            "Strap beam shear resistance is insufficient - increase the stirrups or the depth.")

        codeNotes.add("Strap Footing — Unified Engine (uniform soil pressure method)")
        codeNotes.add("Cover = ${"%.0f".format(cover)} mm (design input; each code lane adds its own source note)")
        codeNotes.add("Strap beam and footing self-weight are not included in the statics (service loads to soil slightly understated; the design reference, does not cover strap footings; the uniform-pressure method neglects self-weight)")
        codeNotes.add("ردود الفعل: R1 = ${"%.1f".format(r1)} kN, R2 = ${"%.1f".format(r2)} kN")

        return Result(
            footing1 = FootingDimension(
                width = a1 * 1000.0, length = l1 * 1000.0, thickness = h1, reinforcement = bar1, reinforcementAcross = bar1Across
            ),
            footing2 = FootingDimension(
                width = b2 * 1000.0, length = a2 * 1000.0, thickness = h2, reinforcement = bar2, reinforcementAcross = bar2Across
            ),
            strapBeam = StrapBeamResult(
                width = strapW, depth = strapDepth,
                topReinforcement = strapTop, bottomReinforcement = strapBottom,
                maxMoment = ms, maxShear = vs,
                stirrupSpacing = stirrupSpacing, stirrupDiameter = stirrupDia
            ),
            reactions = r1 to r2,
            isSafe = isSafe,
            warnings = warnings,
            warningsEn = warningsEn,
            reactionsComputed = reactionsComputed,
            footing1ThicknessSatisfied = thickness1Satisfied,
            footing2ThicknessSatisfied = thickness2Satisfied,
            flexureDepthTooSmall = depthTooSmall,
            codeNotes = codeNotes,
            soilPressure1 = q1,
            soilPressure2 = q2,
            allowableSoilPressure = qAllow,
            punchingShear1 = punch1.first,
            punchingCapacity1 = punch1.second,
            punchingShear2 = punch2.first,
            punchingCapacity2 = punch2.second,
            strapMoment = ms,
            strapShear = vs,
            strapAsRequired = asStrap,
            strapAsProvided = strapTop.areaProvided,
            strapShearCapacity = totalStrapShearCapacity,
            calculationSteps = steps
        )
    }

    private fun punching(
        pu: Double, colB: Double, colT: Double, h: Double, qu: Double, fcu: Double,
        hook: ((Double, Double, Double, Double, Double, Boolean) -> Double)?, edge: Boolean, cover: Double
    ): Pair<Double, Double> = punchVuVc(pu, colB, colT, h - cover, qu, fcu, hook, edge)
}
