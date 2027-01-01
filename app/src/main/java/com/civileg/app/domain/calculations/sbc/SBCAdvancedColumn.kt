package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.column.ColumnSectionArea
import com.civileg.app.domain.calculations.utils.ColumnSteelTakeoff
import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.column.PunchingSlabBar
import com.civileg.app.domain.calculations.column.SecondOrderLimit
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.PunchingPerimeter
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

/**
 * تصميم متقدم للأعمدة حسب الكود السعودي SBC 304
 * SBC 304-CR-2018 يتبع ACI 318-14 مع تعديلات سعودية محددة
 *
 * يشمل:
 * - تحقيق النحافة (Slenderness) بمعاملات K معدلة للبناء السعودي
 * - متطلبات الأعمدة الزلزالية (SBC 304 الباب 18)
 * - منحنى التفاعل (P-M Interaction Diagram)
 * - الانحناء الثنائي المحور (Biaxial Bending)
 * - الاعتبارات البيئية (غطاء السطح المعرض للجو، أسياخ 18 إلى 50 مم)
 * - فحص القص الاختراقي (Punching Shear)
 */
class SBCAdvancedColumn : ColumnDesign {

    private val baseDesign = SBCColumn()

    companion object {
        /**
         * SBC 304 18.7.5.3: the tie spacing in the confined length, s not over the least of a quarter of the
         * minimum column dimension, six times the smallest longitudinal bar, and so taken at its 100 mm floor (hx is
         * not an input, and 18.7.5.2(b) caps hx at 350 mm, so the floor is never above the so a known hx would give).
         */
        fun confinementSpacingMm(minDimensionMm: Double, smallestBarMm: Double): Double =
            minOf(minDimensionMm / 4.0, 6.0 * smallestBarMm, 100.0)

        /** SBC 304 18.7.5.1: lo = the greatest of the larger section dimension, clear height / 6 and 450 mm. */
        fun confinementLengthMm(largerSectionMm: Double, clearHeightMm: Double): Double =
            maxOf(largerSectionMm, clearHeightMm / 6.0, 450.0)

        /** SBC 304 18.7.5.5: the spacing beyond lo, the lesser of six times the smallest bar and 150 mm. */
        fun beyondZoneSpacingMm(smallestBarMm: Double): Double = minOf(6.0 * smallestBarMm, 150.0)

        // SBC 304 / ACI 318: معاملات الاختزال
        private const val PHI_TIED = 0.65
        private const val PHI_SPIRAL = 0.75
        private const val SBC_COVER_NORMAL = 40.0       // mm - البيئة العادية
        // SBC 304 20.6.1.3.1: the printed row is "exposed to weather, Dia 18 to Dia 50" = 50 mm.
        // The code keys cover on exposure and bar size; it has no coastal row.
        private const val SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 = 50.0   // mm
        // SBC 304 Table 20.6.1.3.1, row "cast against and permanently in contact with ground", all members and all
        // reinforcement: 75 mm.
        private const val SBC_COVER_CAST_AGAINST_GROUND = 75.0   // mm
        private const val SBC_MIN_DIM_SEISMIC = 300.0   // mm - SBC 304 18.7.2.1(a)
        private const val SBC_MAX_AXIAL_RATIO_SEISMIC = 0.30  // من Ag×fc'
        private const val BETA_1_DEFAULT = 0.85
        private const val EPSILON_CU = 0.003
        private const val NS_LIMIT = 22.0              // حد النحافة - non-sway, tied
        private const val NS_LIMIT_SPIRAL = 28.0       // حد النحافة - non-sway, spiral
        private const val ES = 200000.0                // معامل مرونة الحديد (MPa)

        // أقطار الحديد المتاحة في السوق السعودي
        private val KSA_BAR_DIAMETERS = listOf(12.0, 16.0, 20.0, 25.0, 32.0, 36.0, 40.0)
    }

    // =========================================================================
    // 1. التصميم المتقدم الرئيسي
    // =========================================================================

