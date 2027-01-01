package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.utils.ColumnSteelTakeoff
import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.column.PunchingSlabBar
import com.civileg.app.domain.calculations.column.SecondOrderLimit
import com.civileg.app.domain.calculations.column.ColumnSectionGeometry
import com.civileg.app.domain.calculations.PunchingPerimeter
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

/**
 * تصميم أعمدة متقدم حسب الكود الأمريكي ACI 318
 * يغطي جميع حالات التصميم: النحافة، الانحناء الثنائي، الأعمدة الحلزونية،
 * قص الاختراق، منحنى التفاعل، وتكبير العزوم
 */
class ACIAdvancedColumn : ColumnDesign {

    /**
     * The longitudinal-steel row: the ratio the design reached, the ceiling it was held to, and whether it clears it.
     *
     * ACI 318M-14 10.6.1.1 caps every column at 0.08Ag and 18.7.4.1 caps a special moment frame column at 0.06Ag - "Ast
     * shall be at least 0.01Ag and shall not exceed 0.06Ag" - so the same section can pass on one page and fail on another
     * unless both read the mode the same way. The ceiling printed is the one the design was formed at, not a constant:
     * this engine passes its frame flag into the design itself.
     */
    internal fun steelRatioCheck(agMm2: Double, astProvidedMm2: Double, isSeismicZone: Boolean): SteelRatioCheck {
        val limit = if (isSeismicZone) 0.06 else 0.08
        val clause = if (isSeismicZone)
            "ACI 318 18.7.4.1, column of a special moment frame: Ast at least 0.01Ag and not more than 0.06Ag"
        else
            "ACI 318 10.6.1.1: Ast at least 0.01Ag and not more than 0.08Ag"
        val ratio = if (agMm2 > 0.0) astProvidedMm2 / agMm2 else 0.0
        return SteelRatioCheck(
            ratioPercent = ratio * 100.0,
            limitPercent = limit * 100.0,
            clause = clause,
            isSafe = ratio <= limit + 1e-9
        )
    }

    companion object {
        /**
         * ACI 318M-14 18.7.5.1: the length lo over which the closely spaced transverse reinforcement is required at each
         * joint face and on both sides of a section where flexural yielding is likely - the greatest of the column
         * depth at that face, one-sixth of the clear span, and 450 mm. Read from the printed copy, not inferred from
         * SBC 304's parallel numbering: the two clauses print the same three terms, and this one is ACI's own.
         */
        fun confinementLengthMm(columnDepthMm: Double, clearSpanMm: Double): Double =
            maxOf(columnDepthMm, clearSpanMm / 6.0, 450.0)

        /**
         * ACI 318M-14 18.7.5.3: the spacing of the transverse reinforcement over lo, not exceeding the smallest of a
         * quarter of the minimum column dimension, six times the diameter of the smallest longitudinal bar, and so from
         * Eq. (18.7.5.3) - so = 100 + (350 - hx)/3, not over 150 mm and, as the clause states, need not be taken less
         * than 100 mm. hx is not an input, so so is taken at its floor of 100 mm: 18.7.5.2 caps hx at 350 mm, which
         * makes the floor the value the equation gives at that cap and never above the so a known hx would give.
         */
        fun confinementSpacingMm(minDimensionMm: Double, smallestBarMm: Double): Double =
            minOf(minDimensionMm / 4.0, 6.0 * smallestBarMm, 100.0)

        /** ACI 318M-14 18.7.5.5: beyond lo, the spacing is not over the lesser of six times the smallest bar and 150 mm. */
        fun beyondZoneSpacingMm(smallestBarMm: Double): Double = minOf(6.0 * smallestBarMm, 150.0)

        private const val PHI_TIED = 0.65          // ACI 21.2.1(b) - tied columns
        private const val PHI_SPIRAL = 0.75        // ACI 21.2.1(b) - spiral columns
        private const val PHI_FLEXURE = 0.9        // ACI 21.2.1(a) - tension-controlled
        private const val PHI_SHEAR = 0.75         // ACI 21.2.1(c) - shear
        private const val BETA_1_DEFAULT = 0.85    // for fc' <= 28 MPa (ACI 22.2.2.4.1)
        private const val EPSILON_CU = 0.003       // ACI 22.2.2.1 - max concrete strain
        private const val EPSILON_T_MIN = 0.005    // tension-controlled limit (ACI 21.2.2)
        private const val EPSILON_TY = 0.002       // compression-controlled limit (ACI Table 21.2.2)
        private const val NS_LIMIT = 22.0          // tied columns (ACI 22.4.2.1)
        private const val NS_LIMIT_SPIRAL = 28.0   // spiral columns (ACI 22.4.2.1)
        private const val ES = 200_000.0           // Steel modulus of elasticity (MPa)
        private const val LAMBDA = 1.0             // Normal-weight concrete (ACI 19.2.4.1)
        private const val CLEAR_COVER = 40.0       // mm - ACI 20.6.1

        /**
         * The bar this page draws its section with when no design has chosen one, mm. It is the diameter the bar-count
         * estimate in the diagram already assumed (As / (pi 16^2 / 4)), so the drawn bar and the counted bars are the
         * same bar rather than two guesses.
         */
        private const val DEFAULT_BAR_MM = 16.0
        private const val TIE_BAR_EXTRA = 10.0     // mm - tie bar diameter estimate
        /**
         * The default for [designAdvancedColumn]'s beta_dns input. 1.0 is the conservative end - a larger beta_dns gives
         * a smaller (EI)eff and a larger magnifier - and it is the value SBCAdvancedColumn and CalculatorEngine carry with
         * the same reason. The 0.6 that used to sit here was the commentary's simplification, applied to every column
         * with no way for a designer to change it.
         */
        const val DEFAULT_BETA_DNS = 1.0

        /** ACI standard bar diameters (No.3 through No.11 in metric) */
        private val ACI_BAR_DIAMETERS = listOf(
            10.0, 12.0, 14.0, 16.0, 19.0, 22.0, 25.0, 29.0, 32.0, 36.0
        )
    }

    private val baseDesign = ACIColumn()
    private val inventoryAnalyzer = AnalyzeRebarInventory()

    // ═══════════════════════════════════════════════════════════════════
    // MAIN DESIGN FUNCTION
    // ═══════════════════════════════════════════════════════════════════