    /**
     * تصميم متقدم للأعمدة بجميع أنواعها حسب الكود السعودي SBC 304
     *
     * @param columnType نوع العمود (مستطيل، دائري، إلخ)
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param axialLoad الحمل المحوري التصميمي (kN)
     * @param momentX العزم حول محور X التصميمي (kN.m)
     * @param momentY العزم حول محور Y التصميمي (kN.m)
     * @param unsupportedLength طول العمود غير المدعوم (m)
     * @param endConditions ظروف التثبيت
     * @param connectedSlab نوع السقف المتصل
     * @param hasCap هل يوجد رأس عمود (column cap)
     * @param inventory مخزون الحديد المتاح
     * @param loadCombination مجموعة التحميل
     * @param isSpiral هل التسليح حلزوني
     * @param isSeismicZone هل في منطقة زلزالية
     * @return AdvancedColumnResult نتيجة التصميم المتقدم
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
        isSeismicZone: Boolean = false,
        /**
         * Where the column's concrete surface is, SBC 304 Table 20.6.1.3.1's own axis: interior (not exposed to weather
         * and not in contact with ground), exposed to weather or in contact with ground, or cast against and
         * permanently in contact with ground. The table keys a column's cover on this and on the bar size, and it has no
         * row keyed on seismicity - the seismic switch used to move the cover from 40 to 50 mm, which was the app's
         * choice standing where the code's requirement belongs. The switch now declares the member and nothing else.
         *
         * INTERIOR is the default because it is the row the page had before this input existed (40 mm).
         */
        exposure: SurfaceExposure = SurfaceExposure.INTERIOR,
        /**
         * The thickness of the slab this column punches through, mm, when the connection is a flat slab. Null when the
         * page did not collect one, and the punching check then reports that it was not evaluated rather than forming a
         * capacity on a default slab nobody entered.
         */
        slabDepthMm: Double? = null,
        /** The slab's bar diameter, mm, when the page collected one: the half bar the effective depth is short by. */
        slabBarDiameterMm: Double? = null,
        /**
         * beta_dns, SBC 304 6.6.4.4.4: the ratio of the maximum factored sustained axial load to the maximum factored
         * axial load for the same combination. An input with a default of 1.0 - the conservative end, since a larger
         * beta_dns gives a smaller (EI)eff and a larger delta - rather than the constant 1.0 this page used to bake in,
         * which a designer had no way to change. The ACI page takes the same input the same way.
         */
        betaDns: Double = 1.0
    ): AdvancedColumnResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("columnType", columnType)
        InputGuard.notNull("endConditions", endConditions)
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("axialLoad", axialLoad)
        InputGuard.positive("unsupportedLength", unsupportedLength)
        InputGuard.nonNegative("momentX", momentX)
        InputGuard.nonNegative("momentY", momentY)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // تحويل مقاومة المكعب إلى مقاومة الأسطوانة
        val fcPrime = 0.8 * fcu
        codeNotes.add("SBC 304: fc' = 0.8 × fcu = 0.8 × $fcu = ${String.format("%.1f", fcPrime)} MPa")

        // المساحة الكلية للمقطع
        val Ag = columnType.getGrossArea()

        // ===== 1. فحص متطلبات العمود الزلزالي =====
        val seismicWarnings = checkSeismicColumnRequirements(
            columnType, fcPrime, axialLoad, isSeismicZone, isSpiral
        )
        warnings.addAll(seismicWarnings.warnings)
        codeNotes.addAll(seismicWarnings.codeNotes)

        // ===== 2. حساب النحافة والتأثيرات من الدرجة الثانية =====
        val phi = if (isSpiral) PHI_SPIRAL else PHI_TIED
        val slendernessLimit = if (isSpiral) NS_LIMIT_SPIRAL else NS_LIMIT
        // Cover. SBC 304 Table 20.6.1.3.1 sets it by exposure and bar size and never by seismicity: 40 mm for the
        // primary reinforcement, stirrups, ties, spirals and hoops of a column not exposed to weather, 50 mm for a
        // member exposed to weather carrying Dia 18 through Dia 50 bars, 75 mm cast against and permanently in contact
        // with ground. The row is read from the exposure entered on the page, and the bar-size half of the exposed row
        // is the Dia 18 through Dia 50 value this engine has always taken (SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50);
        // the bar is an output of this design, so it cannot pick the sub-row before the design runs.
        val cover = coverFor(exposure)
        codeNotes.add(coverRow(exposure, cover))

        val kFactor = getSBCEffectiveLengthFactor(endConditions)
        val effectiveLength = kFactor * unsupportedLength * 1000.0 // mm
        codeNotes.add(String.format(
            "SBC 304 6.6.4.4.3: k = %.2f - nonsway members are permitted 1.0, and a sway member's k is at least 1.0 from analysis, which this page does not perform; He = k L = %.0f mm. The 1.0 is the clause's; a factor above it is this app's own end-condition factor (free end 2.0, partially fixed 0.8) - no clause read here tabulates k by end condition",
            kFactor, effectiveLength))

        val radiusOfGyration = calculateRadiusOfGyration(columnType)
        val slendernessRatio = effectiveLength / radiusOfGyration
        val isSlender = slendernessRatio > slendernessLimit

        if (isSlender) {
            warnings.add("⚠️ عمود نحيف! يجب مراعاة التأثيرات من الدرجة الثانية (P-Delta)")
            codeNotes.add(String.format("SBC 304: Section 6.2.5/6.2.6 — نسبة النحافة λ = %.1f > %.0f", slendernessRatio, slendernessLimit))
        }

        // ===== 2b. العزم من الدرجة الثانية — SBC 304 6.6.4.5 =====
        // The code's own method for a nonsway column: Mc = delta M2 (6.6.4.5.1) with delta = Cm/(1 - Pu/(0.75 Pc))
        // not below 1 (6.6.4.5.2), Cm = 1.0 (6.6.4.5.3b: this page takes no M1, so the ratio of 6.6.4.5.3a cannot be
        // formed), and Pc from (EI)eff of 6.6.4.4.4(b), which carries the provided steel. The steel has to exist before
        // EI can be formed, so one design pass on the first-order moments gives the area that enters it: the order the
        // columns page uses (CalculatorEngine.designColumn). No reinforcement ratio is assumed anywhere here.
        val (width, depth) = getColumnDimensions(columnType)
        var magnifiedMomentX = momentX
        var magnifiedMomentY = momentY
        var secondOrderDelta: Double? = null
        var secondOrderOk = true
        var secondOrderStable = true

        if (isSlender) {
            val firstPass = baseDesign.calculateReinforcement(
                fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination
            )
            val axisX = calculateSlendernessEffect(
                axialLoad = axialLoad, moment = momentX,
                widthMm = width, depthMm = depth,
                effectiveLengthMm = effectiveLength, fcPrime = fcPrime,
                reinforcementAreaMm2 = firstPass.astProvided, betaDns = betaDns,
                coverMm = cover, barDiameterMm = firstPass.barDiameter
            )
            val axisY = calculateSlendernessEffect(
                axialLoad = axialLoad, moment = momentY,
                widthMm = depth, depthMm = width,
                effectiveLengthMm = effectiveLength, fcPrime = fcPrime,
                reinforcementAreaMm2 = firstPass.astProvided, betaDns = betaDns,
                coverMm = cover, barDiameterMm = firstPass.barDiameter
            )
            if (!axisX.stable || !axisY.stable) {
                secondOrderStable = false
                secondOrderOk = false
                val axisName = if (!axisX.stable) "X" else "Y"
                warnings.add(
                    "N = ${String.format("%.0f", axialLoad)} kN is not below 0.75 Pc about $axisName, so 6.6.4.5.2 " +
                        "has no finite magnification factor: the column is unstable at this section and this effective " +
                        "length and the design stops here. No design moment and no capacity are reported."
                )
                codeNotes.add(
                    "Second-order moment: Pc about $axisName is not above Pu/0.75, so the factor of 6.6.4.5.2 does " +
                        "not exist for this column. A larger section or a shorter effective length is needed before a " +
                        "second-order design moment can be formed."
                )
                return AdvancedColumnResult(
                    columnType = columnType,
                    axialCapacity = 0.0,
                    momentCapacityX = 0.0,
                    momentCapacityY = 0.0,
                    slendernessRatio = slendernessRatio,
                    isSlender = isSlender,
                    effectiveLength = effectiveLength,
                    reinforcementResult = firstPass,
                    inventoryAnalysis = null,
                    biaxialCheck = null,
                    punchingCheck = null,
                    warnings = warnings,
                    codeNotes = codeNotes,
                    steelWeightPerMeter = 0.0,
                    concreteVolumePerMeter = Ag / 1e6,
                    secondOrderStable = false,
                    secondOrderOk = false
                )
            }
            magnifiedMomentX = axisX.designMoment
            magnifiedMomentY = axisY.designMoment
            val governingDelta = max(axisX.delta, axisY.delta)
            secondOrderDelta = governingDelta
            // SBC 304 6.2.6: Mu with second-order effects shall not exceed 1.4 Mu from first-order effects. The
            // limit itself lives in SecondOrderLimit so this page and the other two cannot drift apart.
            secondOrderOk = SecondOrderLimit.within(governingDelta)
            codeNotes.add(String.format(
                "SBC 304 6.6.4.5: delta = %.3f about X and %.3f about Y (6.6.4.5.2 with Cm = 1.0 of " +
                    "6.6.4.5.3b, beta_dns = 1.0 in 6.6.4.4.4b); M2 is not taken below Pu(15 + 0.03h) (6.6.4.5.4), so " +
                    "M2 = %.1f and %.1f kN.m; design moment Mc = delta M2 = %.1f and %.1f kN.m",
                axisX.delta, axisY.delta, axisX.firstOrderMoment, axisY.firstOrderMoment,
                axisX.designMoment, axisY.designMoment
            ))
            if (!secondOrderOk) {
                warnings.add(String.format(
                    "Second-order delta = %.2f is above the 1.4 limit of SBC 304 6.2.6: this section is too " +
                        "slender for the moment magnification method. Increase the section or shorten the effective " +
                        "length.",
                    secondOrderDelta
                ))
            }
        }

        // ===== 3. حساب القدرة المحورية =====
        val axialCapacity = calculateAxialCapacity(
            fcu, fy, columnType, Ag, isSpiral
        )

        // ===== 4. حساب التسليح =====
        val reinforcementResult = baseDesign.calculateReinforcement(
            fcu, fy, width, depth,
            axialLoad, magnifiedMomentX, magnifiedMomentY, loadCombination
        )

        // تعديل الكانات للزلازل
        val seismicConfinement = if (isSeismicZone) {
            designSeismicConfinement(
                columnType, reinforcementResult.barDiameter,
                reinforcementResult.numberOfBars, isSpiral, fy, fcu,
                clearHeightMm = unsupportedLength * 1000.0,
                axialLoadKn = axialLoad,
                clearCoverMm = cover
            )
        } else {
            null
        }

        if (seismicConfinement != null) {
            codeNotes.addAll(seismicConfinement.codeNotes)
            warnings.addAll(seismicConfinement.warnings)
        }

        // ===== 5. فحص القص الاختراقي (للبلاطات المسطحة فقط) =====
        val punchingResult = if (connectedSlab == ConnectedSlabType.FLAT) {
            checkPunching(columnType, axialLoad, fcPrime, hasCap, columnPlacement, isSeismicZone,
                slabDepth = slabDepthMm, coverMm = cover, slabBarDiameterMm = slabBarDiameterMm)
        } else {
            null
        }

        if (punchingResult != null && punchingResult.assessed && !punchingResult.isSafe) {
            warnings.add("❌ فشل في قص الاختراق! يجب زيادة المقطع أو إضافة رأس عمود.")
        }

        // ===== 6. تحليل المخزون =====
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeInventory(reinforcementResult, unsupportedLength, inv, cover)
        }

        // ===== 7. فحص الانحناء الثنائي =====
        val biaxialCheck = if (abs(magnifiedMomentX) > 0.1 && abs(magnifiedMomentY) > 0.1) {
            checkBiaxialLoading(
                columnType, axialLoad, magnifiedMomentX, magnifiedMomentY,
                axialCapacity, fcu, fy, reinforcementResult.astProvided, isSpiral,
                numberOfBars = reinforcementResult.numberOfBars,
                barDiameterMm = reinforcementResult.barDiameter
            )
        } else {
            null
        }

        // ===== 8. ملاحظات الكود النهائية =====
        codeNotes.add("SBC 304: Section 10 — تصميم عناصر الضغط")
        codeNotes.add("φ = $phi (${if (isSpiral) "حلزوني" else "مربوط"})")
        codeNotes.add("الغطاء الخرساني = ${String.format("%.0f", cover)} mm")
        if (isSeismicZone) {
            codeNotes.add("SBC 304 الباب 18: متطلبات العمود في المناطق الزلزالية مُطبقة")
        }
        codeNotes.add("السقف المتصل: ${connectedSlab.displayName}")
        if (hasCap) codeNotes.add("رأس عمود مُقدم — مقاومة قص اختراق محسنة")

        // The member's steel and concrete, from the one column takeoff. What stood here read the inventory's total or
        // the bars alone with a second density formula, and no ties either way.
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
                coverMm = cover,
                circular = columnType is ColumnType.Circular
            ),
            tieDiameterMm = reinforcementResult.tiesDiameter,
            inventorySteelKg = inventoryAnalysis?.totalWeight
        )
        val steelWeightPerMeter = takeoff.steelKgPerM
        val concreteVolumePerMeter = takeoff.concreteM3PerM

        // ===== 9. حساب قدرة العزم =====
        val momentCapacityX = calculateMomentCapacity(
            columnType, fcPrime, fy, reinforcementResult.astProvided, isSpiral, phi, cover,
            barDiameterMm = reinforcementResult.barDiameter
        )
        val momentCapacityY = if (columnType is ColumnType.Rectangular && abs(columnType.width - columnType.depth) > 10.0) {
            calculateMomentCapacity(
                columnType, fcPrime, fy, reinforcementResult.astProvided, isSpiral, phi, cover, isYDirection = true,
                barDiameterMm = reinforcementResult.barDiameter
            )
        } else {
            momentCapacityX
        }

        // SBC 304 18.7.4.1 (under 18.7, Columns of special moment frames): "Area of longitudinal reinforcement,
        // Ast, shall be at least 0.01Ag and shall not exceed 0.06Ag." 10.6.1.1, for every other column: "area of
        // longitudinal reinforcement shall be at least 0.01Ag but shall not exceed 0.08Ag." Both read as text from the
        // SBC 304 print, not from a table, and both are quoted in the commit body.
        val steelRatioCheck = steelRatioCheck(
            agMm2 = columnType.getGrossArea(),
            astProvidedMm2 = reinforcementResult.astProvided,
            isSeismicZone = isSeismicZone
        )
        codeNotes.add(
            "Longitudinal steel " + "%.2f".format(steelRatioCheck.ratioPercent) + "% of Ag against the " +
                "%.0f".format(steelRatioCheck.limitPercent) + "% maximum: " + steelRatioCheck.clause
        )
        if (!steelRatioCheck.isSafe) {
            warnings.add(
                "❌ " + steelRatioCheck.clause + " - provided " + "%.2f".format(steelRatioCheck.ratioPercent) +
                    "% of Ag exceeds the " + "%.0f".format(steelRatioCheck.limitPercent) +
                    "% limit: increase the section"
            )
        }

        return AdvancedColumnResult(
            columnType = columnType,
            axialCapacity = axialCapacity,
            momentCapacityX = momentCapacityX,
            momentCapacityY = momentCapacityY,
            slendernessRatio = slendernessRatio,
            isSlender = isSlender,
            effectiveLength = effectiveLength,
            reinforcementResult = reinforcementResult,
            inventoryAnalysis = inventoryAnalysis,
            biaxialCheck = biaxialCheck,
            punchingCheck = punchingResult,
            warnings = warnings,
            codeNotes = codeNotes,
            steelWeightPerMeter = steelWeightPerMeter,
            steelKg = takeoff.steelKg,
            concreteM3 = takeoff.concreteVolumeM3,
            concreteVolumePerMeter = concreteVolumePerMeter,
            secondOrderDelta = secondOrderDelta,
            secondOrderOk = secondOrderOk,
            secondOrderStable = secondOrderStable,
            designMomentX = if (isSlender) magnifiedMomentX else null,
            designMomentY = if (isSlender) magnifiedMomentY else null,
            longitudinalSteelCheck = steelRatioCheck,
            // SBC 304-CR-18 18.7.2.1 and 18.7.4.1 as verdicts, not notes. This engine used to add a warning for the
            // 300 mm minimum and a code note for the steel bound, and to return early with "the seismic column
            // requirements do not apply" when the flag was off - three ways of saying nothing a reader can act on.
            chapter18Checks = com.civileg.app.domain.calculations.column.Chapter18ColumnLimits.checks(
                // SBC 304-CR-18, printed as the code name only: no edition year reaches the card.
                codeName = "SBC 304",
                inSpecialMomentFrame = isSeismicZone,
                minimumDimensionMm =
                    com.civileg.app.domain.calculations.column.Chapter18ColumnLimits.minimumDimensionOf(columnType),
                perpendicularDimensionMm =
                    com.civileg.app.domain.calculations.column.Chapter18ColumnLimits.perpendicularDimensionOf(columnType),
                providedSteelMm2 = reinforcementResult.astProvided,
                grossAreaMm2 = columnType.getGrossArea()
            ),
            seismicConfinementZone = seismicConfinement?.let {
                SeismicConfinementZone(
                    lengthMm = it.confinementZoneLength,
                    spacingInZoneMm = it.hoopSpacingHingeZone,
                    tiesInZone = it.numHingeTies,
                    spacingOutsideMm = it.spacingOutsideHinge,
                    reference = "SBC 304 18.7.5.1, 18.7.5.3, 18.7.5.5"
                )
            }
        )
    }

    // =========================================================================
    // 2. متطلبات الأعمدة الزلزالية (SBC 304 الباب 18)
    // =========================================================================

    /**
     * فحص متطلبات العمود في المناطق الزلزالية حسب SBC 304 الباب 18
     * - أقل بُعد للعمود: 300mm
     * - Pu above 0.30 Ag fc' is a detailing trigger (18.7.5.2(f)), not a limit
     * - قيود وصل التراكب في مناطق المفصل اللدن
     *
     * @return قائمة التحذيرات وملاحظات الكود
     */
    fun checkSeismicColumnRequirements(
        columnType: ColumnType,
        fcPrime: Double,
        axialLoad: Double,
        isSeismicZone: Boolean,
        isSpiral: Boolean
    ): SeismicCheckOutput {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        if (!isSeismicZone) {
            codeNotes.add("SBC 304 Chapter 18: the seismic column requirements do not apply (not a seismic zone)")
            return SeismicCheckOutput(warnings, codeNotes)
        }

        codeNotes.add("SBC 304 18.7: the special moment frame column requirements are applied")

        val Ag = columnType.getGrossArea()
        val minDim = getMinimumDimension(columnType)

        // minimum dimension (SBC 304 18.7.2.1(a))
        if (minDim < SBC_MIN_DIM_SEISMIC) {
            warnings.add("⚠️ البُعد الأقل للعمود (${String.format("%.0f", minDim)} mm) أقل من الحد الأدنى الزلزالي " +
                    "(${String.format("%.0f", SBC_MIN_DIM_SEISMIC)} mm) — SBC 304 18.7.2.1(a)")
        } else {
            codeNotes.add("SBC 304 18.7.2.1(a): البُعد الأقل = ${String.format("%.0f", minDim)} mm ≥ ${String.format("%.0f", SBC_MIN_DIM_SEISMIC)} mm ✓")
        }

        // 18.7.2.1(b): the ratio of the shortest cross-sectional dimension to the perpendicular one is at least 0.4.
        // The ratio is only defined where the section has two dimensions; a circular or tubular section has 1.0 by
        // geometry, and an L or T section needs a read of which dimensions the clause means, so neither is checked.
        val perpendicularDim = when (columnType) {
            is ColumnType.Rectangular -> maxOf(columnType.width, columnType.depth)
            is ColumnType.Composite -> maxOf(columnType.concreteWidth, columnType.concreteDepth)
            is ColumnType.Circular -> columnType.diameter
            else -> 0.0
        }
        if (perpendicularDim > 0.0) {
            val dimRatio = minDim / perpendicularDim
            if (dimRatio < 0.4) {
                warnings.add("⚠️ نسبة البُعد الأقل (${String.format("%.0f", minDim)} mm) إلى البُعد العمودي " +
                        "(${String.format("%.0f", perpendicularDim)} mm) = ${String.format("%.2f", dimRatio)} أقل من 0.4 — SBC 304 18.7.2.1(b)")
            } else {
                codeNotes.add("SBC 304 18.7.2.1(b): ${String.format("%.2f", dimRatio)} ≥ 0.4 ✓")
            }
        }

        // Pu > 0.3 Ag fc' is not a limit the column fails. In 18.7.5.2(f) and Table 18.7.5.4 it is the point where
        // every perimeter bar needs hoop or seismic-hook support with hx not over 200 mm (rectilinear hoops) and where
        // the Table 18.7.5.4 rows that carry Pu apply. The number stays 0.30; only the wording changes.
        val axialTrigger = SBC_MAX_AXIAL_RATIO_SEISMIC * Ag * fcPrime / 1000.0 // kN
        if (axialLoad > axialTrigger) {
            codeNotes.add("SBC 304 18.7.5.2(f): Pu = ${String.format("%.0f", axialLoad)} kN is above 0.30 Ag fc' = ${String.format("%.0f", axialTrigger)} kN, " +
                    "so with rectilinear hoops every longitudinal bar around the core needs support from a hoop corner or a seismic hook and hx is not over 200 mm; this is a detailing requirement, not a limit on Pu")
        } else {
            val ratio = axialLoad / axialTrigger * 100.0
            codeNotes.add("SBC 304 18.7.5.2(f): Pu is ${String.format("%.1f", ratio)}% of the 0.30 Ag fc' detailing trigger; the trigger is not reached")
        }

        // فح: نسبة التسليح الدنيا في المناطق الزلزالية
        val minReinforcementRatio = 0.01 // 1% per SBC 304 18.7.4.1
        val minAst = minReinforcementRatio * Ag
        codeNotes.add("SBC 304 18.7.4.1: longitudinal steel is at least 0.01 Ag (As >= ${String.format("%.0f", minAst)} mm2)")

        // فح: قيود وصل التراكب في مناطق المفصل اللدن
        codeNotes.add("SBC 304 18.7.4.3: lap splices are permitted only within the center half of the member length, as tension lap splices, enclosed by transverse reinforcement per 18.7.5.2 and 18.7.5.3")
        
        // فح: قيود التسليح العرضي
        if (isSpiral) {
            codeNotes.add("SBC 304 18.7.5 and Table 18.7.5.4: spiral or circular hoop transverse reinforcement")
        } else {
            codeNotes.add("SBC 304 18.7.5 and Table 18.7.5.4: rectilinear hoop transverse reinforcement")
        }

        return SeismicCheckOutput(warnings, codeNotes)
    }

    /**
     * The cover SBC 304 Table 20.6.1.3.1 gives a column at this exposure, for the Dia 18 through Dia 50 bar row where
     * the exposure row splits by bar size.
     */
    private fun coverFor(exposure: SurfaceExposure): Double = when (exposure) {
        SurfaceExposure.INTERIOR -> SBC_COVER_NORMAL
        SurfaceExposure.EXPOSED_TO_WEATHER, SurfaceExposure.IN_CONTACT_WITH_GROUND ->
            SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50
        SurfaceExposure.CAST_AGAINST_GROUND -> SBC_COVER_CAST_AGAINST_GROUND
    }

    /**
     * The cover row as the sheet prints it: the table, the number, the row it was read from and the exposure that chose
     * it. Printed on every SBC column design, because a reader who sees 40 mm and no row cannot tell whether the app
     * chose it or the code did.
     */
    private fun coverRow(exposure: SurfaceExposure, cover: Double): String {
        val row = when (exposure) {
            SurfaceExposure.INTERIOR ->
                "not exposed to weather or in contact with ground, beams, columns, pedestals and tension ties, " +
                    "primary reinforcement, stirrups, ties, spirals and hoops"
            SurfaceExposure.EXPOSED_TO_WEATHER, SurfaceExposure.IN_CONTACT_WITH_GROUND ->
                "exposed to weather or in contact with ground, Dia 18 through Dia 50 bars"
            SurfaceExposure.CAST_AGAINST_GROUND ->
                "cast against and permanently in contact with ground, all members, all reinforcement"
        }
        return "SBC 304 Table 20.6.1.3.1: cover = ${String.format("%.0f", cover)} mm - row: $row. Read from the " +
            "exposure entered on the page (${exposure.labelEn}). The table keys cover on exposure and bar size and has " +
            "no row keyed on seismicity."
    }

    /**
     * تصميم حصر التسليح العرضي في المناطق الزلزالية حسب SBC 304 الباب 18
     *
     * - spacing in lo: 18.7.5.3; amount: Table 18.7.5.4; lo: 18.7.5.1; beyond lo: 18.7.5.5 (SBC 304)
     *
     * @return تفاصيل حصر التسليح الزلزالي
     */
    fun designSeismicConfinement(
        columnType: ColumnType,
        mainBarDiameter: Double,
        numberOfBars: Int,
        isSpiral: Boolean,
        fy: Double,
        fcu: Double = 40.0,
        clearHeightMm: Double,
        axialLoadKn: Double = 0.0,
        /**
         * Whether the member is part of a special seismic-force-resisting system, which is the row SBC 304 Table
         * 20.2.2.4a calls "special seismic systems" and the only row that allows a 700 MPa transverse strength.
         *
         * False is the default because this path cannot tell: the standalone column page carries a zone flag and a zone
         * is not a frame type, while the frames path knows the classification (FrameAnalysisSettings.isPartOfSfrs). The
         * tighter ceiling is the default on purpose - being wrong that way costs hoop steel, being wrong the other way
         * details a column below the clause - and it is the same shape as the shear wall's ORDINARY default. A caller
         * that does know the classification passes true and gets the table's 700 row.
         */
        partOfSfrs: Boolean = false,
        /**
         * The cover the member is designed with, so the confined core is measured from the same cover the section is.
         * Defaults to the exposed Dia 18 through Dia 50 value this function took before the cover was read from the
         * exposure, so a caller that passes nothing keeps the number it had.
         */
        clearCoverMm: Double = SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50
    ): SeismicConfinementResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("mainBarDiameter", mainBarDiameter)
        InputGuard.positive("numberOfBars", numberOfBars.toDouble())
        InputGuard.positive("fy", fy)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("clearHeightMm", clearHeightMm)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        if (fcu == 40.0) warnings.add("⚠ fcu defaulting to 40 MPa — caller should specify actual value")

        val (b, h) = getColumnDimensions(columnType)
        val Ag = columnType.getGrossArea()
        val cover = clearCoverMm // clear cover to the outside of the transverse steel, as the section is designed
        val db = mainBarDiameter
        val minDim = getMinimumDimension(columnType)

        // ===== 1. Spacing in the confined length: SBC 304 18.7.5.3 =====
        // s is not over the smallest of (a) one-fourth of the minimum column dimension, (b) six times the smallest
        // longitudinal bar, (c) so = 100 + (350 - hx)/3, with so not over 150 mm and not taken under 100 mm.
        // hx (the spacing of longitudinal bars supported by a crosstie or hoop leg) is not an input on this page, so
        // so is taken at its floor of 100 mm, which the clause allows ("need not be taken less than 100 mm") and which
        // is never above the so a known hx would give. All bars are of one diameter here, so the smallest bar is db.
        val s1 = minDim / 4.0
        val s2 = 6.0 * db
        val s3 = 100.0
        val hoopSpacingHingeZone = confinementSpacingMm(minDim, db)
        codeNotes.add("SBC 304 18.7.5.3: s = least of (a) minimum dimension / 4, (b) 6 x smallest longitudinal bar, (c) so; hx is not entered, so so is taken at its 100 mm floor")
        codeNotes.add("SBC 304 18.7.5.3: s = least of ${String.format("%.0f", s1)}, ${String.format("%.0f", s2)}, ${String.format("%.0f", s3)} = ${String.format("%.0f", hoopSpacingHingeZone)} mm")

        // ===== 2. Amount of transverse reinforcement: Table 18.7.5.4 =====
        // bc and Ach are measured to the outside edges of the transverse reinforcement (the clause's notation), so
        // they come from the clear cover alone. fc' = 0.8 fcu is the app's cube-to-cylinder conversion, not a code value.
        val fcPrime = 0.8 * fcu
        // SBC 304 Table 20.2.2.4a, row "lateral support of longitudinal bars; or concrete confinement": 700 MPa for
        // special seismic systems, 700 for spirals, 550 for other. 22.5.3.3 caps fy/fyt only where they are used to
        // calculate Vs, so that cap does not reach a confinement term - this one is the table's own.
        //
        // The transverse steel is taken at the same fy as the longitudinal steel, and that is what is capped here. The
        // ceiling is inert for the grades the app offers today: 420 and 500 are both below 550, so no number moves. It
        // is unsafe only above 550, which is why it is capped rather than trusted, and the note says when the cap bit.
        val fytCeiling = if (partOfSfrs) 700.0 else 550.0
        val fyt = minOf(fy, fytCeiling)
        // Printed on every seismic confinement design, not only when the ceiling binds, because the ceiling is a
        // design-basis decision the reader has to be able to see: which row of the table this column was detailed
        // against, and why. Today's grades (420, 500) sit under 550, so on those the line says "not capped" and the
        // steel is unchanged - the line is the statement of the decision, not a warning.
        codeNotes.add(
            "SBC 304 Table 20.2.2.4a: the transverse steel's fyt ceiling is " + String.format("%.0f", fytCeiling) +
                " MPa, the row for " + (if (partOfSfrs) "a member declared part of a special seismic system"
                    else "a member not declared part of a special seismic system (this page's default)") +
                " - a design-basis decision, declared and not measured here. fyt is taken as " +
                String.format("%.0f", fyt) + " MPa against the entered " + String.format("%.0f", fy) + " MPa" +
                (if (fyt < fy) ", capped by the ceiling" else ", under the ceiling and not capped") +
                ". 22.5.3.3's shear cap does not reach a confinement term."
        )
        val trigger = axialLoadKn * 1000.0 > 0.3 * Ag * fcPrime
        val highStrength = fcPrime > 70.0
        // SBC Table 18.7.5.4 joins its Conditions column with "and" and prints two rows: "Greater of (a) and (b)" where
        // neither condition holds, and "Greatest of (a), (b) and (c)" where both do. The mixed case - exactly one of
        // the two - is not in the table, and it is not exotic: Pu above 0.3 Ag fc' with fc' at or under 70 MPa is an
        // ordinary heavily loaded column in normal-strength concrete. The conservative reading takes (c) there, because
        // (c) is a confinement term that is only ever added: including it where the table is silent costs hoop steel,
        // and leaving it out details a column below the clause. So only the row the table actually prints without (c) -
        // neither condition - omits it, and the note says when the combination is one the table does not print.
        val thirdApplies = trigger || highStrength
        val mixedCase = trigger != highStrength
        val isCircularCore = columnType is ColumnType.Circular
        val ashNote: String
        if (isSpiral || isCircularCore) {
            val dc = max(b - 2.0 * cover, 1.0)
            val ach = PI / 4.0 * dc * dc
            val rhoA = 0.45 * (Ag / ach - 1.0) * fcPrime / fyt
            val rhoB = 0.12 * fcPrime / fyt
            var rho = max(rhoA, rhoB)
            val rhoC = if (thirdApplies) 0.35 * max(1.0, fcPrime / 175.0 + 0.6) * axialLoadKn * 1000.0 / (fyt * ach) else 0.0
            rho = max(rho, rhoC)
            ashNote = "SBC 304 Table 18.7.5.4 (spiral or circular hoop): rho_s = greatest applicable of (d) 0.45(Ag/Ach-1)fc'/fyt = ${String.format("%.4f", rhoA)}, (e) 0.12 fc'/fyt = ${String.format("%.4f", rhoB)}" +
                (if (thirdApplies) ", (f) = ${String.format("%.4f", rhoC)}" +
                    (if (mixedCase) " (the table prints no row for this combination - Pu > 0.3 Ag fc' without fc' > 70 MPa - so (f) is taken: omitting it would detail a column below the clause)" else "")
                else "; (f) applies only where Pu > 0.3 Ag fc' and fc' > 70 MPa both hold") +
                " -> rho_s = ${String.format("%.4f", rho)}"
        } else {
            val bcX = max(b - 2.0 * cover, 1.0)
            val bcY = max(h - 2.0 * cover, 1.0)
            val ach = bcX * bcY
            val coefA = 0.3 * (Ag / ach - 1.0) * fcPrime / fyt
            val coefB = 0.09 * fcPrime / fyt
            var coef = max(coefA, coefB)
            val kf = max(1.0, fcPrime / 175.0 + 0.6)
            val coefC = if (thirdApplies) 0.2 * kf * (axialLoadKn * 1000.0) / (fyt * ach) else 0.0
            // (c) needs kn = nl/(nl-2) with nl the supported bars around the perimeter; the bar count is the count
            // of the column, and every perimeter bar is taken as supported, the arrangement the cross-tie check below asks for.
            val nl = max(numberOfBars, 3)
            val kn = nl.toDouble() / (nl - 2).toDouble()
            val coefCfull = coefC * kn
            coef = max(coef, coefCfull)
            val ashX = coef * hoopSpacingHingeZone * bcX
            val ashY = coef * hoopSpacingHingeZone * bcY
            ashNote = "SBC 304 Table 18.7.5.4 (rectilinear hoop): Ash/(s bc) = greater of (a) 0.3(Ag/Ach-1)fc'/fyt = ${String.format("%.5f", coefA)} and (b) 0.09 fc'/fyt = ${String.format("%.5f", coefB)}" +
                (if (thirdApplies) "; (c) 0.2 kf kn Pu/(fyt Ach) = ${String.format("%.5f", coefCfull)}" +
                    (if (mixedCase) " (the table prints no row for this combination - Pu > 0.3 Ag fc' without fc' > 70 MPa - so (c) is taken: the table prints 'and' in both rows, and omitting (c) where it is silent would detail a column below the clause)" else "")
                else "; (c) applies only where Pu > 0.3 Ag fc' and fc' > 70 MPa both hold, and neither does here") +
                " -> Ash at s = ${String.format("%.0f", hoopSpacingHingeZone)} mm: ${String.format("%.0f", ashX)} mm2 across bc = ${String.format("%.0f", bcX)} mm, ${String.format("%.0f", ashY)} mm2 across bc = ${String.format("%.0f", bcY)} mm (Ach = ${String.format("%.0f", ach)} mm2)"
        }
        codeNotes.add(ashNote)

        // ===== 3. Length lo: SBC 304 18.7.5.1 =====
        // lo is at least the greatest of (a) the column depth at the joint face, (b) one-sixth of the clear span,
        // (c) 450 mm. Same form as the columns page (CalculatorEngine): the larger plan dimension stands for the depth,
        // so a column bent about either axis is covered. There is no development-length term in the clause.
        val columnLength = max(b, h)
        val confinementZoneLength = confinementLengthMm(columnLength, clearHeightMm)
        codeNotes.add("SBC 304 18.7.5.1: lo = greatest of the larger section dimension ${String.format("%.0f", columnLength)}, clear height / 6 = ${String.format("%.0f", clearHeightMm / 6.0)}, 450 = ${String.format("%.0f", confinementZoneLength)} mm")

        // development length is still reported on the result (it is part of the result type) but does not enter lo
        val ld = calculateDevelopmentLength(db, fy, cover, isSeismic = true, fcu = fcu)

        // ===== 5. Number of ties in the confined length =====
        val numHingeTies = ceil(confinementZoneLength / hoopSpacingHingeZone).toInt()

        // ===== 6. Spacing beyond lo: SBC 304 18.7.5.5 =====
        // the lesser of six times the smallest longitudinal bar and 150 mm, unless 18.7.4.3 or 18.7.6 asks for more
        val spacingOutsideHinge = beyondZoneSpacingMm(db)
        codeNotes.add("SBC 304 18.7.5.5: beyond lo, s = lesser of 6 x smallest longitudinal bar and 150 mm = ${String.format("%.0f", spacingOutsideHinge)} mm, unless 18.7.4.3 or 18.7.6 requires more")

        // ===== 7. فحص عدد الأرجل المتقاطعة =====
        // SBC 304 18.7.5.2(b) and (e): longitudinal bars are supported by hoop or crosstie legs, hx not over 350 mm
        val requiredCrossTies = if (numberOfBars > 4) {
            val barsOnWideFace = ceil(numberOfBars / 4.0).toInt()
            val maxBarsBetweenTies = 2 // SBC: لا أكثر من سيخين بين كانتين متقابلتين
            val additionalTies = max(0, barsOnWideFace - 1 - maxBarsBetweenTies)
            additionalTies
        } else {
            0
        }

        if (requiredCrossTies > 0) {
            codeNotes.add("SBC 304 18.7.5.2(b) and (e): $requiredCrossTies additional crossties are needed so that the bars are supported with hx not over 350 mm")
        }

        return SeismicConfinementResult(
            hoopSpacingHingeZone = hoopSpacingHingeZone,
            confinementZoneLength = confinementZoneLength,
            numHingeTies = numHingeTies,
            spacingOutsideHinge = spacingOutsideHinge,
            requiredCrossTies = requiredCrossTies,
            developmentLength = ld,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // =========================================================================
    // 3. النحافة والتأثيرات من الدرجة الثانية (Slenderness)
    // =========================================================================

    /**
     * نتيجة محور واحد من معامل تضخيم العزم — SBC 304 6.6.4.5
     *
     * One axis of the SBC 304 6.6.4.5 moment magnification. [delta] is the magnification factor of
     * 6.6.4.5.2, [designMoment] the design moment Mc = delta x M2 of 6.6.4.5.1, and [firstOrderMoment] the M2 that
     * went into it after the minimum of 6.6.4.5.4 was applied. [stable] is false when Pu is not below 0.75 Pc: the
     * clause has no finite delta there, so no design moment exists and [designMoment] is NaN.
     */
    data class SecondOrderAxis(
        val firstOrderMoment: Double,
        val delta: Double,
        val designMoment: Double,
        val stable: Boolean
    )

    /**
     * معامل تضخيم العزم لعمود غير مائع حسب SBC 304 6.6.4.5
     *
     * The code's own method for a nonsway column, clause for clause:
     *  - 6.6.4.5.1: Mc = delta x M2, the first-order factored moment M2 amplified for member curvature.
     *  - 6.6.4.5.2: delta = Cm / (1 - Pu/(0.75 Pc)), not below 1.
     *  - 6.6.4.5.3(b): Cm = 1.0. The page takes no M1, so the ratio of 6.6.4.5.3(a) cannot be formed and its upper
     *    bound is used, which is the conservative end of that rule.
     *  - 6.6.4.5.4: M2 is not taken below Pu(15 + 0.03h), h in mm in the plane of bending.
     *  - 6.6.4.4.2: Pc = pi^2 (EI)eff / (k Lu)^2, with (EI)eff of 6.6.4.4.4(b),
     *    (0.2 Ec Ig + Es Ise)/(1 + beta_dns), which carries the provided steel.
     *
     * beta_dns is the sustained share of the factored axial load (6.6.4.4.4). This page takes no sustained-load
     * input, so it is 1.0, the value the columns page uses: it is the smallest (EI)eff and so the largest delta,
     * the conservative end of a quantity that is not an input.
     *
     * d' = cover + 10 mm with the 50 mm SBC cover, the same allowance the columns page makes for SBC
     * (CalculatorEngine.columnMomentMagnifier), so one section under one pair returns the same delta on both pages.
     *
     * @return [SecondOrderAxis] — the factor, the design moment and whether a finite factor exists at all.
     */
    fun calculateSlendernessEffect(
        axialLoad: Double,             // kN, factored compression
        moment: Double,                // kN.m, the first-order M2 about this axis
        widthMm: Double,               // b, the section side perpendicular to the bending axis
        depthMm: Double,               // h, the section side in the plane of bending
        effectiveLengthMm: Double,     // k Lu, mm
        fcPrime: Double,               // MPa
        reinforcementAreaMm2: Double,  // mm², the steel that enters Ise
        /** beta_dns, 6.6.4.4.4. An input: the page passes what the engineer gave, defaulting to 1.0. */
        betaDns: Double = 1.0,
        /**
         * The design's cover to the outside of the transverse steel, mm. It used to be the constant
         * SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 whatever cover the design was read at, so a column designed at a
         * different cover had its steel's inertia formed at 50 mm regardless.
         */
        coverMm: Double = SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50,
        /**
         * The bar the design prints, mm. The steel acts at the centroid of the bar, so Ise is formed at cover + tie +
         * half a bar; with no bar given the 18 mm of the cover constant's own name is used.
         */
        barDiameterMm: Double = 18.0
    ): SecondOrderAxis {
        val ig = widthMm * depthMm * depthMm * depthMm / 12.0 // عزم القصور الذاتي (mm⁴)

        // معامل مرونة الخرسانة: Ec = 4700 × √fc' (SBC 304 19.2.2.1)
        val ec = 4700.0 * sqrt(fcPrime)

        // Es Ise: the provided steel about the section centroid, bars split equally between the two faces.
        val dPrime = coverMm + 10.0 + barDiameterMm / 2.0
        val d = depthMm - dPrime
        val steelInertia = reinforcementAreaMm2 / 2.0 * ((d - dPrime) / 2.0).pow(2) * 2.0

        // 6.6.4.4.4(b): (EI)eff = (0.2 Ec Ig + Es Ise)/(1 + beta_dns).
        require(betaDns >= 0.0) { "beta_dns cannot be negative." }
        val ei = (0.2 * ec * ig + ES * steelInertia) / (1.0 + betaDns)

        // 6.6.4.4.2: Pc = pi^2 (EI)eff/(k Lu)^2, in kN.
        val pcKn = PI * PI * ei / (effectiveLengthMm * effectiveLengthMm) / 1000.0

        // 6.6.4.5.4: M2 is not taken below Pu(15 + 0.03h).
        val m2 = max(moment, axialLoad * 1000.0 * (15.0 + 0.03 * depthMm) / 1e6)

        // 6.6.4.5.2 has no finite delta at or above 0.75 Pc: the member is unstable and there is no design moment.
        if (pcKn <= 0.0 || axialLoad >= 0.75 * pcKn) {
            return SecondOrderAxis(m2, Double.POSITIVE_INFINITY, Double.NaN, false)
        }

        val delta = max(1.0, 1.0 / (1.0 - axialLoad / (0.75 * pcKn)))
        return SecondOrderAxis(m2, delta, delta * m2, true)
    }

    // =========================================================================
    // 4. منحنى التفاعل (P-M Interaction Diagram)
    // =========================================================================

    /**
     * توليد منحنى التفاعل الكامل (P-M Interaction Diagram) حسب SBC 304 / ACI 318
     *
     * يُولد 20+ نقطة بتغيير عمق المحور المحايد c من:
     * - الضغط الخالص (c = 3×h)
     * - نقطة التوازن (c = cb)
     * - الشد مع عزم صفري (c → صغير)
     *
     * يختلف عن ECP في استخدام fc' مباشرة (بدون γc) ومعامل φ للتصميم
     *
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param columnType نوع العمود
     * @param totalAs مساحة التسليح الكلية (mm²)
     * @param isSpiral هل التسليح حلزوني
     * @param cover الغطاء الخرساني (mm)
     * @return قائمة نقاط (P φ in kN, M φ in kN.m)
     */
    fun generateInteractionDiagram(
        fcu: Double,
        fy: Double,
        columnType: ColumnType,
        totalAs: Double,
        isSpiral: Boolean = false,
        cover: Double = SBC_COVER_NORMAL,
        /** The bar the section is drawn with, mm: the layers sit at cover + tie + half a bar. */
        barDiameterMm: Double = 18.0
    ): List<InteractionDiagramPoint> {
        val fcPrime = 0.8 * fcu
        val phi = if (isSpiral) PHI_SPIRAL else PHI_TIED
        val (b, h) = getColumnDimensions(columnType)

        // حساب β1 (SBC/ACI 22.2.2.4.3)
        val beta1 = if (fcPrime <= 28.0) {
            BETA_1_DEFAULT
        } else {
            (0.85 - 0.05 * ((fcPrime - 28.0) / 7.0)).coerceAtLeast(0.65)
        }

        // دالة حساب نقطة واحدة على منحنى التفاعل
        fun solvePoint(c: Double): InteractionDiagramPoint {
            val a = beta1 * c // عمق كتلة الإجهاد المكافئ

            // إجهاد الخرسانة المضغوطة: 0.85 × fc' (Whitney block)
            val alpha = 0.85
            val Cc = alpha * fcPrime * a * b // N

            // توزيع الحديد (4 وجوه)
            val nFaces = 4
            val AsPerFace = totalAs / nFaces
            val dTop = cover + 10.0 + barDiameterMm / 2.0 // عمق مركز الحديد العلوي من السطح
            val dBot = h - dTop      // عمق مركز الحديد السفلي
            val dSide = h / 2.0      // الحديد الجانبي في المنتصف

            // حساب إجهاد كل طبقة من الحديد
            // εs = εcu × (d_bar - c) / c
            fun steelForce(dBar: Double, As: Double): Double {
                val cSafe = c.coerceAtLeast(1.0)
                val epsilonS = EPSILON_CU * (cSafe - dBar) / cSafe  // positive = compression
                val fs = (ES * epsilonS).coerceIn(-fy, fy) // MPa (إجهاد موجب = ضغط)
                return As * fs // N
            }

            // قوى الحديد
            val FsBot = steelForce(dBot, AsPerFace)   // الحديد السفلي
            val FsTop = steelForce(dTop, AsPerFace)   // الحديد العلوي
            val FsSide = steelForce(dSide, 2.0 * AsPerFace) // الحديد الجانبي

            // محصلة القوى المحورية (الضغط موجب)
            val Pn = (Cc + FsTop + FsSide + FsBot) / 1000.0 // kN

            // محصلة العزوم حول مركز المقطع
            val Mn = (Cc * (h / 2.0 - a / 2.0)
                    + FsTop * (h / 2.0 - dTop)
                    + FsBot * (dBot - h / 2.0)
                    + FsSide * (dSide - h / 2.0)) / 1e6 // kN.m

            // تحديد φ حسب حالة التحكم (ACI 21.2.2)
            val epsilonT = EPSILON_CU * (dBot - c) / c.coerceAtLeast(1.0)
            val phiComp = phi  // 0.65 (tied) or 0.75 (spiral)
            val phiPoint = when {
                epsilonT >= 0.005 -> 0.90  // tension-controlled per ACI 21.2.2
                epsilonT >= 0.002 -> phiComp + (0.90 - phiComp) * (epsilonT - 0.002) / 0.003
                else -> phiComp
            }.coerceIn(phiComp, 0.90)

            return InteractionDiagramPoint(
                pn = Pn,
                mn = abs(Mn),
                phiPn = phiPoint * Pn,
                phiMn = phiPoint * abs(Mn),
                neutralAxisDepth = c,
                epsilonTension = epsilonT,
                phi = phiPoint
            )
        }

        val points = mutableListOf<InteractionDiagramPoint>()
        val d = h - cover - 10.0

        // نقطة 1: الضغط الخالص (c = 3h)
        points.add(solvePoint(3.0 * h))

        // نقطة 2: ضغط مع عزم صغير (c = 2h)
        points.add(solvePoint(2.0 * h))

        // نقطة 3: ضغط مع عزم متوسط (c = 1.5h)
        points.add(solvePoint(1.5 * h))

        // نقطة 4: ضغط مع عزم أكبر (c = 1.2h)
        points.add(solvePoint(1.2 * h))

        // نقطة 5: (c = 1.0h)
        points.add(solvePoint(1.0 * h))

        // نقطة 6: (c = 0.8h)
        points.add(solvePoint(0.8 * h))

        // نقطة 7: نقطة التوازن (c = cb)
        val epsilonY = fy / ES
        val cb = d * EPSILON_CU / (EPSILON_CU + epsilonY)
        points.add(solvePoint(cb))

        // نقاط بين التوازن والشد — منحنى أكثر كثافة
        val cValues = listOf(
            cb * 0.9,
            cb * 0.8,
            cb * 0.7,
            cb * 0.6,
            cb * 0.5,
            cb * 0.4,
            cb * 0.35,
            cb * 0.3,
            cb * 0.25,
            cb * 0.2,
            cb * 0.15,
            cb * 0.1,
            cb * 0.07
        )

        for (cVal in cValues) {
            points.add(solvePoint(cVal))
        }

        // نقطة الشد الخالص التقريبية (c = 5mm)
        points.add(solvePoint(5.0))

        return points
    }

    // =========================================================================
    // 5. الانحناء الثنائي المحور (Biaxial Bending)
    // =========================================================================

    /**
     * فحص الانحناء الثنائي المحور بطريقتين حسب SBC 304 / ACI 318
     *
     * الطريقة الأولى: طريقة Bresler التبادلية (Equation H1-1)
     * 1/Pn ≈ 1/Pnx + 1/Pny - 1/Po
     *
     * الطريقة الثانية: طريقة كفاف الحمل (Load Contour Method)
     * (Mux/Mnx)^α + (Muy/Mny)^α ≤ 1.0
     * حيث α يتراوح بين 1.0 (للحمل العالي) و 2.0 (للحمل المنخفض)
     *
     * @param type نوع العمود
     * @param Pu الحمل المحوري التصميمي (kN)
     * @param Mx العزم حول X (kN.m)
     * @param My العزم حول Y (kN.m)
     * @param PnCapacity القدرة المحورية (kN)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param As مساحة التسليح (mm²)
     * @param isSpiral هل حلزوني
     * @return BiaxialCheckResult
     */
    fun checkBiaxialLoading(
        type: ColumnType,
        Pu: Double,
        Mx: Double,
        My: Double,
        PnCapacity: Double,
        fcu: Double = 40.0,
        fy: Double = 420.0,
        As: Double = 0.0,
        isSpiral: Boolean = false,
        /** The bars the design chose, so the contour is formed on the layout it was made with. 0 means not supplied. */
        numberOfBars: Int = 0,
        barDiameterMm: Double = 0.0
    ): BiaxialCheckResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("Pu", Pu)
        InputGuard.positive("PnCapacity", PnCapacity)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val (b, h) = getColumnDimensions(type)
        val Ag = ColumnSectionArea.grossAreaMm2(b, h, circular = false)
        val ast = if (As > 0.0) As else 0.01 * Ag
        val cover = SBC_COVER_NORMAL
        val tieDia = 10.0

        fun notAssessed(reason: String) = BiaxialCheckResult(
            interactionFactor = 0.0, isSafe = false,
            formula = reason, assessed = false, note = reason
        )

        // ── The capacity is the section's own interaction contour, at the direction the demand points ──
        // It used to be a load contour over Mnx = phi fy As (d - d') - a pure-flexure capacity with every bar in
        // tension, which does not depend on Pu at all. So it printed the same 131.7 kN.m for a 400 x 400 section at
        // 0.3 phiPo and at 0.79 phiPo, while the section's own capacity falls from about 146 to about 80 kN.m over that
        // range: on the worked case below the old number was 1.64 times the section's capacity, in the unsafe direction.
        // The contour in ACIColumn is the same strain-compatibility surface the SBC uniaxial verdict already runs
        // through (ACIColumn(cover, sbc = true)); SBC 304-CR-18 is ACI 318 clause for clause on these clauses, so the
        // page keeps its SBC basis and only the geometry engine is borrowed. phi comes from the extreme tension strain,
        // so a spiral column is held to the tied-column phi here - the conservative side of that difference.
        if (numberOfBars < 4 || barDiameterMm <= 0.0) {
            return notAssessed(
                "SBC 304 10.5.1.1: the biaxial check did not run because the bar layout was not supplied " +
                    "(numberOfBars = $numberOfBars, barDiameter = $barDiameterMm mm). The capacity is formed on the " +
                    "section's interaction contour, which needs the bars and where they sit."
            )
        }
        val layout = com.civileg.app.domain.calculations.column.ColumnBarPlacement
            .rectangular(b, h, cover, tieDia, barDiameterMm, numberOfBars)
        if (!layout.placed) {
            return notAssessed(
                "SBC 304 10.5.1.1: the biaxial check did not run because the $numberOfBars Dia " +
                    "${"%.0f".format(barDiameterMm)} bars do not fit the section: ${layout.reason}"
            )
        }
        val barArea = ast / numberOfBars
        val bars = layout.points!!.map { (x, y) -> Triple(x - b / 2.0, y - h / 2.0, barArea) }
        // The contour works in N and N.mm and returns a capacity in N.mm, while this page holds Pu in kN and the
        // moments in kN.m: the conversion happens here, once, at the one boundary where the two meet. Passing page
        // units straight in made the demand 1000 times the capacity and the check passed everything.
        val capacityNmm = ACIColumn(cover, sbc = true)
            .biaxialCapacityAtDemand(fcu, fy, b, h, bars, Pu * 1000.0, abs(Mx) * 1.0e6, abs(My) * 1.0e6)
            ?: return notAssessed(
                "SBC 304 10.5.1.1: the biaxial check did not run because no neutral-axis orientation of this " +
                    "section reaches phiPn = $Pu kN, so the contour has no capacity to compare the demand with."
            )
        val capacity = capacityNmm / 1.0e6 // kN.m
        val demand = hypot(Mx, My)
        // The ratio comes from the shared guarded helper rather than an inline division: a utilization decided by a
        // division written in place is the family no_inline_utilization_divisions.py counts, and a non-positive or
        // non-finite capacity cannot produce a ratio at all - it is not a ratio of infinity, it is no ratio.
        val utilization = UtilizationDisplay.demandOverCapacity(demand, capacity) ?: Double.POSITIVE_INFINITY
        return BiaxialCheckResult(
            interactionFactor = utilization,
            isSafe = demand <= capacity,
            formula = ("SBC 304 10.5.1.1 with 10.5.2.1: %.1f kN.m capacity at phiPn = Pu = %.0f kN, from the " +
                "section's interaction contour at the demand's own direction (strain compatibility, phi from the " +
                "extreme tension strain); demand %.1f kN.m").format(capacity, Pu, demand)
        )
    }

    /**
     * حساب طول التطوير المُعدل للأسياخ المطلية بالإيبوكسي
     * الأسياخ المطلية بالإيبوكسي تحتاج طول تطوير أكبر (ACI 318 25.4.2.3)
     *
     * SBC 304 Section 12 / ACI 318 25.4.2.3:
     * ld_e = 1.5 × ld (للأسياخ المطلية بالإيبوكسي مع غطاء < 3db أو تباعد < 6db)
     *
     * @param barDiameter قطر السيخ (mm)
     * @param fy إجهاد الخضوع (MPa)
     * @param cover الغطاء الخرساني (mm)
     * @param isEpoxyCoated هل السيخ مطلّي بالإيبوكسي
     * @param isSeismicZone هل في منطقة زلزالية
     * @return طول التطوير (mm)
     */
    fun getEpoxyCoatedDevelopmentLength(
        barDiameter: Double,
        fy: Double,
        cover: Double,
        isEpoxyCoated: Boolean = true,
        isSeismicZone: Boolean = false,
        fcu: Double = 40.0
    ): Double {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("barDiameter", barDiameter)
        InputGuard.positive("fy", fy)
        InputGuard.positive("cover", cover)
        InputGuard.positive("fcu", fcu)

        val ldBase = calculateDevelopmentLength(barDiameter, fy, cover, isSeismicZone, fcu = fcu)

        if (!isEpoxyCoated) return ldBase

        // ACI 25.4.2.3: معامل التعديل للأسياخ المطلية
        // α = 1.5 إذا الغطاء < 3db أو التباعد < 6db
        // α = 1.2 في الحالات الأخرى
        val coatingFactor = if (cover < 3.0 * barDiameter) {
            1.5
        } else {
            1.2
        }

        return ldBase * coatingFactor
    }

    // =========================================================================
    // 7. فحص القص الاختراقي (Punching Shear)
    // =========================================================================

    /**
     * فحص القص الاختراقي حسب SBC 304 / ACI 318 Section 22.6
     *
     * إجهاد القص المطبق: vu = Vu / (bo × d)
     * قدرة القص: vc = 0.33 × λ × √fc'  (ACI 22.6.5.2)
     *            أو vc = min(0.17 + 0.33×β, 0.083×(2+β), 0.33) × λ × √fc'
     *            حيث β = نسبة الأبعاد
     *
     * تعديلات SBC الزلزالية:
     * - زيادة في إجهاد القص التصميمي في المفاصل الزلزالية
     *
     * @param type نوع العمود
     * @param pu الحمل المحوري التصميمي (kN)
     * @param fcPrime مقاومة الأسطوانة (MPa)
     * @param hasCap هل يوجد رأس عمود
     * @param isSeismicZone هل في منطقة زلزالية
     * @param slabDepth سمك البلاطة (mm) — افتراضي 250mm
     * @return PunchingCheckResult
     */
    fun checkPunching(
        type: ColumnType,
        pu: Double,
        fcPrime: Double,
        hasCap: Boolean,
        columnPlacement: ColumnPlacement,
        isSeismicZone: Boolean = false,
        /**
         * The thickness of the slab this column punches through, mm. Null when the page did not collect one, and the
         * check then reports that it was not evaluated rather than computing on a default: a capacity formed on a slab
         * nobody entered looks exactly like the design's own number.
         */
        slabDepth: Double? = null,
        slabBarDiameterMm: Double? = null,
        /** The design's own cover, so the slab is not given a cover of its own invention. */
        coverMm: Double = SBC_COVER_NORMAL
    ): PunchingCheckResult {
        if (slabDepth == null) {
            return PunchingCheckResult(
                appliedShear = pu, capacity = 0.0, isSafe = false, hasCap = hasCap, criticalPerimeter = 0.0,
                assessed = false,
                note = "Not evaluated: the slab depth was not entered. The punching check needs the thickness of the " +
                    "slab this column passes through, and this page asks for it; no capacity is computed on a default."
            )
        }
        // العمق الفعال للبلاطة
        val d = slabDepth - coverMm - PunchingSlabBar.halfBarMm(slabBarDiameterMm)

        // المحيط الحرج عند d/2 من وجه العمود (ACI 22.6.4)
        // An edge or corner column whose distance to the free edge was not entered has no perimeter to build: the
        // check is reported as not evaluated with the reason, never run on an assumed geometry.
        if (columnPlacement.missingOffset) {
            return PunchingCheckResult(
                appliedShear = pu, capacity = 0.0, isSafe = false, hasCap = hasCap, criticalPerimeter = 0.0,
                assessed = false,
                note = "Not evaluated: this is an " + columnPlacement.position.name.lowercase() +
                    " column and the clear distance from its face to the free edge was not entered, so the critical perimeter at d/2 cannot be built."
            )
        }
        val (sideA, sideB) = when (type) {
            is ColumnType.Rectangular -> type.width to type.depth
            is ColumnType.Circular -> type.diameter to type.diameter
            else -> sqrt(type.getGrossArea()).let { it to it }
        }
        val fullCriticalPerimeter = when (type) {
            is ColumnType.Rectangular -> {
                val c1 = type.width
                val c2 = type.depth
                2.0 * (c1 + c2 + 2.0 * d) // محيط مستطيل عند d/2
            }
            is ColumnType.Circular -> {
                PI * (type.diameter + d)
            }
            else -> {
                4.0 * (sqrt(type.getGrossArea()) + d)
            }
        }
        val criticalPerimeter = PunchingPerimeter.truncated(fullCriticalPerimeter, sideA, sideB, d, columnPlacement)

        // إجهاد القص المطبق (ACI 22.6.4.2)
        // vu = Vu / (bo × d)
        val Vu = pu * 1000.0 // N
        val appliedShearStress = Vu / (criticalPerimeter * d) // MPa

        // قدرة قص الاختراق (ACI 22.6.5.2)
        // vc = 0.33 × λ × √fc'  (للأعمدة بدون رأس)
        // أو نستخدم أكثر الصيغ تحفظاً
        val lambda = 1.0 // عادي الخرسانة (Normal weight)
        val beta = when (type) {
            is ColumnType.Rectangular -> max(type.width, type.depth) / min(type.width, type.depth)
            is ColumnType.Circular -> 1.0
            else -> 1.0
        }

        // Table 22.6.5.2 row (b): vc = 0.17 × (1 + 2/β) × λ × √fc'
        val vc1 = 0.17 * (1.0 + 2.0 / beta) * lambda * sqrt(fcPrime)

        // Table 22.6.5.2 row (c): vc = 0.083 × (αs × d/bo + 2) × λ × √fc'
        // BUG FIX: αs based on column position per ACI 22.6.5.2
        // Interior=40, Edge=30, Corner=20. Default to interior (most common).
        val alphaS = columnPlacement.position.aciAlphaS  // 22.6.5.3: 40 interior, 30 edge, 20 corner
        val vc2 = 0.083 * (alphaS * d / criticalPerimeter + 2.0) * lambda * sqrt(fcPrime)

        // Table 22.6.5.2 row (a): vc = 0.33 × λ × √fc'
        val vc3 = 0.33 * lambda * sqrt(fcPrime)

        val vc = minOf(vc1, vc2, vc3) // نأخذ الأصغر (الأكثر تحفظاً)

        // معامل التعديل لرأس العمود
        val capFactor = if (hasCap) {
            // رأس العمود يزيد المحيط الحرج ويقلل الإجهاد
            val capDepth = 200.0 // سمك رأس العمود الافتراضي
            val capPerimeter = when (type) {
                is ColumnType.Rectangular -> 2.0 * (type.width + capDepth + 2.0 * (d + capDepth))
                is ColumnType.Circular -> PI * (type.diameter + 2.0 * capDepth + d)
                else -> 4.0 * (sqrt(type.getGrossArea()) + 2.0 * capDepth + d)
            }
            // قدرة محسنة مع رأس العمود
            (criticalPerimeter * d + capPerimeter * capDepth) / (criticalPerimeter * d)
        } else {
            1.0
        }

        // No seismic reduction factor per SBC 304/ACI 318 — removed unfounded 0.85 factor
        val seismicFactor = 1.0

        val designCapacity = vc * capFactor * seismicFactor
        val capacityForce = designCapacity * criticalPerimeter * d / 1000.0 // kN

        return PunchingCheckResult(
            appliedShear = pu,
            capacity = capacityForce,
            isSafe = appliedShearStress <= designCapacity,
            hasCap = hasCap,
            criticalPerimeter = criticalPerimeter,
            // The card prints this beside the capacity: the slab thickness the check was formed on, and the cover and
            // half bar the effective depth came from, neither of which a reader could otherwise see.
            note = PunchingPerimeter.note(columnPlacement, d) +
                " Slab depth entered: ${"%.0f".format(slabDepth)} mm; d = slab depth - ${"%.0f".format(coverMm)} mm " +
                PunchingSlabBar.sentence(slabBarDiameterMm) +
                " That ${"%.0f".format(coverMm)} mm is the COLUMN's cover: this page collects no cover for the slab, " +
                "and a column's cover is not a slab's. Stated rather than changed - a column's cover is at least a " +
                "slab's at every exposure in Table 20.6.1.3.1, so d is short and the capacity is on the conservative " +
                "side of the check it stands in for."
        )
    }

    // =========================================================================
    // 8. تفاصيل التسليح (SBC 304 Section 10.7.6)
    // =========================================================================

    /**
     * حساب تفاصيل الكانات حسب SBC 304 Section 10.7.6 / ACI 25.7.2
     *
     * قطر الكانات:
     * - ≥ #3 (10mm) للأسياخ حتى #10 (32mm)
     * - ≥ #4 (12mm) للأسياخ #11 (36mm) وأكبر
     *
     * التباعد:
     * - min(16×db_longitudinal, 48×db_tie, b, h, 300mm)
     * - في منطقة المفصل اللدن: min(d/4, 6×db, 100mm)
     *
     * @param mainBarDiameter قطر السيخ الرئيسي (mm)
     * @param columnWidth عرض العمود (mm)
     * @param columnDepth عمق العمود (mm)
     * @param isSeismicZone هل في منطقة زلزالية
     * @return SBCReinforcementDetails
     */
    fun getReinforcementDetails(
        mainBarDiameter: Double,
        columnWidth: Double,
        columnDepth: Double,
        isSeismicZone: Boolean = false
    ): SBCReinforcementDetails {
        // ===== قطر الكانات (SBC 10.7.6.2) =====
        val tiesDiameter = if (mainBarDiameter <= 32.0) 10.0 else 12.0

        // ===== التباعد العادي (SBC 10.7.6.3) =====
        val s1 = 16.0 * mainBarDiameter
        val s2 = 48.0 * tiesDiameter
        val s3 = columnWidth
        val s4 = columnDepth
        val s5 = 300.0
        val normalSpacing = minOf(s1, s2, s3, s4, s5)

        // ===== التباعد في منطقة المفصل اللدن (إذا زلزالي) =====
        // 18.7.5.3: least of a quarter of the minimum dimension, 6 x the smallest longitudinal bar and so; so is taken
        // at its 100 mm floor because hx is not an input here
        val seismicSpacing = if (isSeismicZone) {
            confinementSpacingMm(min(columnWidth, columnDepth), mainBarDiameter)
        } else {
            normalSpacing
        }

        // ===== عدد الأسياخ الدنيا لكل وجه (SBC 10.7.2.1) =====
        // يجب ألا يقل عدد الأسياخ عن 4 للأعمدة المربوطة
        val minBarsPerFace = if (isSeismicZone) 3 else 2

        // ===== الأقطار المتاحة في السوق السعودي =====
        val availableKsaDiameters = KSA_BAR_DIAMETERS.map { it.toInt() }

        // ===== هوك الكانات =====
        // Table 25.3.2: the straight extension of a 135 degree hook is the greater of 6db and 75 mm, with no condition
        val hookExtension = max(6.0 * tiesDiameter, 75.0)
        val seismicHookExtension = hookExtension

        return SBCReinforcementDetails(
            tiesDiameter = tiesDiameter,
            normalSpacing = normalSpacing,
            seismicSpacing = seismicSpacing,
            minBarsPerFace = minBarsPerFace,
            hookExtension = hookExtension,
            seismicHookExtension = seismicHookExtension,
            availableKsaDiameters = availableKsaDiameters,
            codeReference = CodeReference.SBC.COLUMN_TIES
        )
    }

    // =========================================================================
    // دوال مساعدة داخلية
    // =========================================================================

    /**
     * حساب القدرة المحورية التصميمية حسب SBC 304 / ACI 318
     * Pn = 0.85 × fc' × (Ag - Ast) + fy × Ast
     * φPn = φ × Pn
     *
     * @param fcu مقاومة المكعب (MPa)
     * @param fy إجهاد الخضوع (MPa)
     * @param columnType نوع العمود
     * @param Ag المساحة الكلية (mm²)
     * @param isSpiral هل حلزوني
     * @param As مساحة التسليح (mm²) — إذا صفر يستخدم 1% من Ag
     */
    private fun calculateAxialCapacity(
        fcu: Double,
        fy: Double,
        columnType: ColumnType,
        Ag: Double,
        isSpiral: Boolean,
        As: Double = 0.0
    ): Double {
        val fcPrime = 0.8 * fcu
        val phi = if (isSpiral) PHI_SPIRAL else PHI_TIED
        val alpha = if (isSpiral) 0.85 else 0.80 // SBC 304 / ACI 22.4.2.1 and Table 22.4.2.1 Pn,max limit
        val ast = if (As > 0.0) As.coerceAtMost(Ag * 0.08) else 0.01 * Ag

        // SBC/ACI: Pn = 0.85×fc'×(Ag-Ast) + fy×Ast
        val concreteCapacity = 0.85 * fcPrime * (Ag - ast)
        val steelCapacity = fy * ast
        val nominalCapacity = concreteCapacity + steelCapacity

        return phi * alpha * nominalCapacity / 1000.0 // kN
    }

    /**
     * حساب قدرة العزم التقريبية للعمود
     * Mn = As × fs × jd / φ (حساب مبسط)
     */
    private fun calculateMomentCapacity(
        columnType: ColumnType,
        fcPrime: Double,
        fy: Double,
        As: Double,
        isSpiral: Boolean,
        phi: Double,
        cover: Double,
        isYDirection: Boolean = false,
        /** The bar the design prints, mm: the depth and d' are measured to the centroid of the bar. */
        barDiameterMm: Double = 18.0
    ): Double {
        val (b, h) = getColumnDimensions(columnType)
        val dPrime = cover + 10.0 + barDiameterMm / 2.0
        val effectiveDepth = if (isYDirection && columnType is ColumnType.Rectangular) {
            columnType.width - dPrime
        } else {
            h - dPrime
        }
        val leverArm = (effectiveDepth - dPrime).coerceAtLeast(effectiveDepth * 0.5)

        // حساب عمق المحور المحايد عند التوازن
        val epsilonY = fy / ES
        val cb = effectiveDepth * EPSILON_CU / (EPSILON_CU + epsilonY)

        // β1
        val beta1 = if (fcPrime <= 28.0) {
            BETA_1_DEFAULT
        } else {
            (0.85 - 0.05 * ((fcPrime - 28.0) / 7.0)).coerceAtLeast(0.65)
        }

        val a = beta1 * cb

        // قوة ضغط الخرسانة
        val Cc = 0.85 * fcPrime * a * b
        // إجهاد الحديد (عند التوازن = fy)
        val T = fy * As

        // العزم حول مركز الضغط
        val Mn = T * (effectiveDepth - a / 2.0) / 1e6 // kN.m

        return phi * Mn
    }

    /**
     * SBC 304 6.6.4.4.3, read in the code file: "For nonsway members, k shall be permitted to be taken as
     * 1.0, and for sway members, k shall be at least 1.0." The code tabulates nothing by end condition.
     *
     * So k is 1.0 and the end conditions can only raise it: the shared end-condition factor stands above that floor
     * for a free end (2.0), which is the one case where the app's own factor is larger than the clause's floor. A
     * free or partly free column is a sway case whose k a frame analysis would give; this engine does not perform
     * that analysis, so it holds the larger of the floor and the end-condition factor rather than inventing a value.
     *
     * What this replaces was the app's own invention, with no clause behind it: FIXED/FIXED 0.65, PINNED/FIXED and
     * FIXED/PINNED 0.80, the average of the two end factors times 0.95 for a partial fixity. Those numbers were
     * stated as "SBC adjustments" in a comment; SBC 304 carries no such table. They were also the permissive
     * direction - a k below 1.0 understates the slenderness and so the moment magnification.
     */
    private fun getSBCEffectiveLengthFactor(endConditions: ColumnEndConditions): Double {
        val kTop = endConditions.topCondition.effectiveLengthFactor
        val kBottom = endConditions.bottomCondition.effectiveLengthFactor
        return max(1.0, max(kTop, kBottom))
    }

    /**
     * حساب نصف القطر الدوراني (Radius of Gyration)
     * r = √(I/A)
     * للمستطيل: r = min(b,h) / √12
     * للدائرة: r = D/4
     */
    private fun calculateRadiusOfGyration(columnType: ColumnType): Double {
        return when (columnType) {
            is ColumnType.Rectangular -> min(columnType.width, columnType.depth) / sqrt(12.0)
            is ColumnType.Circular -> columnType.diameter / 4.0
            is ColumnType.LShaped -> columnType.thickness / sqrt(12.0)
            is ColumnType.TShaped -> columnType.webWidth / sqrt(12.0)
            is ColumnType.Composite -> min(columnType.concreteWidth, columnType.concreteDepth) / sqrt(12.0)
            is ColumnType.Tubular -> (columnType.outerDiameter + columnType.innerDiameter) / 8.0
        }
    }

    /**
     * استخراج أبعاد العمود (عرض، عمق)
     */
    private fun getColumnDimensions(columnType: ColumnType): Pair<Double, Double> {
        return when (columnType) {
            is ColumnType.Rectangular -> columnType.width to columnType.depth
            is ColumnType.Circular -> columnType.diameter to columnType.diameter
            is ColumnType.LShaped -> {
                val side = sqrt(columnType.getGrossArea())
                side to side
            }
            is ColumnType.TShaped -> {
                val side = sqrt(columnType.getGrossArea())
                side to side
            }
            is ColumnType.Composite -> columnType.concreteWidth to columnType.concreteDepth
            is ColumnType.Tubular -> columnType.outerDiameter to columnType.outerDiameter
        }
    }

    /**
     * الحصول على أقل بُعد للعمود
     */
    private fun getMinimumDimension(columnType: ColumnType): Double =
        com.civileg.app.domain.calculations.column.Chapter18ColumnLimits.minimumDimensionOf(columnType)

    /**
     * حساب طول التطوير (Development Length) حسب SBC 304 Section 12 / ACI 318 Chapter 25
     *
     * ld = (fy × ψt × ψe × ψs) / (1.1 × λ × √fc') × db
     *
     * معاملات التعديل:
     * - ψt = 1.3 (أسياخ علوية)
     * - ψe = 1.0 (غير مطلية) أو 1.5/1.2 (مطلية بالإيبوكسي)
     * - ψs = 0.8 (أسياخ قطر ≤ 19mm)
     * - λ = 1.0 (خرسانة عادية)
     *
     * @param barDiameter قطر السيخ (mm)
     * @param fy إجهاد الخضوع (MPa)
     * @param cover الغطاء (mm)
     * @param isSeismic هل في منطقة زلزالية
     * @return طول التطوير (mm)
     */
    private fun calculateDevelopmentLength(
        barDiameter: Double,
        fy: Double,
        cover: Double,
        isSeismic: Boolean = false,
        fcu: Double = 40.0
    ): Double {
        // BUG FIX: compute actual fc' from fcu instead of hardcoded 30.0
        val fcPrime = 0.8 * fcu

        // معاملات التعديل (ACI 25.4.2.4)
        val psiT = 1.0  // أسياخ سفلية (ليست علوية)
        val psiE = 1.0  // غير مطلية
        // Table 25.4.2.4: the size factor is 0.8 for Dia 20 and smaller bars, so a Dia 20 bar takes it and a Dia 22 does not.
        val psiS = if (barDiameter <= 20.0) 0.8 else 1.0
        val lambda = 1.0 // خرسانة عادية الوزن

        // ACI 25.4.2.2: ld = (fy × ψt × ψe × ψs) / (1.1 × λ × √fc') × db
        val ldBasic = (fy * psiT * psiE * psiS) / (1.1 * lambda * sqrt(fcPrime)) * barDiameter

        // حد أدنى (ACI 25.4.2.3)
        val ldMin = max(300.0, 12.0 * barDiameter)

        val ld = max(ldBasic, ldMin)

        // في المناطق الزلزالية: قاعدة التطبيق، ولا مادة في المطبوع تقولها
        // The seismic development length is the app rule max(1.25 ld, 16 db). No clause in the print states it:
        // 1.25 ld appears once, at 18.10.2.3(b), under reinforcement in STRUCTURAL WALLS, and 16 db appears only
        // as a spacing or tie limit (9.7.6.4.3, 10.7.6.1.3, 22.6.7.1, 23.6.3.1, 25.7.2.1), never as a
        // development length. This label used to read 18.7.4.3, which is the lap-location clause this same file
        // cites correctly further up. A cite that resolves to the wrong subject is harder to catch than one that
        // resolves to nothing: the reader has to open a real clause to discover it says something else.
        // Recorded as the app's rule in docs/CLAUSE_LOG.md SC-01 to SC-03, with no clause number printed.
        return if (isSeismic) {
            max(ld * 1.25, 16.0 * barDiameter)
        } else {
            ld
        }
    }

    /**
     * تحليل المخزون المتاح
     */
    private fun analyzeInventory(
        result: ReinforcementResult,
        height: Double,
        inventory: RebarInventory,
        cover: Double
    ): InventoryAnalysisResult {
        val analyzer = AnalyzeRebarInventory()
        return analyzer.analyze(
            result.astRequired,
            result.numberOfBars * height,
            inventory,
            DesignCode.SBC,
            height,
            cover
        )
    }

    // =========================================================================
    // تنفيذ واجهة ColumnDesign (التفويض إلى SBCColumn)
    // =========================================================================

    override fun calculateAxialCapacity(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        loadCombination: LoadCombination,
        /**
         * ACI 318 and SBC 304 have no per-position table for the maximum longitudinal steel: 10.6.1.1 and 10.6.1.1 give a
         * flat 0.08 Ag (0.06 Ag in a special moment frame column). The argument is on the interface so that every caller
         * has to say where the column sits; on this path it changes nothing, and that is the record of why it is here.
         */
        position: com.civileg.app.domain.calculations.ColumnPosition
    ): Double {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("reinforcementArea", reinforcementArea)
        InputGuard.notNull("loadCombination", loadCombination)

        return baseDesign.calculateAxialCapacity(fcu, fy, width, depth, reinforcementArea, loadCombination, position)
    }

    override fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination
    ): ReinforcementResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("axialLoad", axialLoad)
        InputGuard.nonNegative("momentX", momentX)
        InputGuard.nonNegative("momentY", momentY)
        InputGuard.notNull("loadCombination", loadCombination)

        return baseDesign.calculateReinforcement(fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination)
    }

    override fun getMinReinforcementRatio(): Double = 0.01  // SBC 304 10.6.1.1: at least 0.01 Ag
    /**
     * The longitudinal steel ratio against the maximum for this member, with the clause that sets it.
     *
     * A special moment frame column is capped at 0.06Ag by 18.7.4.1 and every other column at 0.08Ag by 10.6.1.1, so
     * the same section can pass on one page and fail on the other unless both read the mode the same way: the general
     * page keys it on the seismic switch, and so does this.
     */
    internal fun steelRatioCheck(agMm2: Double, astProvidedMm2: Double, isSeismicZone: Boolean): SteelRatioCheck {
        val limit = if (isSeismicZone) 0.06 else 0.08
        val clause = if (isSeismicZone)
            "SBC 304 18.7.4.1, column of a special moment frame: Ast at least 0.01Ag and not more than 0.06Ag"
        else
            "SBC 304 10.6.1.1: Ast at least 0.01Ag and not more than 0.08Ag"
        val ratio = if (agMm2 > 0.0) astProvidedMm2 / agMm2 else 0.0
        return SteelRatioCheck(
            ratioPercent = ratio * 100.0,
            limitPercent = limit * 100.0,
            clause = clause,
            isSafe = ratio <= limit + 1e-9
        )
    }

    override fun getMaxReinforcementRatio(): Double = 0.08 // SBC 304 10.6.1.1: not over 0.08 Ag (0.06 Ag in a special moment frame column, 18.7.4.1)
    override fun getMinSpacing(): Double = 40.0
    override fun getMaxSpacing(): Double = 300.0            // SBC 10.7.6: min(16db, 48dt, b, h, 300)
    override fun getMinCover(): Double = SBC_COVER_NORMAL
}

// =========================================================================
// أنواع بيانات إضافية خاصة بـ SBC
// =========================================================================

/**
 * نتيجة فحص المتطلبات الزلزالية
 */
data class SeismicCheckOutput(
    val warnings: List<String>,
    val codeNotes: List<String>
)

/**
 * نتيجة تصميم حصر التسليح الزلزالي
 */
data class SeismicConfinementResult(
    val hoopSpacingHingeZone: Double,     // mm — تباعد الكانات في منطقة المفصل اللدن
    val confinementZoneLength: Double,    // mm — طول منطقة الحصر
    val numHingeTies: Int,                // عدد الكانات في منطقة المفصل اللدن
    val spacingOutsideHinge: Double,      // mm — التباعد خارج منطقة المفصل اللدن
    val requiredCrossTies: Int,           // عدد الكانات المتقاطعة المطلوبة
    val developmentLength: Double,        // mm — طول التطوير
    val warnings: List<String>,
    val codeNotes: List<String>
)

/**
 * نقطة على منحنى التفاعل (P-M Interaction Diagram)
 */
data class InteractionDiagramPoint(
    val pn: Double,               // kN — القوة المحورية الإسمية
    val mn: Double,               // kN.m — العزم الإسمي
    val phiPn: Double,            // kN — القوة المحورية التصميمية
    val phiMn: Double,            // kN.m — العزم التصميمي
    val neutralAxisDepth: Double, // mm — عمق المحور المحايد
    val epsilonTension: Double,   // انفعال الشد
    val phi: Double               // معامل الاختزال عند هذه النقطة
)

/**
 * تفاصيل التسليح حسب SBC 304
 */
data class SBCReinforcementDetails(
    val tiesDiameter: Double,           // mm
    val normalSpacing: Double,          // mm
    val seismicSpacing: Double,         // mm
    val minBarsPerFace: Int,            // أقل عدد أسياخ لكل وجه
    val hookExtension: Double,          // mm — طول الامتداد للكانة العادية
    val seismicHookExtension: Double,   // mm — طول الامتداد للكانة الزلزالية
    val availableKsaDiameters: List<Int>, // أقطار متاحة في السوق السعودي
    val codeReference: String           // مرجع الكود
)