    /**
     * تصميم عمود متقدم حسب ACI 318
     * Advanced column design covering slenderness, biaxial bending, interaction diagrams,
     * spiral/tied reinforcement, and punching shear checks.
     *
     * @param columnType نوع العمود وأبعاده
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param axialLoad الحمل المحوري التصميمي (kN)
     * @param momentX العزم حول المحور X (kN.m)
     * @param momentY العزم حول المحور Y (kN.m)
     * @param unsupportedLength الطول غير المدعوم (m)
     * @param endConditions ظروف التثبيت
     * @param connectedSlab نوع البلاطة المتصلة
     * @param hasCap هل يوجد رأس عمود (column cap)
     * @param inventory مخزون الحديد المتاح
     * @param loadCombination مجموعة التحميل
     * @param isSpiral هل العمود حلزوني
     * @param exposure تعرض سطح الشد، ومنه يُقرأ الغطاء من جدول 20.6.1.3.1
     * @param slabDepth سمك البلاطة للقص الاختراقي (mm)
     */
    fun designAdvancedColumn(
        columnType: ColumnType,
        fcu: Double,
        fy: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        unsupportedLength: Double,
        endConditions: ColumnEndConditions,
        connectedSlab: ConnectedSlabType,
        hasCap: Boolean,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        columnPlacement: ColumnPlacement,
        isSpiral: Boolean = false,
        /**
         * The exposure of the tension surface, which is what ACI 318M-14 Table 20.6.1.3.1 keys the cover on. The page
         * has collected it all along and the SBC door passes it; this one did not, so every ACI column designed here
         * was covered at the constant 40 mm whatever its exposure - 10 mm under the table on an exposed column and
         * 35 mm under on one cast against ground.
         */
        exposure: SurfaceExposure = SurfaceExposure.INTERIOR,
        /**
         * The thickness of the slab this column punches through, mm. Null when the page did not collect one, and the
         * punching check then reports that it was not evaluated rather than forming a capacity on a default slab: a
         * capacity printed for a slab nobody entered looks exactly like the design's own number.
         */
        slabDepth: Double? = null,
        /** The slab's bar diameter, mm, when the page collected one: the half bar the effective depth is short by. */
        slabBarDiameterMm: Double? = null,
        /**
         * True when the column belongs to a special moment frame, so ACI 318M-14 18.7.5 applies: the confined length lo
         * at each end and the closer tie spacing inside it. False leaves every number on this path as it was - a column
         * with no seismic case has no confined zone, and absent is the honest answer rather than a zero-length one.
         */
        isSeismicZone: Boolean = false,
        /**
         * beta_dns, ACI 318 6.6.4.4.4: the ratio of the maximum factored sustained axial load to the maximum factored
         * axial load for the same combination. An input, not a constant: this used to be a private constant of 0.6 that
         * no page could change, so every ACI column's stiffness was divided by 1.6 from a number nobody entered.
         */
        betaDns: Double = DEFAULT_BETA_DNS
    ): AdvancedColumnResult {
        // ── The cover, from the table and the exposure, before anything is placed ──
        // ACI 318M-14 Table 20.6.1.3.1: 75 mm cast against and permanently in contact with ground; 50 mm exposed to
        // weather or in contact with ground for Dia 18 through Dia 50 bars (40 for Dia 16 and smaller); 40 mm for the
        // primary reinforcement, stirrups, ties, spirals and hoops of a column not exposed. The bar-size half of the
        // exposed row cannot be read before the design places a bar, so the exposed row is taken at its Dia 18 to
        // Dia 50 value and the note says which row that is - the same choice the SBC door makes, so the two codes
        // cover the same column the same way.
        val clearCover = coverFor(exposure)

        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.notNull("columnType", columnType)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("axialLoad", axialLoad)
        InputGuard.nonNegative("momentX", momentX)
        InputGuard.nonNegative("momentY", momentY)
        InputGuard.positive("unsupportedLength", unsupportedLength)
        InputGuard.notNull("endConditions", endConditions)
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("clearCover", clearCover)
        if (slabDepth != null) InputGuard.positive("slabDepth", slabDepth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        codeNotes.add(CodeReference.ACI.COLUMN_AXIAL)
        codeNotes.add(CodeReference.ACI.COLUMN_REINFORCEMENT_MIN)
        val fcPrime = 0.8 * fcu // Cube to cylinder conversion for ACI

        // ── Section geometry ──
        val (b, h) = getColumnDimensions(columnType)
        val Ag = columnType.getGrossArea()

        // ── Step 1: Slenderness analysis, one axis at a time ──
        val (kFactor, isSway) = calculateEffectiveLengthFactor(endConditions)
        require(betaDns >= 0.0) { "beta_dns cannot be negative." }
        // The one slenderness routine the app has (ACIColumn.calculateSlendernessEffect), called once per axis with the
        // dimension in the direction of bending named explicitly: X bends in the depth direction, Y in the width
        // direction, the mapping SBCAdvancedColumn uses. It used to be one r = 0.3 x min(b, h) and one Ig = b h^3/12
        // beside it, with that single stiffness magnifying both moments, so a 300 x 800 column was checked on the weak
        // axis and magnified with the strong-axis stiffness: 800 x 300^3/12 is 7.11 times smaller than 300 x 800^3/12.
        // A circular section is one axis by symmetry and keeps 6.2.5.1(c): r = 0.25 d and Ig = pi d^4/64, which the
        // shape helpers already give.
        val rectangular = columnType is ColumnType.Rectangular
        val axisX: ACIColumn.SlendernessEffect
        val axisY: ACIColumn.SlendernessEffect
        if (rectangular) {
            axisX = baseDesign.calculateSlendernessEffect(unsupportedLength, kFactor, b, h, fcu, betaDns)
            axisY = baseDesign.calculateSlendernessEffect(unsupportedLength, kFactor, h, b, fcu, betaDns)
        } else {
            val ec = 4700.0 * sqrt(fcPrime) // ACI 19.2.2.1
            val kLuMm = kFactor * unsupportedLength * 1000.0
            // One effect per axis, each on its own Ig and its own r. A T's and an L's Ig differ about the two axes -
            // 6.204e9 against 2.404e9 mm4 on a 400 x 600 L of 300 mm thickness - so the single effect that stood here,
            // built from the equal-area square's one Ig, magnified both moments with a stiffness that was right for
            // neither axis. There is no single value to substitute: the axis whose stand-in Ig is too SMALL is the
            // unconservative one, because Pc is then overstated and the magnified moment understated.
            fun effectAbout(aboutX: Boolean): ACIColumn.SlendernessEffect {
                val igShape = getGrossMomentOfInertia(columnType, aboutX)
                val rShape = getRadiusOfGyration(columnType, aboutX)
                // 6.6.4.4.4(a): (EI)eff = 0.4 Ec Ig / (1 + beta_dns); 6.6.4.4.2: Pc = pi^2 (EI)eff / (k Lu)^2, in kN.
                val pcKn = PI * PI * (0.4 * ec * igShape / (1.0 + betaDns)) / (kLuMm * kLuMm) / 1000.0
                val lam = calculateSlendernessRatio(kFactor, unsupportedLength, rShape)
                return ACIColumn.SlendernessEffect(
                    assessed = true,
                    slendernessRatio = lam,
                    isSlender = !isShortColumn(lam, isSpiral),
                    criticalLoadKn = pcKn,
                    // 6.2.5.1 gives a circle its own item (b) and every other shape item (c), and a circle keeps (b):
                    // its sqrt(Ig/Ag) is exactly 0.25 D, so the two rules agree and the clause should say which one the
                    // number came from.
                    clause = if (columnType is ColumnType.Circular) "ACI 318 6.2.5.1(b) with 6.6.4.4.4(a)"
                             else "ACI 318 6.2.5.1(c) with 6.6.4.4.4(a)"
                )
            }
            axisX = effectAbout(true)
            axisY = effectAbout(false)
        }
        val slendernessRatio = maxOf(axisX.slendernessRatio, axisY.slendernessRatio)
        val short = isShortColumn(slendernessRatio, isSpiral)

        if (!short) {
            warnings.add("⚠️ عمود نحيف! يجب مراعاة التأثيرات من الدرجة الثانية (P-Delta)")
            codeNotes.add(String.format("ACI 318-22.4: Slenderness ratio λ=%.1f > %.0f", slendernessRatio, if (isSpiral) NS_LIMIT_SPIRAL else NS_LIMIT))
        }

        // ── Step 2: Moment magnification for slender columns, each axis on its own Pc ──
        val KLu = kFactor * unsupportedLength // m
        val Pu = axialLoad
        // calculateMomentMagnification takes Pc in N; SlendernessEffect carries kN.
        val magnifierX = if (!short) calculateMomentMagnification(Pu, momentX, axisX.criticalLoadKn * 1000.0) else 1.0
        val magnifierY = if (!short) calculateMomentMagnification(Pu, momentY, axisY.criticalLoadKn * 1000.0) else 1.0
        // beta_dns and both critical loads travel with the result, so the page and the report can print which value
        // produced the magnifier and which clause it came from.
        codeNotes.add(
            String.format(
                java.util.Locale.ROOT,
                "ACI 318 6.6.4.4.4: beta_dns = %.2f (input). Pc = %.1f kN about X and %.1f kN about Y, each from " +
                    "6.6.4.4.4(a) with the section dimension in that bending direction (6.2.5.1(b)).",
                betaDns, axisX.criticalLoadKn, axisY.criticalLoadKn
            )
        )

        val MxDesign = momentX * magnifierX
        val MyDesign = momentY * magnifierY

        // ACI 318 6.2.5.3: Mu including second-order effects shall not exceed 1.4 Mu from first-order effects. The
        // magnified moment above stays the one the section is designed for - the ratio is reported, never clamped - and
        // past the limit the verdict is a failure of this check rather than a smaller number. 0.75 Pc is the same
        // denominator calculateMomentMagnification uses, so "stable" means that denominator was positive.
        val secondOrderDelta = max(magnifierX, magnifierY)
        val secondOrderStable = short || Pu < 0.75 * minOf(axisX.criticalLoadKn, axisY.criticalLoadKn)
        val secondOrderOk = secondOrderStable && SecondOrderLimit.within(secondOrderDelta, DesignCode.ACI)
        if (!short && secondOrderStable && !secondOrderOk) {
            warnings.add(
                "⚠️ معامل التضخيم %.2f يزيد عن حد 1.4 (ACI 318 6.2.5.3): العزم مع تأثيرات الدرجة الثانية لا يجوز أن يزيد عن 1.4 مرة العزم من الدرجة الأولى. زِد القطاع أو قلّل الطول الفعّال.".format(secondOrderDelta)
            )
        }

        if (magnifierX > 1.05 || magnifierY > 1.05) {
            codeNotes.add(String.format("ACI 22.4.2.1: Moment magnification δx=%.2f, δy=%.2f", magnifierX, magnifierY))
        }

        // ── Step 3: Reinforcement design ──
        // One sizing method for this code: the strain-compatibility biaxial contour the basic ACI column sizes with
        // (ACIColumn.calculateReinforcement), on the moments above after slenderness. This used to size from
        // max(axial area, Mu/(0.8 d fy)), a lever arm that is not an interaction and took the larger of two separately
        // derived areas: at 400x400, fcu 30, fy 420, Pu 1500 kN, Mx 60 kN.m, My 200 kN.m it chose 1810 mm2 where the
        // contour needs 7854, and the biaxial check below then called that section unsafe while this result called it
        // safe. Passing fcu, not fcPrime: the base engine makes the cube-to-cylinder conversion itself (R3).
        val reinforcementResult = baseDesign.calculateReinforcement(
            fcu, fy, b, h, Pu, MxDesign, MyDesign, loadCombination, specialMomentFrame = isSeismicZone
        )

        // ── Step 4: Capacity calculations ──
        val As = reinforcementResult.astProvided
        val axialCapacity = calculateAxialCapacityWithPhi(
            fcPrime, fy, b, h, As, Ag, isSpiral
        )

        // The capacity is read off the same section the bars are drawn on: the bar this design printed, at its
        // centroid. The two dEff values that stood here were formed correctly and then passed to a function that
        // regenerated the diagram from the cover alone and never read them.
        val momentCapacityX = calculateMomentCapacity(
            fcPrime, fy, b, h, As, reinforcementResult.barDiameter, Ag, isSpiral, clearCover
        )
        val momentCapacityY = if (abs(b - h) > 1.0) {
            calculateMomentCapacity(fcPrime, fy, h, b, As, reinforcementResult.barDiameter, Ag, isSpiral, clearCover)
        } else {
            momentCapacityX
        }

        // ── Step 5: Biaxial bending check ──
        // One verdict, from the method that chose the steel. The ratio is demand over capacity in the demand
        // direction, evaluated on the same strain-compatibility section that Step 3 accepts or rejects a bar count
        // with, so a section the sizing accepts cannot read unsafe here and one it rejects cannot read safe.
        //
        // The two methods that used to stand here are deleted rather than kept behind a flag: Bresler's reciprocal
        // load method and a load contour with a fitted exponent (alpha = 1.15 + 0.84 r, Hsu 1973). Both rebuilt the
        // interaction surface from uniaxial capacities, and this section computes that surface directly, so judging a
        // section sized by the contour with an approximation of the contour could return the opposite verdict.
        //
        // Basis for the surviving method, stated rather than cited: equilibrium at the section; 0.85 fc' over the
        // compression zone bounded by the section edges and a line parallel to the neutral axis; c measured
        // perpendicular to that axis; the neutral-axis orientation solved so the capacity moment direction matches the
        // demand direction; and, where several orientations match, the lowest capacity governing. The ACI 318 body
        // carries no biaxial method, so this is a stated method and not a clause - no clause number is claimed here.
        val biaxialCheck = if (abs(momentX) > 0.01 && abs(momentY) > 0.01) {
            val utilization = baseDesign.biaxialUtilization(
                fcu, fy, b, h, As, reinforcementResult.numberOfBars, reinforcementResult.barDiameter,
                Pu, MxDesign, MyDesign
            )
            BiaxialCheckResult(
                interactionFactor = utilization ?: Double.POSITIVE_INFINITY,
                isSafe = utilization != null && utilization <= 1.0,
                formula = if (utilization == null) {
                    "Strain-compatibility section equilibrium in the demand direction: no capacity at this axial " +
                        "load in the demand direction (stated method; the ACI 318 body carries no biaxial method)"
                } else {
                    String.format(
                        "Strain-compatibility section equilibrium in the demand direction: |Mu| / capacity = %.3f " +
                            "(stated method; the ACI 318 body carries no biaxial method)",
                        utilization
                    )
                }
            )
        } else null

        if (biaxialCheck != null && !biaxialCheck.isSafe) {
            warnings.add("❌ فشل فحص الانحناء الثنائي! يجب زيادة مقطع العمود أو التسليح")
        }

        // ── Step 6: Spiral reinforcement design ──
        if (isSpiral) {
            val spiralResult = designSpiralReinforcement(fcPrime, fy, columnType, Ag, clearCover)
            codeNotes.add(String.format("ACI 25.7.6: Spiral ρs=%.4f, pitch=%.0fmm, dia=%.0fmm", 
                spiralResult.third, spiralResult.first, spiralResult.second
            ))
        }

        // ── Step 7: Punching shear check (flat slab only) ──
        val punchingCheck = if (connectedSlab == ConnectedSlabType.FLAT) {
            checkPunchingShear(columnType, Pu, fcPrime, slabDepth, clearCover, hasCap, columnPlacement, warnings, codeNotes,
                slabBarDiameterMm = slabBarDiameterMm)
        } else null

        // ── Step 8: Inventory analysis ──
        val inventoryAnalysis = inventory?.let { inv ->
            inventoryAnalyzer.analyze(
                requiredArea = reinforcementResult.astRequired,
                requiredLength = reinforcementResult.numberOfBars * unsupportedLength,
                inventory = inv,
                designCode = DesignCode.ACI,
                elementLength = unsupportedLength,
                cover = clearCover
            )
        }

        // ── Code notes ──
        codeNotes.add("ACI 318: Chapter 10 - Design of Compression Members")
        codeNotes.add(String.format("ACI 21.2.1: φ = %.2f (%s column)", 
            if (isSpiral) PHI_SPIRAL else PHI_TIED,
            if (isSpiral) "spiral" else "tied"
        ))
        codeNotes.add(String.format("ACI 10.6.1.1: Reinforcement ratio = %.2f%%", As / Ag * 100))
        if (fcu > 0) {
            codeNotes.add(String.format("fc' = 0.8 × fcu = %.0f MPa (cylinder strength)", fcPrime))
        }
        codeNotes.add(
            "ACI 318M Table 20.6.1.3.1: cover = " + String.format("%.0f", clearCover) + " mm - row: " +
                coverRow(exposure) + ". Read from the exposure entered on the page (" + exposure.labelEn + "). " +
                "The table keys cover on exposure and bar size; the exposed row is taken at its Dia 18 through " +
                "Dia 50 value, because the bar is an output of this design and cannot pick the sub-row before it runs."
        )

        // ── The member's steel and concrete, from the one column takeoff ──
        // It used to be As / 1e6 * 7850 here: longitudinal bars only, no ties, and a second density formula in a second
        // file. The takeoff counts the bars this design places and the ties at the spacing it set, and returns the
        // member's quantities; the per-metre fields are derived from them.
        val takeoff = ColumnSteelTakeoff.takeoff(
            grossAreaMm2 = Ag,
            memberLengthMm = unsupportedLength * 1000.0,
            mainBars = reinforcementResult.numberOfBars,
            mainBarDiameterMm = reinforcementResult.barDiameter,
            tieCount = ColumnSteelTakeoff.tieCount(unsupportedLength * 1000.0, reinforcementResult.tiesSpacing),
            tiePerimeterMm = ColumnSteelTakeoff.tiePerimeterMm(
                widthMm = when (columnType) {
                    is ColumnType.Rectangular -> columnType.width
                    is ColumnType.Circular -> columnType.diameter
                    else -> sqrt(Ag)
                },
                depthMm = when (columnType) {
                    is ColumnType.Rectangular -> columnType.depth
                    is ColumnType.Circular -> columnType.diameter
                    else -> sqrt(Ag)
                },
                coverMm = clearCover,
                circular = columnType is ColumnType.Circular
            ),
            tieDiameterMm = reinforcementResult.tiesDiameter,
            inventorySteelKg = inventoryAnalysis?.totalWeight
        )
        val steelWeightPerMeter = takeoff.steelKgPerM
        val concreteVolumePerMeter = takeoff.concreteM3PerM

        // The confined zone of a special moment frame column, from ACI 318M-14 18.7.5 - lo at each end, the tie
        // spacing inside it and beyond it, and the ties it carries. Absent when the column is not a seismic one.
        val seismicZone = if (isSeismicZone) {
            val (zb, zh) = getColumnDimensions(columnType)
            val lo = confinementLengthMm(maxOf(zb, zh), unsupportedLength * 1000.0)
            val sIn = confinementSpacingMm(minOf(zb, zh), reinforcementResult.barDiameter)
            val sOut = beyondZoneSpacingMm(reinforcementResult.barDiameter)
            SeismicConfinementZone(
                lengthMm = lo,
                spacingInZoneMm = sIn,
                tiesInZone = kotlin.math.ceil(lo / sIn).toInt(),
                spacingOutsideMm = sOut,
                reference = "ACI 318M 18.7.5.1, 18.7.5.3, 18.7.5.5"
            )
        } else null

        return AdvancedColumnResult(
            columnType = columnType,
            axialCapacity = axialCapacity,
            momentCapacityX = momentCapacityX,
            momentCapacityY = momentCapacityY,
            slendernessRatio = slendernessRatio,
            isSlender = !short,
            effectiveLength = KLu * 1000.0, // mm
            reinforcementResult = reinforcementResult,
            longitudinalSteelCheck = steelRatioCheck(Ag, reinforcementResult.astProvided, isSeismicZone),
            inventoryAnalysis = inventoryAnalysis,
            biaxialCheck = biaxialCheck,
            punchingCheck = punchingCheck,
            warnings = warnings,
            codeNotes = codeNotes,
            steelWeightPerMeter = steelWeightPerMeter,
            steelKg = takeoff.steelKg,
            concreteM3 = takeoff.concreteVolumeM3,
            concreteVolumePerMeter = concreteVolumePerMeter,
            // A short column has no second-order ratio to report: the magnifiers above are 1.0 and a row saying "1.00,
            // not above 1.4" would be noise. A slender column reports the ratio it actually designed with.
            secondOrderDelta = if (short) null else secondOrderDelta,
            secondOrderOk = secondOrderOk,
            secondOrderStable = secondOrderStable,
            designMomentX = if (short) null else MxDesign,
            designMomentY = if (short) null else MyDesign,
            // The input that produced the magnifiers and both critical loads they were formed from, so the page and the
            // report can print which beta_dns and which axis gave the delta.
            betaDnsUsed = betaDns,
            criticalLoadXKn = axisX.criticalLoadKn,
            criticalLoadYKn = axisY.criticalLoadKn,
            seismicConfinementZone = seismicZone,
            // ACI 318M-14 Chapter 18: the special-moment-frame column limits. The rows are verdicts and they are always
            // there - a member not declared part of a special moment frame gets one row saying the chapter does not
            // govern it, because a chapter that was never checked must not read as one that passed.
            chapter18Checks = com.civileg.app.domain.calculations.column.Chapter18ColumnLimits.checks(
                // ACI 318M-14, printed as the code name only: no edition year reaches the card.
                codeName = "ACI 318",
                inSpecialMomentFrame = isSeismicZone,
                minimumDimensionMm =
                    com.civileg.app.domain.calculations.column.Chapter18ColumnLimits.minimumDimensionOf(columnType),
                perpendicularDimensionMm =
                    com.civileg.app.domain.calculations.column.Chapter18ColumnLimits.perpendicularDimensionOf(columnType),
                providedSteelMm2 = reinforcementResult.astProvided,
                grossAreaMm2 = columnType.getGrossArea()
            )
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    // SLENDERNESS ANALYSIS  (ACI 318-22.4)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Calculate effective length factor k from end conditions.
     *
     * A nonsway member takes k = 1.0, which ACI 318M-14 6.6.4.4.3 permits and whose commentary recommends for a braced
     * member. A sway member takes the alignment chart's value, floored at 1.0 as the same clause requires.
     *
     * THE END-CONDITION NUMBERS THIS READS ARE THE APP'S, NOT THE CODE'S. ACI 318M-14 tabulates no effective length
     * factor by end condition and combines none: 6.6.4.4.3 says k "shall be calculated using Ec in accordance with
     * 19.2.2 and I in accordance with 6.6.3.1.1", and R6.6.4.4.3 points at the Jackson and Moreland Alignment Charts
     * (Fig. R6.2.5), whose inputs are the end stiffness ratios at the joints and whose output is one k for the member.
     * EndCondition's 0.65 / 0.8 / 1.0 / 2.0 stand in for the frame analysis this page does not run; the number this
     * function returns is a reading of that table, and the card says so.
     * Returns the k factor and whether the frame is considered sway.
     */
    fun calculateEffectiveLengthFactor(endConditions: ColumnEndConditions): Pair<Double, Boolean> {
        val kTop = endConditions.topCondition.effectiveLengthFactor
        val kBottom = endConditions.bottomCondition.effectiveLengthFactor

        // Use the average of top and bottom, or the more critical value
        // For braced (non-sway) frames: 0.5 ≤ K ≤ 1.0
        // For unbraced (sway) frames: 1.0 ≤ K ≤ ∞
        val kAvg = (kTop + kBottom) / 2.0

        // Sway determination: if both ends are fixed or partially fixed → non-sway
        val isSway = when {
            endConditions.topCondition == EndCondition.PINNED ||
            endConditions.topCondition == EndCondition.ROLLER ||
            endConditions.topCondition == EndCondition.FREE -> true
            endConditions.bottomCondition == EndCondition.PINNED ||
            endConditions.bottomCondition == EndCondition.ROLLER -> true
            else -> false
        }

        // ACI 318M-14 6.6.4.4.3: for nonsway members k shall be permitted to be taken as 1.0, and for sway members k
        // shall be at least 1.0. The commentary to that clause recommends 1.0 for a braced member, and adds that a lower
        // value has to come from a frame analysis with Ec per 19.2.2 and I per 6.6.3.1.1 - an analysis this page does
        // not run, so 1.0 is both the value the clause permits and the only one this page can support. A sway member
        // keeps the chart, because there 1.0 is the floor and not the answer, and it is the one case the columns page
        // cannot form for itself.
        //
        // The sway value is the LARGER of the two end factors, not their average. ACI tabulates no factor by end
        // condition: R6.6.4.4.3 names the Jackson and Moreland Alignment Charts (Fig. R6.2.5), whose two inputs are the
        // end stiffness ratios at the joints and whose output is one k for the member. In the sway chart k cannot fall
        // below 1.0, so an end factor that stands for a braced reading - FIXED is 0.65 - is not a sway-side number at
        // all, and averaging it with a free end's 2.0 gives 1.325, which no chart reading produces. The larger factor,
        // floored at 1.0, reproduces the chart's sway readings at both ends of the range: 2.0 at free/fixed and 1.0 at
        // fixed/fixed. It is also what EcpColumnRules and SBCAdvancedColumn do, so one column no longer gets two
        // different k on the strength of which code the page happens to be on.
        val kEffective = if (isSway) {
            max(1.0, max(kTop, kBottom))
        } else {
            1.0
        }

        return Pair(kEffective, isSway)
    }

    /**
     * Calculate slenderness ratio λ = K × Lu / r
     * ACI 318-22.4.1
     *
     * @param K effective length factor
     * @param unsupportedLength unsupported length (m)
     * @param r radius of gyration (mm)
     * @return slenderness ratio (dimensionless)
     */
    fun calculateSlendernessRatio(K: Double, unsupportedLength: Double, r: Double): Double {
        val Lu_mm = unsupportedLength * 1000.0
        return K * Lu_mm / r
    }

    /**
     * Check if the column is short per ACI 22.4.2.1
     * λ ≤ 22 for tied columns, λ ≤ 28 for spiral columns
     */
    fun isShortColumn(slendernessRatio: Double, isSpiral: Boolean): Boolean {
        val limit = if (isSpiral) NS_LIMIT_SPIRAL else NS_LIMIT
        return slendernessRatio <= limit
    }

    /**
     * Calculate non-sway moment magnification factor δns
     * ACI 22.4.2.1: δns = Cm / (1 - Pu / (0.75 × Pc))
     *
     * Cm is taken as 1.0 (conservative for transverse loads or unknown M1/M2 ratio).
     * βdns defaults to 0.6 (typical sustained load ratio).
     */
    fun calculateMomentMagnification(Pu: Double, M: Double, Pc: Double, Cm: Double = 1.0): Double {
        if (M < 0.01 || Pc <= 0.0) return 1.0
        val ratio = Pu * 1000.0 / (0.75 * Pc) // Pu in N, Pc in N
        if (ratio >= 1.0) return 10.0 // Cap to indicate failure
        return (Cm / (1.0 - ratio)).coerceIn(1.0, 10.0)
    }

    /**
     * Calculate sway moment magnification factor δs
     * ACI 22.4.4: δs = 1 / (1 - ΣPu / (0.75 × ΣPc))
     *
     * For a single column: δs = 1 / (1 - Pu / (0.75 × Pc))
     */
    fun calculateSwayMomentMagnification(Pu: Double, Pc: Double): Double {
        val ratio = Pu * 1000.0 / (0.75 * Pc)
        if (ratio >= 1.0) return 10.0
        return (1.0 / (1.0 - ratio)).coerceIn(1.0, 10.0)
    }



    // ═══════════════════════════════════════════════════════════════════
    // INTERACTION DIAGRAM  (ACI 318 Chapter 10)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Generate a P-M interaction diagram with at least 20 points.
     * Returns list of (φPn in kN, φMn in kN·m) pairs from pure compression to pure tension.
     *
     * For rectangular columns: uses Whitney stress block with strain compatibility.
     * For circular columns: uses equivalent rectangular approximation.
     */
    fun generateInteractionDiagram(
        columnType: ColumnType,
        fcu: Double,
        fy: Double,
        reinforcementArea: Double,
        isSpiral: Boolean = false,
        clearCover: Double = CLEAR_COVER,
        /**
         * The bar the section is drawn with, mm. The steel acts at the centroid of the bar, so the diagram's depth to
         * the steel and every bar position below are measured to cover + tie + half a bar, not to the face the tie
         * holds the bar against. [ACIColumn] already places the steel at the centroid with the bar it is sizing
         * (ACIColumn.kt:507), so the two doors of this code agree again.
         */
        barDiameterMm: Double = DEFAULT_BAR_MM
    ): List<Pair<Double, Double>> {
        val fcPrime = 0.8 * fcu
        val (b, h) = getColumnDimensions(columnType)
        val Ag = columnType.getGrossArea()
        val As = reinforcementArea.coerceAtMost(Ag * 0.08)

        return when (columnType) {
            is ColumnType.Rectangular, is ColumnType.LShaped, is ColumnType.TShaped, is ColumnType.Composite, is ColumnType.Tubular -> {
                generateRectangularInteractionDiagram(b, h, fcPrime, fy, As, isSpiral, clearCover, barDiameterMm)
            }
            is ColumnType.Circular -> {
                generateCircularInteractionDiagram(columnType.diameter, fcPrime, fy, As, isSpiral, clearCover, barDiameterMm)
            }
        }
    }

    /**
     * Generate interaction diagram for rectangular columns using strain compatibility
     * and Whitney stress block per ACI 318 Chapter 10.
     */
    private fun generateRectangularInteractionDiagram(
        b: Double, h: Double,
        fcPrime: Double, fy: Double,
        As: Double, isSpiral: Boolean,
        clearCover: Double,
        barDiameterMm: Double
    ): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        val beta1 = getBeta1(fcPrime)
        val dPrime = clearCover + TIE_BAR_EXTRA + barDiameterMm / 2.0
        val d = h - dPrime
        val epsilonY = fy / ES

        // Bar positions: distribute around perimeter
        // 4 corners + side bars
        val numBars = max(4, (As / (PI * 16.0 * 16.0 / 4)).toInt().coerceIn(4, 16))
        val barArea = As / numBars
        val barPositions = getRectangularBarPositions(b, h, numBars, clearCover, TIE_BAR_EXTRA, barDiameterMm)

        // Balanced neutral axis depth
        val cBalanced = d * EPSILON_CU / (EPSILON_CU + epsilonY)

        // Generate 24 points from pure compression to pure tension
        val cValues = mutableListOf<Double>()

        // Pure compression region (c > h): 4 points
        cValues.add(3.0 * h)
        cValues.add(2.0 * h)
        cValues.add(1.5 * h)
        cValues.add(1.2 * h)

        // Near balanced: 3 points
        cValues.add(cBalanced * 1.5)
        cValues.add(cBalanced * 1.1)
        cValues.add(cBalanced)

        // Transition zone (cBalanced to tension-controlled): 8 points
        val cTc = d * EPSILON_CU / (EPSILON_CU + EPSILON_T_MIN) // tension-controlled NA depth
        for (i in 8 downTo 1) {
            cValues.add(cBalanced - (cBalanced - cTc) * i / 8.0)
        }

        // Tension-controlled region: 6 points
        for (i in 1..6) {
            val cVal = cTc * (1.0 - i / 7.0)
            if (cVal > 5.0) cValues.add(cVal)
        }

        // Near pure tension: 3 points
        cValues.add(15.0)
        cValues.add(10.0)
        cValues.add(5.0)

        for (c in cValues) {
            val (phiPn, phiMn) = calculateRectangularInteractionPoint(
                b, h, fcPrime, fy, beta1, barPositions, barArea, c, d, isSpiral
            )
            points.add(Pair(phiPn, phiMn))
        }

        // Pure tension point
        val phiT = if (isSpiral) PHI_SPIRAL else PHI_TIED
        val pureTensionPn = -As * fy / 1000.0 * PHI_FLEXURE
        points.add(Pair(pureTensionPn, 0.0))

        return points
    }

    /**
     * Generate interaction diagram for circular columns using equivalent rectangular approximation.
     */
    private fun generateCircularInteractionDiagram(
        diameter: Double,
        fcPrime: Double, fy: Double,
        As: Double, isSpiral: Boolean,
        clearCover: Double,
        barDiameterMm: Double
    ): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        val R = diameter / 2.0
        val beta1 = getBeta1(fcPrime)
        val d = diameter - (clearCover + TIE_BAR_EXTRA + barDiameterMm / 2.0)
        val epsilonY = fy / ES

        // Bar positions: equally spaced around the circumference
        val numBars = max(6, (As / (PI * 16.0 * 16.0 / 4)).toInt().coerceIn(6, 16))
        val barArea = As / numBars
        val barPositions = getCircularBarPositions(diameter, numBars, clearCover, TIE_BAR_EXTRA, barDiameterMm)

        val cBalanced = d * EPSILON_CU / (EPSILON_CU + epsilonY)
        val cTc = d * EPSILON_CU / (EPSILON_CU + EPSILON_T_MIN)

        val cValues = mutableListOf<Double>()
        cValues.add(3.0 * diameter)
        cValues.add(2.0 * diameter)
        cValues.add(1.5 * diameter)
        cValues.add(1.2 * diameter)
        cValues.add(cBalanced * 1.5)
        cValues.add(cBalanced * 1.1)
        cValues.add(cBalanced)

        for (i in 8 downTo 1) {
            cValues.add(cBalanced - (cBalanced - cTc) * i / 8.0)
        }
        for (i in 1..6) {
            val cVal = cTc * (1.0 - i / 7.0)
            if (cVal > 5.0) cValues.add(cVal)
        }
        cValues.add(15.0)
        cValues.add(10.0)
        cValues.add(5.0)

        for (c in cValues) {
            val (phiPn, phiMn) = calculateCircularInteractionPoint(
                diameter, R, fcPrime, fy, beta1, barPositions, barArea, c, d, isSpiral
            )
            points.add(Pair(phiPn, phiMn))
        }

        val pureTensionPn = -As * fy / 1000.0 * PHI_FLEXURE
        points.add(Pair(pureTensionPn, 0.0))

        return points
    }

    /**
     * Calculate a single point on the rectangular interaction diagram.
     * Uses Whitney stress block and strain compatibility per ACI 318.
     *
     * @param c neutral axis depth from extreme compression fiber (mm)
     * @return Pair(φPn in kN, φMn in kN·m)
     */
    private fun calculateRectangularInteractionPoint(
        b: Double, h: Double,
        fcPrime: Double, fy: Double,
        beta1: Double,
        barPositions: List<Pair<Double, Double>>,
        barArea: Double,
        c: Double, d: Double,
        isSpiral: Boolean
    ): Pair<Double, Double> {
        val a = min(beta1 * c, h) // Depth of stress block, capped at h

        // Concrete compression force: Cc = 0.85 × fc' × a × b
        val Cc = 0.85 * fcPrime * a * b
        // Cc acts at (h/2 - a/2) from centroid
        val yCc = h / 2.0 - a / 2.0

        var totalSteelForce = 0.0 // N (positive = compression)
        var totalMoment = 0.0     // N·mm (positive)

        // Find extreme tension bar strain for φ calculation
        var minTensionStrain = Double.MAX_VALUE
        val compressionFaceY = h / 2.0 // y-coordinate of compression face from centroid

        for ((yi, _) in barPositions) {
            // Distance from compression face (positive y is up, compression at top)
            val distFromCompression = compressionFaceY - yi

            // Strain at this bar: εs = εcu × (c - dist) / c
            val epsilonS = EPSILON_CU * (c - distFromCompression) / max(c, 1.0)

            // Track most extreme tension strain (most negative εs)
            if (epsilonS < minTensionStrain) {
                minTensionStrain = epsilonS
            }

            // Steel stress (capped at ±fy)
            val fs = (ES * epsilonS).coerceIn(-fy, fy)

            val barForce = barArea * fs // N, positive = compression
            totalSteelForce += barForce
            totalMoment += barForce * yi // Moment about centroid
        }

        // Pn = Cc + ΣFs (compression positive)
        val Pn = Cc + totalSteelForce

        // Mn = Cc × (h/2 - a/2) + Σ(Fs × yi) about centroid
        val Mn = Cc * yCc + totalMoment

        // φ factor based on net tensile strain
        val phi = getPhiFactor(minTensionStrain, isSpiral)

        // For high compression (c > h), limit concrete force to 0.85 × fc' × Ag
        val PnCapped = if (a >= h) {
            val steelContribution = totalSteelForce
            val concreteMax = 0.85 * fcPrime * b * h
            concreteMax + steelContribution
        } else {
            Pn
        }

        return Pair(phi * PnCapped / 1000.0, phi * abs(Mn) / 1e6)
    }

    /**
     * Calculate a single point on the circular interaction diagram.
     * Uses circular segment area for compression zone.
     */
    private fun calculateCircularInteractionPoint(
        diameter: Double, R: Double,
        fcPrime: Double, fy: Double,
        beta1: Double,
        barPositions: List<Pair<Double, Double>>,
        barArea: Double,
        c: Double, d: Double,
        isSpiral: Boolean
    ): Pair<Double, Double> {
        val a = min(beta1 * c, diameter)

        // Compression zone is a circular segment of depth a from the compression face
        // Use the equivalent rectangular approximation: Cc = 0.85 × fc' × Ac_eff
        // where Ac_eff ≈ a × 0.8 × diameter (approximate width of compression zone)
        val effectiveWidth = if (a <= R) {
            // Partial compression zone - use circular segment area
            val cosTheta = (R - a) / R
            val theta = 2.0 * acos(cosTheta.coerceIn(-1.0, 1.0))
            val segmentArea = R * R * (theta - sin(theta)) / 2.0
            // Centroid of segment from compression face
            val segmentCentroid = if (theta > 0.01) {
                R * R * R * sin(theta).pow(3) / (3.0 * segmentArea) - (R - a)
            } else {
                a / 2.0
            }
            // Effective force
            val Cc = 0.85 * fcPrime * segmentArea
            val yCc = R - a + segmentCentroid - R // from centroid (centroid at center)

            var totalSteelForce = 0.0
            var totalMoment = 0.0
            var minTensionStrain = Double.MAX_VALUE

            for ((yi, _) in barPositions) {
                val distFromCompression = R - yi // R is compression face y from centroid
                val epsilonS = EPSILON_CU * (c - distFromCompression) / max(c, 1.0)
                if (epsilonS < minTensionStrain) minTensionStrain = epsilonS

                val fs = (ES * epsilonS).coerceIn(-fy, fy)
                totalSteelForce += barArea * fs
                totalMoment += barArea * fs * yi
            }

            val Pn = Cc + totalSteelForce
            val Mn = Cc * yCc + totalMoment
            val phi = getPhiFactor(minTensionStrain, isSpiral)
            return Pair(phi * Pn / 1000.0, phi * abs(Mn) / 1e6)
        } else {
            // Full section in compression
            val Ag = PI * R * R
            val Cc = 0.85 * fcPrime * Ag

            var totalSteelForce = 0.0
            for ((yi, _) in barPositions) {
                val epsilonS = EPSILON_CU * (c - (R - yi)) / max(c, 1.0)
                val fs = (ES * epsilonS).coerceIn(-fy, fy)
                totalSteelForce += barArea * fs
            }

            val Pn = Cc + totalSteelForce
            val phi = if (isSpiral) PHI_SPIRAL else PHI_TIED
            return Pair(phi * Pn / 1000.0, 0.0)
        }
    }




    // ═══════════════════════════════════════════════════════════════════
    // SPIRAL COLUMN DESIGN  (ACI 318 25.7.6)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Design spiral reinforcement per ACI 25.7.6.
     *
     * Required volumetric ratio:
     *   ρs ≥ 0.45 × (Ag/Ac - 1) × (fc'/fyh)
     *
     * Pitch limits: 25mm ≤ s ≤ 75mm
     * Clear spacing between spirals ≥ 25mm (ACI 25.7.6.1)
     *
     * @return Triple(pitch_mm, spiralDiameter_mm, rhoS)
     */
    fun designSpiralReinforcement(
        fcPrime: Double, fy: Double,
        columnType: ColumnType,
        Ag: Double,
        clearCover: Double = CLEAR_COVER
    ): Triple<Double, Double, Double> {
        // Core dimensions
        val (coreWidth, coreDepth) = when (columnType) {
            is ColumnType.Rectangular -> {
                // For rectangular columns with spiral: use inscribed circle
                val Ds = min(columnType.width, columnType.depth) - 2.0 * clearCover
                Pair(Ds, Ds)
            }
            is ColumnType.Circular -> {
                val Ds = columnType.diameter - 2.0 * clearCover
                Pair(Ds, Ds)
            }
            else -> {
                // For other types, use equivalent circle
                val Ds = sqrt(4.0 * Ag / PI) - 2.0 * clearCover
                Pair(Ds, Ds)
            }
        }

        val Ds = coreWidth // spiral diameter (mm)
        val Ac = PI * Ds * Ds / 4.0 // Core area

        // Required volumetric spiral reinforcement ratio (ACI 25.7.6.1)
        val rhoSRequired = 0.45 * (Ag / Ac - 1.0) * (fcPrime / fy)

        // Try standard spiral diameters (8mm to 12mm typical)
        val spiralDiameters = listOf(8.0, 10.0, 12.0)
        var bestPitch = 75.0
        var bestDia = 10.0
        var bestRhoS = 0.0

        for (spiralDia in spiralDiameters) {
            val asSpiral = PI * spiralDia * spiralDia / 4.0

            // ρs = 4 × Aspiral / (Ds × s)  →  s = 4 × Aspiral / (Ds × ρs)
            val pitchForRequired = 4.0 * asSpiral / (Ds * rhoSRequired)

            // Check pitch limits
            val pitch = pitchForRequired.coerceIn(25.0, 75.0)

            // Check clear spacing: s - dspiral ≥ 25mm
            val clearSpacing = pitch - spiralDia
            if (clearSpacing >= 25.0 || pitch == 25.0) {
                // Calculate actual ρs with this pitch
                val rhoSActual = 4.0 * asSpiral / (Ds * pitch)
                if (rhoSActual >= rhoSRequired) {
                    bestPitch = pitch
                    bestDia = spiralDia
                    bestRhoS = rhoSActual
                    break // Accept first valid solution
                }
            }
        }

        // If no solution found with clear spacing requirement, relax and use minimum pitch
        if (bestRhoS < rhoSRequired) {
            val spiralDia = 12.0
            val asSpiral = PI * spiralDia * spiralDia / 4.0
            bestPitch = (4.0 * asSpiral / (Ds * rhoSRequired)).coerceIn(25.0, 75.0)
            bestDia = spiralDia
            bestRhoS = 4.0 * asSpiral / (Ds * bestPitch)
        }

        return Triple(bestPitch, bestDia, bestRhoS)
    }

    // ═══════════════════════════════════════════════════════════════════
    // SHORT COLUMN DESIGN
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Design a short column without P-Delta effects.
     * Uses simplified interaction approach per ACI 318 Chapter 10.
     *
     * For Pu/(φAg) > 0.1×fc': compression controls, use axial formula.
     * For Pu/(φAg) ≤ 0.1×fc': use interaction diagram or approximate formula.
     */

    // ═══════════════════════════════════════════════════════════════════
    // PUNCHING SHEAR  (ACI 318-22.6)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Check punching shear for flat slab columns per ACI 22.6.
     *
     * vc is the least of the three rows of Table 22.6.5.2, and the minimum is taken for every column position:
     *   (a) 0.33 λ √fc'
     *   (b) 0.17 (1 + 2/β) λ √fc'
     *   (c) 0.083 (2 + αs d/bo) λ √fc'
     * The position changes αs (22.6.5.3), not the expressions: an edge or corner column enters the same three rows
     * with its own αs and its own critical perimeter.
     *
     * φ = 0.75 for shear (ACI 21.2.1)
     * Shear head design when vc is exceeded.
     *
     * @param slabDepth effective slab depth d (mm)
     */
    fun checkPunchingShear(
        columnType: ColumnType,
        Pu: Double,        // kN - column axial load (transfer from slab)
        fcPrime: Double,   // MPa
        slabDepth: Double?, // mm - the slab's thickness, null when the page did not collect one
        clearCover: Double,
        hasCap: Boolean,
        columnPlacement: ColumnPlacement,
        warnings: MutableList<String>,
        codeNotes: MutableList<String>,
        /** The slab's bar diameter, mm, when the page collected one: the half bar the effective depth is short by. */
        slabBarDiameterMm: Double? = null
    ): PunchingCheckResult {
        // No slab entered, no capacity: the check says which input is missing rather than running on 200 mm.
        if (slabDepth == null) {
            return PunchingCheckResult(
                appliedShear = Pu, capacity = 0.0, isSafe = false, hasCap = hasCap, criticalPerimeter = 0.0,
                assessed = false,
                note = "Not evaluated: the slab depth was not entered. The punching check needs the thickness of the " +
                    "slab this column passes through, and this page asks for it; no capacity is computed on a default."
            )
        }
        val d = slabDepth - clearCover - PunchingSlabBar.halfBarMm(slabBarDiameterMm)
        val Pu_N = Pu * 1000.0 // N

        // Critical section perimeter at d/2 from column face
        val (b, h) = getColumnDimensions(columnType)

        // An edge or corner column whose distance to the free edge was not entered has no perimeter to build: the
        // check is reported as not evaluated with the reason, never run on an assumed geometry.
        if (columnPlacement.missingOffset) {
            return PunchingCheckResult(
                appliedShear = Pu, capacity = 0.0, isSafe = false, hasCap = hasCap, criticalPerimeter = 0.0,
                assessed = false,
                note = "Not evaluated: this is an " + columnPlacement.position.name.lowercase() +
                    " column and the clear distance from its face to the free edge was not entered, so the critical perimeter at d/2 cannot be built."
            )
        }
        val (sideA, sideB) = when (columnType) {
            is ColumnType.Rectangular -> b to h
            is ColumnType.Circular -> columnType.diameter to columnType.diameter
            is ColumnType.LShaped -> columnType.legWidth to columnType.legDepth
            is ColumnType.TShaped -> columnType.flangeWidth to (columnType.flangeThickness + columnType.webDepth)
            else -> sqrt(columnType.getGrossArea()).let { it to it }
        }
        val fullBo = when (columnType) {
            is ColumnType.Rectangular -> {
                2.0 * (b + h) + 4.0 * d
            }
            is ColumnType.Circular -> {
                PI * (columnType.diameter + d)
            }
            is ColumnType.LShaped, is ColumnType.TShaped -> {
                // The smallest rectangle enclosing the section, the same perimeter a rectangle of those overall
                // dimensions has. The equivalent square that stood here was the equal-area one, whose perimeter is
                // shorter than the section's own enclosing rectangle and is not what ACI R22.6.5.2 measures.
                2.0 * (sideA + sideB) + 4.0 * d
            }
            else -> {
                // Approximate with equivalent square
                val side = sqrt(columnType.getGrossArea())
                4.0 * (side + d)
            }
        }
        val bo = PunchingPerimeter.truncated(fullBo, sideA, sideB, d, columnPlacement)

        // Applied shear stress
        val vu = Pu_N / (bo * d)

        // β = ratio of long side to short side of critical section (for rectangular columns)
        val beta = when (columnType) {
            is ColumnType.Rectangular -> max(b, h) / min(b, h)
            is ColumnType.Circular -> 1.0
            else -> 1.0
        }

        // BUG FIX: αs factor per ACI 22.6.5.2: 40 interior, 30 edge, 20 corner
        // Previously hardcoded to 30 (edge value) — unsafe for interior columns
        val alphaS = columnPlacement.position.aciAlphaS  // 22.6.5.3: 40 interior, 30 edge, 20 corner

        // The three rows of Table 22.6.5.2. The minimum is taken for every position: alpha_s enters row (c) and
        // never changes which rows are evaluated, so naming these after column positions was the same mistake as
        // the coefficients themselves.
        val vcA = 0.33 * LAMBDA * sqrt(fcPrime)
        val vcB = 0.17 * (1.0 + 2.0 / beta) * LAMBDA * sqrt(fcPrime)
        val vcC = 0.083 * (2.0 + alphaS * d / bo) * LAMBDA * sqrt(fcPrime)

        val vc = minOf(vcA, vcB, vcC)

        // Column cap factor (increases capacity)
        val capFactor = if (hasCap) 1.25 else 1.0

        // Design capacity: φ × vc × bo × d
        val phiVc = PHI_SHEAR * vc * capFactor * bo * d

        val isSafe = Pu_N <= phiVc

        if (!isSafe) {
            warnings.add(String.format("❌ فشل قص الاختراق! vu=%.2f > φvc=%.2f MPa", vu, PHI_SHEAR * vc * capFactor))
            warnings.add("يجب زيادة سمك البلاطة أو إضافة رأس عمود أو حديد قص إضافي (shear studs)")
            codeNotes.add("ACI 22.6.5: Shear head or shear studs required (vc exceeded)")
            codeNotes.add("ACI 22.6.8: Consider shear reinforcement (studs or stirrups)")
        }

        codeNotes.add(String.format("ACI 22.6: Critical perimeter bo=%.0fmm at d/2=%.0fmm", bo, d / 2))
        codeNotes.add(String.format("ACI 22.6.5.2: vc=%.2f MPa (%s column, alpha_s=%.0f), φ=%.2f", vc, columnPlacement.position.name.lowercase(), alphaS, PHI_SHEAR))
        PunchingPerimeter.note(columnPlacement, d)?.let { codeNotes.add(it) }

        return PunchingCheckResult(
            appliedShear = Pu,
            capacity = phiVc / 1000.0, // kN
            isSafe = isSafe,
            hasCap = hasCap,
            criticalPerimeter = bo,
            // The card prints this beside the capacity: the slab thickness the check was formed on, and the cover and
            // half bar the effective depth came from, neither of which a reader could otherwise see.
            note = PunchingPerimeter.note(columnPlacement, d) +
                " Slab depth entered: ${"%.0f".format(slabDepth)} mm; d = slab depth - " +
                "${"%.0f".format(clearCover)} mm cover - " +
                PunchingSlabBar.sentence(slabBarDiameterMm) +
                " The cover taken off the slab depth is the COLUMN's cover: this page collects no cover for the slab, " +
                "and a column's cover is not a slab's. It is stated rather than changed, because a column's cover is " +
                "at least a slab's at every exposure in Table 20.6.1.3.1, so d is short and the capacity is on the " +
                "conservative side of the check it stands in for."
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    // REINFORCEMENT DETAILS  (ACI 25.7.2, 25.2)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Design ties per ACI 25.7.2.
     * Returns Pair(tiesDiameter, tiesSpacing).
     *
     * Tie diameter: ACI 25.7.2.2 - No.3 (10mm) for bars ≤ No.10 (32mm), No.4 (12mm) otherwise
     * Tie spacing: ACI 25.7.2.1 - min(16db, 48dtie, min column dimension, 300mm)
     */
    fun designTies(barDiameter: Double, numBars: Int, b: Double, h: Double): Pair<Double, Double> {
        // Tie diameter per ACI 25.7.2.2
        val tiesDiameter = if (barDiameter <= 32.0) 10.0 else 12.0

        // Tie spacing per ACI 25.7.2.1
        val tiesSpacing = minOf(
            16.0 * barDiameter,     // 16 × longitudinal bar diameter
            48.0 * tiesDiameter,    // 48 × tie bar diameter
            min(b, h),              // least column dimension
            300.0                   // 300 mm maximum
        ).coerceIn(40.0, 300.0)

        // ACI 25.7.2.3: Every corner and alternate bar must be laterally supported
        // Max clear spacing between laterally supported bars: 150mm
        // Additional ties may be needed at splice regions (so/2)

        return Pair(tiesDiameter, tiesSpacing)
    }

    /**
     * Calculate bar positions for rectangular columns.
     * Distributes bars around the perimeter with bars at corners and along faces.
     *
     * @return List of (y, x) positions from centroid in mm
     */
    private fun getRectangularBarPositions(
        b: Double, h: Double,
        numBars: Int,
        cover: Double, tieBar: Double,
        barDiameter: Double
    ): List<Pair<Double, Double>> {
        val positions = mutableListOf<Pair<Double, Double>>()
        // To the centroid of the bar: the tie face plus half a bar. The bars used to sit ON the tie face, so the
        // section was drawn with its steel where the tie ends rather than where the bar's force acts.
        val xMax = b / 2.0 - cover - tieBar - barDiameter / 2.0
        val yMax = h / 2.0 - cover - tieBar - barDiameter / 2.0

        when {
            numBars == 4 -> {
                // 4 corner bars
                positions.add(Pair(yMax, xMax))
                positions.add(Pair(yMax, -xMax))
                positions.add(Pair(-yMax, xMax))
                positions.add(Pair(-yMax, -xMax))
            }
            numBars <= 8 -> {
                // 4 corners + distribute remaining along the longer face
                val sideBars = numBars - 4
                val barsPerLongFace = if (h >= b) ceil(sideBars / 2.0).toInt() else 0
                val barsPerShortFace = sideBars - barsPerLongFace

                // Corners
                positions.add(Pair(yMax, xMax))
                positions.add(Pair(yMax, -xMax))
                positions.add(Pair(-yMax, xMax))
                positions.add(Pair(-yMax, -xMax))

                // Long face bars (top and bottom)
                if (h >= b) {
                    for (i in 1..barsPerLongFace) {
                        val y = yMax - 2.0 * yMax * i / (barsPerLongFace + 1)
                        positions.add(Pair(y, 0.0))
                        positions.add(Pair(-y, 0.0))
                    }
                }

                // Short face bars (left and right)
                for (i in 1..barsPerShortFace) {
                    val x = xMax - 2.0 * xMax * i / (barsPerShortFace + 1)
                    positions.add(Pair(0.0, x))
                    positions.add(Pair(0.0, -x))
                }
            }
            else -> {
                // More than 8 bars: distribute evenly around perimeter
                // Assign bars proportionally to each face
                val perimeter = 2.0 * (b + h)
                val usablePerimeter = 2.0 * (2.0 * xMax + 2.0 * yMax)

                // Distribute: corners first, then sides proportionally
                positions.add(Pair(yMax, xMax))
                positions.add(Pair(yMax, -xMax))
                positions.add(Pair(-yMax, xMax))
                positions.add(Pair(-yMax, -xMax))

                val remaining = numBars - 4
                val longFaceLength = 2.0 * yMax
                val shortFaceLength = 2.0 * xMax
                val totalFaceLength = 2.0 * longFaceLength + 2.0 * shortFaceLength

                // Distribute remaining bars proportionally to face lengths
                var barsAllocated = 0
                val longFaceBars = if (h >= b) {
                    round(remaining * 2.0 * longFaceLength / totalFaceLength).toInt().coerceAtLeast(2)
                } else {
                    round(remaining * 2.0 * shortFaceLength / totalFaceLength).toInt().coerceAtLeast(2)
                }
                barsAllocated += longFaceBars
                val shortFaceBars = remaining - barsAllocated

                // Long face bars (y direction, x = 0)
                val barsPerSide = longFaceBars / 2
                for (i in 1..barsPerSide) {
                    val y = yMax - 2.0 * yMax * i / (barsPerSide + 1)
                    positions.add(Pair(y, 0.0))
                    if (positions.size < numBars) positions.add(Pair(-y, 0.0))
                }

                // Short face bars (x direction, y = 0)
                val barsPerSideShort = max(0, (numBars - positions.size) / 2)
                for (i in 1..barsPerSideShort) {
                    if (positions.size >= numBars) break
                    val x = xMax - 2.0 * xMax * i / (barsPerSideShort + 1)
                    positions.add(Pair(0.0, x))
                    if (positions.size < numBars) positions.add(Pair(0.0, -x))
                }

                // Fill remaining to match numBars
                var fillCount = 0
                while (positions.size < numBars && fillCount < numBars) {
                    fillCount++
                    // Add at varying positions along the faces
                    val idx = (positions.size - 4).coerceAtLeast(0)
                    val frac = (idx + 1).toDouble() / (numBars - 3).coerceAtLeast(1)
                    val y = yMax - 2.0 * yMax * frac
                    val xPos = if (positions.size % 2 == 0) xMax else -xMax
                    positions.add(Pair(y, xPos))
                }
            }
        }

        return positions.take(numBars)
    }

    /**
     * Calculate bar positions for circular columns.
     * Bars equally spaced around a circle of diameter (D - 2×cover - 2×tie).
     *
     * @return List of (y, x) positions from center in mm
     */
    private fun getCircularBarPositions(
        diameter: Double,
        numBars: Int,
        cover: Double,
        tieBar: Double,
        barDiameter: Double
    ): List<Pair<Double, Double>> {
        val positions = mutableListOf<Pair<Double, Double>>()
        // The radius of the bar circle, to the centroid of the bars rather than to the tie face.
        val rBar = diameter / 2.0 - cover - tieBar - barDiameter / 2.0

        for (i in 0 until numBars) {
            val angle = 2.0 * PI * i / numBars
            val x = rBar * cos(angle)
            val y = rBar * sin(angle)
            positions.add(Pair(y, x))
        }

        return positions
    }

    // ═══════════════════════════════════════════════════════════════════
    // CAPACITY CALCULATIONS
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Calculate axial capacity with phi factor.
     * ACI 22.10.2.1: φPn = φ × [0.85×fc'×(Ag - Ast) + fy×Ast]
     */
    fun calculateAxialCapacityWithPhi(
        fcPrime: Double, fy: Double,
        b: Double, h: Double,
        As: Double, Ag: Double,
        isSpiral: Boolean
    ): Double {
        val AsCapped = As.coerceAtMost(Ag * 0.08)
        val concreteCapacity = 0.85 * fcPrime * (Ag - AsCapped)
        val steelCapacity = fy * AsCapped
        val nominalCapacity = concreteCapacity + steelCapacity
        val phi = if (isSpiral) PHI_SPIRAL else PHI_TIED
        val alpha = if (isSpiral) 0.85 else 0.80 // ACI 22.4.2.1 and Table 22.4.2.1
        return phi * alpha * nominalCapacity / 1000.0 // kN
    }

    /**
     * Calculate approximate moment capacity of the column section.
     * Uses the interaction diagram approach at zero axial load (pure flexure).
     */
    private fun calculateMomentCapacity(
        fcPrime: Double, fy: Double,
        b: Double, h: Double,
        As: Double,
        /** The bar the section is drawn with, mm. It was a `d` this function never read. */
        barDiameterMm: Double,
        Ag: Double, isSpiral: Boolean,
        clearCover: Double
    ): Double {
        // Generate interaction diagram and find max moment point
        val diagram = generateInteractionDiagram(
            ColumnType.Rectangular(b, h), fcPrime / 0.8, fy, As, isSpiral, clearCover, barDiameterMm
        )

        // Find maximum moment on the compression side
        var maxMoment = 0.0
        for ((p, m) in diagram) {
            if (m > maxMoment && p >= 0) {
                maxMoment = m
            }
        }

        // Also check tension side
        for ((p, m) in diagram) {
            if (m > maxMoment) {
                maxMoment = m
            }
        }

        return maxMoment
    }

    // ═══════════════════════════════════════════════════════════════════
    // HELPER FUNCTIONS
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Get β1 factor per ACI 22.2.2.4.1.
     * β1 = 0.85 for fc' ≤ 28 MPa
     * β1 decreases by 0.05 for each 7 MPa above 28 MPa
     * Minimum β1 = 0.65
     */
    fun getBeta1(fcPrime: Double): Double {
        return if (fcPrime <= 28.0) {
            BETA_1_DEFAULT
        } else {
            val reduction = 0.05 * (fcPrime - 28.0) / 7.0  // ACI 22.2.2.4.1: continuous linear
            (BETA_1_DEFAULT - reduction).coerceAtLeast(0.65)
        }
    }

    /**
     * Get phi (φ) reduction factor based on net tensile strain.
     * ACI 21.2.2:
     *   εt ≥ 0.005 → φ = 0.9 (tension-controlled)
     *   εt ≤ 0.002 → φ = 0.65 (tied) or 0.75 (spiral) (compression-controlled)
     *   0.002 < εt < 0.005 → linear interpolation
     */
    fun getPhiFactor(epsilonT: Double, isSpiral: Boolean): Double {
        val phiComp = if (isSpiral) PHI_SPIRAL else PHI_TIED

        return when {
            epsilonT >= EPSILON_T_MIN -> PHI_FLEXURE
            epsilonT <= EPSILON_TY -> phiComp
            else -> {
                // Linear interpolation between compression and tension-controlled
                phiComp + (PHI_FLEXURE - phiComp) * (epsilonT - EPSILON_TY) / (EPSILON_T_MIN - EPSILON_TY)
            }
        }
    }

    /**
     * Extract column dimensions (b, h) from ColumnType.
     * Returns width and depth in mm.
     */
    private fun getColumnDimensions(columnType: ColumnType): Pair<Double, Double> {
        return when (columnType) {
            is ColumnType.Rectangular -> Pair(columnType.width, columnType.depth)
            is ColumnType.Circular -> {
                // Equivalent square: b = 0.8D for interaction calculations
                Pair(0.8 * columnType.diameter, columnType.diameter)
            }
            // The section's own enclosing rectangle, not the square of side sqrt(Ag). A T's flange and an L's legs are
            // what a punching perimeter and a bending check measure, and the equal-area square is a different section:
            // on a 700 x 250 T with a 350 x 400 web it is 561 x 561 mm where the section is 700 x 650, so the critical
            // perimeter at d/2 was formed on a shape nobody designed. ACI 318 R22.6.5.2 and ECP 203 4-2-2-3 both take
            // the smallest rectangle enclosing the section for that perimeter, which is the overall width by the overall
            // depth - the same rectangle for a T and for an L.
            is ColumnType.LShaped -> Pair(columnType.legWidth, columnType.legDepth)
            is ColumnType.TShaped -> Pair(columnType.flangeWidth, columnType.flangeThickness + columnType.webDepth)
            is ColumnType.Composite -> {
                Pair(columnType.concreteWidth, columnType.concreteDepth)
            }
            is ColumnType.Tubular -> {
                Pair(columnType.outerDiameter, columnType.outerDiameter)
            }
        }
    }

    /**
     * Get radius of gyration r for the column section.
     * ACI 22.4.1.2: r = 0.3 × min dimension (rectangular), 0.25 × D (circular)
     */
    private fun getRadiusOfGyration(columnType: ColumnType, aboutX: Boolean): Double {
        return when (columnType) {
            // ACI 318 6.2.5.1(a) gives 0.30 h for a rectangle and 6.2.5.1(b) 0.25 D for a circle; every other shape
            // falls to 6.2.5.1(c), r = sqrt(Ig/Ag). A T and an L had 0.3 times their smallest dimension, which is
            // neither: on the 400 x 600 L it was 90 mm where the section's own rx is 171.9 and ry is 107.0.
            is ColumnType.LShaped -> {
                val g = ColumnSectionGeometry.ell(columnType.legWidth, columnType.legDepth, columnType.thickness)
                if (aboutX) g.rxMm else g.ryMm
            }
            is ColumnType.TShaped -> {
                val g = ColumnSectionGeometry.tee(
                    columnType.flangeWidth, columnType.flangeThickness, columnType.webWidth, columnType.webDepth
                )
                if (aboutX) g.rxMm else g.ryMm
            }
            is ColumnType.Rectangular -> {
                // Unchanged. The slenderness step above does not reach this: it passes b and h to
                // calculateSlendernessEffect, which forms 0.30h for the axis it is given. Applying sqrt(Ig/Ag) here
                // would answer 0.289h and quietly change every rectangular column in the app.
                0.3 * min(columnType.width, columnType.depth)
            }
            is ColumnType.Circular -> {
                // 6.2.5.1(b), and unchanged by the switch: sqrt(Ig/Ag) for a circle is exactly 0.25 D, so the general
                // rule would produce the same number and there is nothing here to "fix".
                0.25 * columnType.diameter
            }
            is ColumnType.Composite -> {
                0.3 * min(columnType.concreteWidth, columnType.concreteDepth)
            }
            is ColumnType.Tubular -> {
                0.25 * columnType.outerDiameter
            }
        }
    }

    /**
     * Get gross moment of inertia Ig for the column section (mm⁴).
     */
    private fun getGrossMomentOfInertia(columnType: ColumnType, aboutX: Boolean): Double {
        return when (columnType) {
            // The section's own second moment, about the axis of bending, from the one place in the app that computes
            // it for a T or an L: ColumnSectionGeometry, composite parts plus the parallel-axis term. ACI 318 gives no
            // closed form for these shapes - 6.6.4.4.4(a) asks for Ig about the axis of bending and leaves Ig to the
            // geometry - so the value is derived, and it is derived once.
            is ColumnType.LShaped -> {
                val g = ColumnSectionGeometry.ell(columnType.legWidth, columnType.legDepth, columnType.thickness)
                if (aboutX) g.ixMm4 else g.iyMm4
            }
            is ColumnType.TShaped -> {
                val g = ColumnSectionGeometry.tee(
                    columnType.flangeWidth, columnType.flangeThickness, columnType.webWidth, columnType.webDepth
                )
                if (aboutX) g.ixMm4 else g.iyMm4
            }
            is ColumnType.Rectangular -> {
                // The value this returned before was width x depth^3 / 12, the about-x one; the two axes now differ
                // here as they do everywhere else, which changes nothing today because only the branch above calls it.
                if (aboutX) columnType.width * columnType.depth.pow(3) / 12.0
                else columnType.depth * columnType.width.pow(3) / 12.0
            }
            is ColumnType.Circular -> {
                PI * columnType.diameter.pow(4) / 64.0
            }
            is ColumnType.Composite -> {
                if (aboutX) columnType.concreteWidth * columnType.concreteDepth.pow(3) / 12.0
                else columnType.concreteDepth * columnType.concreteWidth.pow(3) / 12.0
            }
            is ColumnType.Tubular -> {
                PI * (columnType.outerDiameter.pow(4) - columnType.innerDiameter.pow(4)) / 64.0
            }
        }
    }


    // ═══════════════════════════════════════════════════════════════════
    // INTERFACE IMPLEMENTATIONS (delegate to base ACIColumn)
    // ═══════════════════════════════════════════════════════════════════

    override fun calculateAxialCapacity(
        fcu: Double, fy: Double,
        width: Double, depth: Double,
        reinforcementArea: Double,
        loadCombination: LoadCombination,
        /**
         * ACI 318 and SBC 304 have no per-position table for the maximum longitudinal steel: 10.6.1.1 and 10.6.1.1 give a
         * flat 0.08 Ag (0.06 Ag in a special moment frame column). The argument is on the interface so that every caller
         * has to say where the column sits; on this path it changes nothing, and that is the record of why it is here.
         */
        position: com.civileg.app.domain.calculations.ColumnPosition
    ): Double {
        // Passed through rather than dropped: this delegate used to forward without a position, so an interface-typed
        // caller never had to say where the column sits.
        return baseDesign.calculateAxialCapacity(fcu, fy, width, depth, reinforcementArea, loadCombination, position)
    }

    override fun calculateReinforcement(
        fcu: Double, fy: Double,
        width: Double, depth: Double,
        axialLoad: Double, momentX: Double, momentY: Double,
        loadCombination: LoadCombination
    ): ReinforcementResult {
        return baseDesign.calculateReinforcement(fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination)
    }

    override fun getMinReinforcementRatio(): Double = 0.01   // ACI 10.6.1.1: 1%
    override fun getMaxReinforcementRatio(): Double = 0.08   // ACI 10.6.1.1: 8%
    override fun getMinSpacing(): Double = 40.0               // ACI 25.2
    override fun getMaxSpacing(): Double = 300.0              // ACI 25.7.2.1
    /**
     * The interface's default, not the cover this design used. The cover is resolved inside [designAdvancedColumn] from
     * the exposure the page passes, through Table 20.6.1.3.1, and it lives in that call - this class holds no state
     * between calls, so there is no design cover to answer here. A caller that needs the cover a design was sized on
     * reads it from the result, not from this. No caller reads this today; it says what it is so the first one that does
     * cannot mistake 40 mm for a column the table covered at 50 or 75.
     */
    override fun getMinCover(): Double = CLEAR_COVER

    /**
     * Table 20.6.1.3.1's cover for the exposure the page entered, in the rows a column reads. An interior column takes
     * the not-exposed row, an exposed or ground-contact one the Dia 18 through Dia 50 row, and one cast against ground
     * the 75 mm row.
     */
    private fun coverFor(exposure: SurfaceExposure): Double = when (exposure) {
        SurfaceExposure.INTERIOR -> 40.0
        SurfaceExposure.EXPOSED_TO_WEATHER, SurfaceExposure.IN_CONTACT_WITH_GROUND -> 50.0
        SurfaceExposure.CAST_AGAINST_GROUND -> 75.0
    }

    /** The row the cover was read from, in the table's own words, for the note on the design. */
    private fun coverRow(exposure: SurfaceExposure): String = when (exposure) {
        SurfaceExposure.INTERIOR ->
            "not exposed to weather or in contact with ground, beams, columns, pedestals and tension ties, " +
                "primary reinforcement, stirrups, ties, spirals and hoops"
        SurfaceExposure.EXPOSED_TO_WEATHER, SurfaceExposure.IN_CONTACT_WITH_GROUND ->
            "exposed to weather or in contact with ground, Dia 18 through Dia 50 bars"
        SurfaceExposure.CAST_AGAINST_GROUND ->
            "cast against and permanently in contact with ground, all members, all reinforcement"
    }
}