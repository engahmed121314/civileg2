package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطات المتقدم حسب الكود السعودي SBC 304
 * Advanced Slab Design per Saudi Building Code 304-2018
 *
 * SBC 304 is based on ACI 318 with Saudi-specific modifications:
 * - f'c = 0.8 x fcu (cube-to-cylinder, same as ACI 318)
 * - Enhanced cover requirements for hot/arid climate
 * - Saudi market bar diameters: 14, 16, 20, 25, 32 mm
 * - Seismic requirements per SBC 304-CR-2018 Chapter 18: 18.12 for a slab acting as a diaphragm,
 *   18.14 for a member not designated as part of the seismic-force-resisting system
 * - Hot climate crack width and deflection factors
 *
 * المراجع:
 * - SBC 304 البند 8 (البلاطات)
 * - SBC 304 البند 8.10 (طريقة التصميم المباشر)
 * - SBC 304 البند 8.4 (البلاطات المقلوبة/البردورية)
 * - SBC 304 البند 21 (متطلبات الزلازل)
 * - SBC 304 البند 8.6 (الثقب)
 * - SBC 304 الجدول 8.10.2.2 (توزيع العزوم)
 */
class SBCAdvancedSlab {

    companion object {
        // SBC 304 Strength Reduction Factors (Bond 9.3)
        private const val PHI_FLEXURE = 0.90
        private const val PHI_SHEAR = 0.75

        // SBC 304-8.4: Minimum reinforcement ratio (equals ACI 7.6.1.1)
        private const val MIN_REIN_RATIO = 0.0018

        /** Said on every result: the typed strength is f'c under SBC and fcu under ECP. */
        private const val STRENGTH_BASIS_NOTICE =
            "قوة الخرسانة: الرقم المدخل يُقرأ كقوة أسطوانية f'c كما هو في الكود السعودي، وكقوة مكعبة fcu في الكود المصري — تغيير الكود يعيد تفسير نفس الرقم / " +
                "Concrete strength: the entered number is read as the cylinder strength f'c as entered under SBC, and as the cube strength fcu under ECP - switching the code reinterprets the same number"

        // SBC 304 Material Conversion: f'c = 0.67 x fcu / gamma_c
        private const val GAMMA_C = 1.5

        // SBC 304 Cover requirements (mm) — البند 8.2, Table 8.2
        private const val COVER_NORMAL = 20.0      // Interior not exposed to weather (SBC 304 §7.7)
        private const val COVER_COASTAL = 65.0     // Corrosive / coastal zones
        private const val COVER_SEVERE = 75.0      // Severe / chemical exposure

        // Saudi market bar diameters (mm) — standard in Saudi construction
        val SAUDI_BAR_DIAMETERS = listOf(14.0, 16.0, 20.0, 25.0, 32.0)

        // Hot climate factors — SBC modification for Saudi environment
        /** Hot-climate deflection multiplier, an engineer's choice with no clause behind it. The page starts its
         *  input at this value and the engine applies it when a caller names no factor, so no caller loses the
         *  multiplier by omission; a caller that wants no adjustment passes 1.0 and the result prints x1.00. */
        const val DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR = 1.15

        // SBC 304-CR-2018 18.12.7.1: the minimum reinforcement ratio for diaphragms follows 24.4, and
        // reinforcement spacing each way in floor or roof systems shall not exceed 450 mm.
        private const val SEISMIC_MAX_BAR_SPACING = 450.0         // mm, SBC 304-CR-2018 18.12.7.1

        /** SBC 304-CR-2018 24.4 (Table 24.4.3.2) shrinkage and temperature ratio of the GROSS area, which
         *  18.12.7.1 makes the diaphragm minimum: 0.0020 for fy below 420, otherwise the greater of
         *  0.0018 x 420/fy and 0.0014. */
        fun diaphragmMinRatio(fy: Double): Double =
            if (fy < 420.0) 0.0020 else maxOf(0.0018 * 420.0 / fy, 0.0014)

        /** SBC 304-CR-2018 18.12.7.1(b) allows 450 mm each way in floor and roof systems, and 24.4.3.3
         *  limits shrinkage and temperature reinforcement spacing to the lesser of 4h and 300 mm. The
         *  same bars carry both duties, so both limits bind and the smaller governs. On a 200 mm slab
         *  that is 300 mm, not the 450 mm 18.12.7.1(b) alone would allow. */
        fun diaphragmMaxSpacing(slabThickness: Double): Double =
            minOf(SEISMIC_MAX_BAR_SPACING, 4.0 * slabThickness, 300.0)

        // SBC 304 Flat plate minimum thickness (mm) — Table 8.3.1.1
        private const val FLAT_PLATE_MIN_THICKNESS = 200.0
        private const val RIB_MIN_WIDTH = 100.0                   // mm, SBC 304-8.12
        private const val RIB_MAX_SPACING = 900.0                 // mm center-to-center
        private const val TOPPING_MIN_THICKNESS = 50.0            // mm

        // SBC 304-8.6: Punching shear
        private const val BETA_1_DEFAULT = 0.85                   // for fc' <= 28 MPa

        // SBC Fire resistance — minimum thickness for 1hr/2hr fire rating
        private const val FIRE_1HR_MIN_THICKNESS = 150.0
        private const val FIRE_2HR_MIN_THICKNESS = 200.0

    }

    /**
     * Exposure classification for SBC 304 cover determination
     * تصنيف التعرض لتحديد الغطاء الخرساني حسب SBC 304
     */
    enum class ExposureClass(val displayNameAr: String, val displayNameEn: String, val cover: Double) {
        NORMAL("عادي", "Normal (Interior)", COVER_NORMAL),
        COASTAL("ساحلي", "Coastal / Corrosive", COVER_COASTAL),
        SEVERE("شديد", "Severe / Chemical", COVER_SEVERE);

        companion object {
            fun fromString(value: String): ExposureClass =
                entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: NORMAL
        }
    }

    /**
     * تصميم شامل للبلاطة حسب SBC 304
     */
    fun designSlab(
        slabType: SlabType,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        inventory: RebarInventory? = null,
        loadCombination: LoadCombination = LoadCombination.DEAD_LIVE,
        isCorrosiveEnvironment: Boolean = false,
        hotClimateDeflectionFactor: Double = DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR,
        /**
         * SBC 304 Table 5.3.1 note 1 to Eq 5.3.1b: use 1.2D + 1.6L instead of 1.4D + 1.7L. Off by default,
         * because the note applies only when a special inspection professional is employed and approved by
         * the authority having jurisdiction, and nothing on the page records that. Turning it on prints the
         * note and its condition with the load row. No screen offers it, by design: the app cannot verify that
         * fact about the project, and a UI for it would have to record who approved it, not a tick box.
         */
        specialInspection: Boolean = false
    ): AdvancedSlabResult {
        InputGuard.positive("hotClimateDeflectionFactor", hotClimateDeflectionFactor)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("slabType", slabType)

        // SBC 304 Table 5.3.1 per load, not one averaged factor: (dead + live) x 1.55 was neither Eq 5.3.1a
        // nor 5.3.1b, it was over on a dead-heavy slab and under on a live-heavy one, because the right
        // combined factor depends on the D/L ratio. The same row the six kinds print is prepended to the notes.
        val ld = SBCSlabCommon.loads(deadLoad, liveLoad, loadCombination, specialInspection)
        val totalLoad = ld.wu
        val exposure = if (isCorrosiveEnvironment) ExposureClass.COASTAL else ExposureClass.NORMAL

        val defaultSupports = SlabSupportConditions(EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED)

        return when (slabType) {
            is SlabType.FlatPlate -> designFlatPlate(fcu, fy, slabType.thickness, slabType.panelLength * 1000.0, slabType.panelWidth * 1000.0, slabType.columnSize, totalLoad, exposure, hotClimateDeflectionFactor = hotClimateDeflectionFactor).withLoadRow(ld.text).withStrengthNotice()
            is SlabType.FlatSlab -> designFlatSlabWithDropPanels(fcu, fy, slabType.thickness, slabType.dropPanelThickness, slabType.dropPanelSize, slabType.panelLength * 1000.0, slabType.panelWidth * 1000.0, slabType.columnSize, totalLoad, exposure).withLoadRow(ld.text).withStrengthNotice()
            is SlabType.Hordi -> designOneWayHordiSlab(fcu, fy, slabType.totalThickness, slabType.ribWidth, slabType.ribSpacing, slabType.blockWidth, slabType.blockHeight, slabType.span * 1000.0, slabType.supportConditions, totalLoad, exposure, hotClimateDeflectionFactor = hotClimateDeflectionFactor).withLoadRow(ld.text).withStrengthNotice()
            is SlabType.Waffle -> com.civileg.app.domain.calculations.base.SBCWaffleReview.advanced(slabType, fcu, fy, false)
            is SlabType.Solid -> SBCSolidSlabKind.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, exposure.cover, specialInspection).withStrengthNotice()
            // One-way: the engine reads only the entered inputs. fcu is the f'c cylinder strength for this kind (no cube conversion), as on the solid slab page.
            is SlabType.OneWay -> SBCOneWaySlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, exposure.cover, specialInspection).withStrengthNotice()
            is SlabType.TwoWay -> SBCTwoWaySlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, exposure.cover, specialInspection).withStrengthNotice()
            is SlabType.PostTensioned -> SBCPostTensionedSlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, exposure.cover, specialInspection).withStrengthNotice()
            is SlabType.Precast -> SBCPrecastSlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, exposure.cover, specialInspection).withStrengthNotice()
        }
    }

    /** The factored-load row, first in the notes: the same sentence the six kinds print. */
    private fun AdvancedSlabResult.withLoadRow(row: String): AdvancedSlabResult =
        copy(codeNotes = listOf(row) + codeNotes)

    /**
     * The strength-basis notice, first in the notes: the same field is read as the cylinder strength f'c
     * under SBC and as the cube strength fcu under ECP, so switching the code reinterprets the number the
     * user already typed. Said on every SBC slab result, because nothing else on the page says it.
     */
    private fun AdvancedSlabResult.withStrengthNotice(): AdvancedSlabResult =
        copy(codeNotes = listOf(STRENGTH_BASIS_NOTICE) + codeNotes)

    /**
     * Cantilever slab kind of the advanced page (there is no SlabType for it, so it has its own entry point). fcu is the f'c cylinder strength as entered.
     * It replaces the old designCantileverSlab (deleted: L/8 thickness limit instead of L/10, a no-op balcony flag, an invented development length).
     */
    fun designCantileverKind(
        thickness: Double, cantileverLength: Double, backSpan: Double, width: Double,
        fcu: Double, fy: Double, deadLoad: Double, liveLoad: Double,
        loadCombination: LoadCombination = LoadCombination.DEAD_LIVE,
        isCorrosiveEnvironment: Boolean = false,
        specialInspection: Boolean = false
    ): AdvancedSlabResult {
        val exposure = if (isCorrosiveEnvironment) ExposureClass.COASTAL else ExposureClass.NORMAL
        return SBCCantileverSlab.design(thickness, cantileverLength, backSpan, width, fcu, fy, deadLoad, liveLoad, loadCombination, exposure.cover, specialInspection).withStrengthNotice()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. FLAT PLATE DESIGN — SBC 304 §8
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * تصميم البلاطة المسطحة (Flat Plate) حسب SBC 304 البند 8.10
     * Direct Design Method with column strip / middle strip moment distribution
     *
     * @param fcu Cube compressive strength (MPa)
     * @param fy Steel yield strength (MPa)
     * @param slabThickness Total slab thickness (mm)
     * @param panelLength Long panel dimension (mm)
     * @param panelWidth Short panel dimension (mm)
     * @param columnSize Column side dimension (mm) — assumed square
     * @param totalLoad Factored total load (kN/m²)
     * @param exposure Exposure class for cover determination
     * @param isSeismic Whether seismic provisions apply (SBC 304-CR-2018 Chapter 18)
     * @param fireRatingHours Fire resistance in hours (0 = not required)
     */
    fun designFlatPlate(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        panelLength: Double,
        panelWidth: Double,
        columnSize: Double,
        totalLoad: Double,
        exposure: ExposureClass = ExposureClass.NORMAL,
        isSeismic: Boolean = false,
        fireRatingHours: Double = 0.0,
        hotClimateDeflectionFactor: Double = DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR
    ): AdvancedSlabResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("hotClimateDeflectionFactor", hotClimateDeflectionFactor)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("panelLength", panelLength)
        InputGuard.positive("panelWidth", panelWidth)
        InputGuard.nonNegative("totalLoad", totalLoad)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        codeNotes.add("SBC 304: Flat Plate Design (Direct Design Method)")
        codeNotes.add("Reference: SBC 304 §8.10, Table 8.10.2.2")

        // SBC material conversion
        // The five SBC kinds this engine designs are labelled "f'c cylinder (MPa), entered directly" on the
        // page, so the typed number IS f'c: multiplying it by 0.8 designed 24 MPa concrete for a user who
        // typed 30 and told the sheet nothing. SBC 304 takes f'c as entered here; there is no cube conversion.
        val fcPrime = fcu
        codeNotes.add(String.format("fc' = %.0f MPa (the cylinder strength entered on this page; SBC takes it as entered, no cube conversion)", fcPrime))

        val cover = exposure.cover
        val effectiveDepth = slabThickness - cover - 8.0  // cover + bar radius (estimated)
        codeNotes.add(String.format("Cover=%.0f mm (%s), d=%.0f mm", cover, exposure.displayNameEn, effectiveDepth))

        // Panel geometry in meters
        val lx = min(panelLength, panelWidth) / 1000.0
        val ly = max(panelLength, panelWidth) / 1000.0
        val c = columnSize / 1000.0  // column size in m
        val ratio = ly / lx

        codeNotes.add(String.format("Panel: %.1f × %.1f m, ly/lx=%.2f", ly, lx, ratio))

        // SBC 304 Table 8.10.2.2 — Total static moment: Mo = wu * lx² * ly / 8
        val totalStaticMoment = totalLoad * lx * lx * ly / 8.0  // kN.m
        codeNotes.add(String.format("Mo = wu×lx²×ly/8 = %.1f kN.m", totalStaticMoment))

        // Column strip width = lx/2 on each side, but not exceeding ly/4
        val columnStripWidth = min(lx / 2.0, ly / 4.0)
        val middleStripWidth = lx - columnStripWidth

        // Moment distribution coefficients — SBC 304 Table 8.10.2.2
        // Interior panel (fully continuous)
        val columnStripNegFactor = 0.65   // Negative moment at column face
        val columnStripPosFactor = 0.35   // Positive moment at midspan
        val middleStripNegFactor = 0.25   // Remainder of negative to middle strip
        val middleStripPosFactor = 0.25   // Remainder of positive to middle strip

        // Column strip moments (kN.m)
        val colNegMoment = totalStaticMoment * columnStripNegFactor
        val colPosMoment = totalStaticMoment * columnStripPosFactor
        // Middle strip moments
        val midNegMoment = totalStaticMoment * middleStripNegFactor
        val midPosMoment = totalStaticMoment * middleStripPosFactor

        codeNotes.add(String.format("Column strip: M-=%.1f kN.m, M+=%.1f kN.m", colNegMoment, colPosMoment))
        codeNotes.add(String.format("Middle strip: M-=%.1f kN.m, M+=%.1f kN.m", midNegMoment, midPosMoment))

        // Design column strip (controls) — use the larger moment (negative)
        val colDesignMoment = max(colNegMoment, colPosMoment)  // kN.m
        val colMomentPerMeter = colDesignMoment / (columnStripWidth * 1000.0)  // kN.m/m

        val columnStripResult = designFlexureSection(
            fcPrime = fcPrime,
            fy = fy,
            momentPerMeter = colMomentPerMeter,
            effectiveDepth = effectiveDepth,
            slabThickness = slabThickness,
            isSeismic = isSeismic,
            warnings = warnings,
            codeNotes = codeNotes,
            codeRef = "SBC 304 §8.10"
        )

        // Design middle strip (use the larger moment)
        val midDesignMoment = max(midNegMoment, midPosMoment)
        val midMomentPerMeter = midDesignMoment / (middleStripWidth * 1000.0)

        val middleStripResult = designFlexureSection(
            fcPrime = fcPrime,
            fy = fy,
            momentPerMeter = midMomentPerMeter,
            effectiveDepth = effectiveDepth,
            slabThickness = slabThickness,
            isSeismic = isSeismic,
            warnings = warnings,
            codeNotes = codeNotes,
            codeRef = "SBC 304 §8.10"
        )

        // Punching shear check — SBC 304 §8.6
        val punchingCheck = checkPunchingShear(
            fcPrime = fcPrime,
            columnSize = columnSize,
            effectiveDepth = effectiveDepth,
            totalLoad = totalLoad,
            panelLength = panelLength,
            panelWidth = panelWidth,
            dropPanelWidth = 0.0,  // flat plate has no drop panel
            codeRef = "SBC 304 §8.6"
        )

        if (!punchingCheck.isSafe) {
            warnings.add("SBC §8.6: Punching shear NOT satisfied — consider drop panels or shear reinforcement")
        }

        // One-way shear check (at face of column)
        val shearWidth = ly * 1000.0  // mm
        val Vu = totalLoad * lx * ly * 1000.0 - totalLoad * c * c * 1000.0  // N
        val Vc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * shearWidth * effectiveDepth / 1000.0  // kN
        val shearCheck = ShearCheckResult(
            appliedShear = Vu / 1000.0,
            shearCapacity = Vc,
            isSafe = Vu / 1000.0 <= Vc,
            utilizationRatio = (Vu / 1000.0) / Vc.coerceAtLeast(1.0),
            criticalSection = effectiveDepth / 2.0,
            criticalPerimeter = 2.0 * (columnSize + effectiveDepth),
            warnings = if (Vu / 1000.0 > Vc) listOf("One-way shear exceeded") else emptyList()
        )

        // Deflection check — SBC 304 Table 8.3.1.1
        val minThicknessSBC = max(FLAT_PLATE_MIN_THICKNESS, getSBCMinFlatPlateThickness(lx * 1000.0, ly * 1000.0, fy))
        codeNotes.add(String.format(java.util.Locale.US, "Hot-climate deflection multiplier x%.2f applied to the calculated deflection (engineer's choice, not a code clause)", hotClimateDeflectionFactor))
        val deflectionCheck = DeflectionCheckResult(
            immediateDeflection = 0.0,
            longTermDeflection = 0.0,
            calculatedDeflection = (5.0 * totalLoad * (lx * 1000.0).pow(4)) /
                    (384.0 * 25000.0 * 1000.0 * (slabThickness / 12.0).pow(3) * 1000.0) * hotClimateDeflectionFactor,
            allowableDeflection = lx * 1000.0 / 360.0,
            isSafe = slabThickness >= minThicknessSBC,
            message = String.format("SBC 304 Table 8.3.1.1: min h = %.0f mm", minThicknessSBC),
            recommendation = if (slabThickness < minThicknessSBC)
                String.format("Increase thickness to %.0f mm per SBC 304 Table 8.3.1.1", minThicknessSBC)
            else "Thickness OK per SBC 304"
        )

        // Fire resistance check — SBC 304 Section 8.2
        if (fireRatingHours > 0) {
            val fireMin = if (fireRatingHours >= 2.0) FIRE_2HR_MIN_THICKNESS else FIRE_1HR_MIN_THICKNESS
            if (slabThickness < fireMin) {
                warnings.add("SBC 304: Fire rating %.0fhr requires min thickness %.0f mm (provided: %.0f mm)"
                    .format(fireRatingHours, fireMin, slabThickness))
            }
        }

        // Reinforcement layout
        val topLayout = BarLayout(
            diameter = columnStripResult.barDiameter,
            spacing = columnStripResult.barSpacing,
            direction = BarDirection.BOTH,
            length = min(panelLength, panelWidth) * 1.2,
            numberOfBars = ceil(panelLength / columnStripResult.barSpacing).toInt()
        )
        val bottomLayout = BarLayout(
            diameter = middleStripResult.barDiameter,
            spacing = middleStripResult.barSpacing,
            direction = BarDirection.BOTH,
            length = min(panelLength, panelWidth) * 1.0,
            numberOfBars = ceil(panelWidth / middleStripResult.barSpacing).toInt()
        )

        val flexureResult = columnStripResult.copy(
            codeNotes = codeNotes,
            warnings = warnings
        )

        return AdvancedSlabResult(
            slabType = SlabType.FlatPlate(slabThickness, panelLength, panelWidth, columnSize),
            flexureResult = flexureResult,
            shearCheck = shearCheck,
            deflectionCheck = deflectionCheck,
            punchingShearCheck = punchingCheck,
            reinforcementLayout = ReinforcementLayout(
                topBars = topLayout,
                bottomBars = bottomLayout,
                distributionBars = bottomLayout.copy(direction = BarDirection.LONG),
                additionalBars = emptyList()
            ),
            concreteVolume = panelLength * panelWidth * slabThickness / 1e9,
            formworkArea = panelLength * panelWidth / 1e6,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. FLAT SLAB WITH DROP PANELS — SBC 304 §8.10 + §8.6
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * تصميم البلاطة المسطحة مع أطباق الدعم (Flat Slab with Drop Panels)
     * SBC 304 §8.10 (Direct Design) + §8.6 (Punching with enlarged perimeter)
     *
     * @param dropPanelThickness Drop panel thickness below slab soffit (mm)
     * @param dropPanelSize Drop panel plan dimension (mm), assumed square
     */
    fun designFlatSlabWithDropPanels(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        dropPanelThickness: Double,
        dropPanelSize: Double,
        panelLength: Double,
        panelWidth: Double,
        columnSize: Double,
        totalLoad: Double,
        exposure: ExposureClass = ExposureClass.NORMAL,
        isSeismic: Boolean = false,
        fireRatingHours: Double = 0.0
    ): AdvancedSlabResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("dropPanelThickness", dropPanelThickness)
        InputGuard.positive("dropPanelSize", dropPanelSize)
        InputGuard.positive("panelLength", panelLength)
        InputGuard.positive("panelWidth", panelWidth)
        InputGuard.nonNegative("totalLoad", totalLoad)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        codeNotes.add("SBC 304: Flat Slab with Drop Panels")
        codeNotes.add("Reference: SBC 304 §8.10, §8.6")

        // The five SBC kinds this engine designs are labelled "f'c cylinder (MPa), entered directly" on the
        // page, so the typed number IS f'c: multiplying it by 0.8 designed 24 MPa concrete for a user who
        // typed 30 and told the sheet nothing. SBC 304 takes f'c as entered here; there is no cube conversion.
        val fcPrime = fcu
        codeNotes.add(String.format("fc' = %.0f MPa (the cylinder strength entered on this page; SBC takes it as entered, no cube conversion)", fcPrime))

        // SBC 304: Drop panel must extend at least 1/6 span each direction
        val lx = min(panelLength, panelWidth) / 1000.0
        val ly = max(panelLength, panelWidth) / 1000.0
        val minDropExtension = lx / 6.0 * 1000.0

        if (dropPanelSize < minDropExtension) {
            warnings.add("SBC 304 §8.10.4: Drop panel should extend ≥ L/6 = %.0f mm (provided: %.0f mm)"
                .format(minDropExtension, dropPanelSize))
        }

        // SBC: Drop panel thickness below slab ≥ slab/4
        val minDropThickness = slabThickness / 4.0
        if (dropPanelThickness < minDropThickness) {
            warnings.add("SBC 304 §8.10.4: Drop panel thickness should be ≥ h/4 = %.0f mm (provided: %.0f mm)"
                .format(minDropThickness, dropPanelThickness))
        }

        val totalDepthAtColumn = slabThickness + dropPanelThickness
        val cover = exposure.cover
        val effectiveDepth = totalDepthAtColumn - cover - 8.0

        // Total static moment (SBC 304 Table 8.10.2.2)
        val totalStaticMoment = totalLoad * lx * lx * ly / 8.0

        // Column strip carries more moment with drop panel
        val columnStripWidth = min(lx / 2.0, ly / 4.0)
        val colNegMoment = totalStaticMoment * 0.67  // Increased for drop panel
        val colPosMoment = totalStaticMoment * 0.33
        val colMomentPerMeter = max(colNegMoment, colPosMoment) / (columnStripWidth * 1000.0)

        val columnStripResult = designFlexureSection(
            fcPrime = fcPrime, fy = fy,
            momentPerMeter = colMomentPerMeter,
            effectiveDepth = effectiveDepth,
            slabThickness = totalDepthAtColumn,
            isSeismic = isSeismic,
            warnings = warnings, codeNotes = codeNotes,
            codeRef = "SBC 304 §8.10"
        )

        // Punching shear — SBC 304 §8.6 with drop panel perimeter
        // Critical section at d/2 from face of drop panel (larger perimeter)
        val punchingCheck = checkPunchingShear(
            fcPrime = fcPrime,
            columnSize = dropPanelSize,  // Use drop panel as effective column
            effectiveDepth = effectiveDepth,
            totalLoad = totalLoad,
            panelLength = panelLength,
            panelWidth = panelWidth,
            dropPanelWidth = dropPanelSize,
            codeRef = "SBC 304 §8.6 (with drop panel)"
        )

        if (!punchingCheck.isSafe) {
            warnings.add("SBC §8.6: Punching shear critical — shear studs or enlarged drop panel required")
        }

        // Shear check
        val shearWidth = ly * 1000.0
        val Vc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * shearWidth * effectiveDepth / 1000.0
        val Vu = totalLoad * lx * ly * 1000.0 / 1000.0
        val shearCheck = ShearCheckResult(
            appliedShear = Vu, shearCapacity = Vc,
            isSafe = Vu <= Vc, utilizationRatio = Vu / Vc.coerceAtLeast(1.0),
            criticalSection = effectiveDepth / 2.0,
            criticalPerimeter = 2.0 * (dropPanelSize + effectiveDepth)
        )

        // Deflection
        val minThicknessSBC = max(FLAT_PLATE_MIN_THICKNESS,
            getSBCMinFlatPlateThickness(lx * 1000.0, ly * 1000.0, fy))
        val deflectionCheck = DeflectionCheckResult(
            calculatedDeflection = 0.0,
            allowableDeflection = lx * 1000.0 / 360.0,
            isSafe = slabThickness >= minThicknessSBC,
            message = String.format("Min h = %.0f mm per SBC 304 Table 8.3.1.1", minThicknessSBC),
            recommendation = "Drop panel improves deflection significantly"
        )

        val topLayout = BarLayout(
            diameter = columnStripResult.barDiameter,
            spacing = columnStripResult.barSpacing,
            direction = BarDirection.BOTH,
            length = dropPanelSize * 1.3,
            numberOfBars = ceil(dropPanelSize / columnStripResult.barSpacing).toInt()
        )
        val bottomLayout = BarLayout(
            diameter = columnStripResult.barDiameter,
            spacing = columnStripResult.barSpacing * 1.2,
            direction = BarDirection.BOTH,
            length = min(panelLength, panelWidth),
            numberOfBars = ceil(min(panelLength, panelWidth) / (columnStripResult.barSpacing * 1.2)).toInt()
        )

        return AdvancedSlabResult(
            slabType = SlabType.FlatSlab(slabThickness, dropPanelThickness, dropPanelSize,
                panelLength, panelWidth, columnSize),
            flexureResult = columnStripResult.copy(codeNotes = codeNotes, warnings = warnings),
            shearCheck = shearCheck,
            deflectionCheck = deflectionCheck,
            punchingShearCheck = punchingCheck,
            reinforcementLayout = ReinforcementLayout(
                topBars = topLayout, bottomBars = bottomLayout,
                distributionBars = bottomLayout.copy(direction = BarDirection.LONG),
                additionalBars = emptyList()
            ),
            concreteVolume = (panelLength * panelWidth * slabThickness +
                    dropPanelSize * dropPanelSize * dropPanelThickness) / 1e9,
            formworkArea = panelLength * panelWidth / 1e6,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. ONE-WAY HORDI / RIBBED SLAB — SBC 304 §8.12
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * تصميم البلاطة المقلوبة/البردورية ذات الاتجاه الواحد (One-Way Hordi/Ribbed Slab)
     * Very common in Saudi construction (Hordi blocks + ribs + topping)
     *
     * SBC 304 §8.12 requirements:
     * - Rib width ≥ 100 mm
     * - Rib spacing ≤ 900 mm center-to-center
     * - Clear depth of rib ≤ 3.5 × rib width
     * - Topping thickness ≥ 50 mm
     *
     * @param totalThickness Total depth including topping (mm)
     * @param ribWidth Rib width (mm)
     * @param ribSpacing Center-to-center rib spacing (mm)
     * @param blockWidth Hollow block width (mm)
     * @param blockHeight Hollow block height (mm)
     * @param span Clear span (mm)
     * @param supportConditions Edge support conditions
     * @param isSeismic Accepted for the API. SBC 304-CR-2018 Chapter 18 adds no bar layer to this
     *   kind, so it does not change the layout.
     */
    fun designOneWayHordiSlab(
        fcu: Double,
        fy: Double,
        totalThickness: Double,
        ribWidth: Double,
        ribSpacing: Double,
        blockWidth: Double,
        blockHeight: Double,
        span: Double,
        supportConditions: SlabSupportConditions,
        totalLoad: Double,
        exposure: ExposureClass = ExposureClass.NORMAL,
        isSeismic: Boolean = false,
        hotClimateDeflectionFactor: Double = DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR
    ): AdvancedSlabResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("hotClimateDeflectionFactor", hotClimateDeflectionFactor)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("totalThickness", totalThickness)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("span", span)
        InputGuard.nonNegative("totalLoad", totalLoad)

        // SBC 304 Table 7.3.1.1 (minimum thickness of solid nonprestressed one-way slabs)
        // has four rows - l/20 simply supported, l/24 one end continuous, l/28 both ends continuous,
        // l/10 cantilever - and no fixed-edge row; this path also designs no support negative moment at
        // all. determineSupportType used to fold FIXED into the simply-supported row, so a condition the
        // user declared was answered with a different one, silently. Refuse by name.
        val edges = listOf(supportConditions.edgeA, supportConditions.edgeB, supportConditions.edgeC, supportConditions.edgeD)
        require(edges.none { it == EdgeCondition.FIXED }) {
            "fixed edge on a ribbed span: SBC 304 Table 7.3.1.1 (minimum thickness of solid nonprestressed " +
                "one-way slabs) gives l/20 simply supported, l/24 one end continuous, l/28 both ends continuous " +
                "and l/10 cantilever, and no fixed-edge row; this path designs no support negative moment either, " +
                "so a fixed edge cannot be honoured. Declare the edge continuous if the slab is monolithic with " +
                "its support, or design the fixed-end moments outside the app."
        }

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        codeNotes.add("SBC 304: One-Way Hordi/Ribbed Slab")
        codeNotes.add("Reference: SBC 304 §8.12")

        // The five SBC kinds this engine designs are labelled "f'c cylinder (MPa), entered directly" on the
        // page, so the typed number IS f'c: multiplying it by 0.8 designed 24 MPa concrete for a user who
        // typed 30 and told the sheet nothing. SBC 304 takes f'c as entered here; there is no cube conversion.
        val fcPrime = fcu
        codeNotes.add(String.format("fc' = %.0f MPa (the cylinder strength entered on this page; SBC takes it as entered, no cube conversion)", fcPrime))

        // SBC 304 §8.12: Validate rib dimensions
        if (ribWidth < RIB_MIN_WIDTH) {
            warnings.add(String.format("SBC 304 §8.12.1: Rib width %.0f mm < minimum %.0f mm", ribWidth, RIB_MIN_WIDTH))
        }
        if (ribSpacing > RIB_MAX_SPACING) {
            warnings.add(String.format("SBC 304 §8.12.1: Rib spacing %.0f mm > maximum %.0f mm", ribSpacing, RIB_MAX_SPACING))
        }

        // The rib web is the depth the block occupies; the topping is what sits above it. This read
        // totalThickness - blockHeight, the topping depth, so a 270 mm slab with 200 mm blocks designed a
        // 70 mm rib. ECPAdvancedSlab and ACIAdvancedSlab take the same section the other way round
        // (topping = t - blockHeight, web = blockHeight).
        val ribDepth = blockHeight
        if (ribDepth > 3.5 * ribWidth) {
            warnings.add(String.format("SBC 304 §8.12.2: Rib depth/h (%.1f) > 3.5 — design as beam", ribDepth / ribWidth))
        }

        val toppingThickness = totalThickness - blockHeight
        if (toppingThickness < TOPPING_MIN_THICKNESS) {
            warnings.add("SBC 304 §8.12.1: Topping thickness %.0f mm < minimum %.0f mm"
                .format(toppingThickness, TOPPING_MIN_THICKNESS))
        }

        codeNotes.add(String.format("Rib: %.0f×%.0f mm, spacing: %.0f mm c/c", ribWidth, ribDepth, ribSpacing))
        codeNotes.add(String.format("Topping: %.0f mm, Block: %.0f×%.0f mm", toppingThickness, blockWidth, blockHeight))

        val cover = exposure.cover

        // Self-weight of ribbed slab (per m²)
        val ribAreaPerMeter = ribWidth * ribDepth * 1000.0 / ribSpacing  // mm²/m of rib concrete
        val blockAreaPerMeter = blockWidth * blockHeight * 1000.0 / ribSpacing
        val toppingAreaPerMeter = 1000.0 * toppingThickness  // mm²/m
        // Self weight: (concrete - blocks) + topping + blocks
        val concreteSelfWeight = (ribAreaPerMeter + toppingAreaPerMeter) * 25.0 / 1e6  // kN/m²
        val blockSelfWeight = blockAreaPerMeter * 4.5 / 1e6  // lightweight blocks ~4.5 kN/m³

        codeNotes.add("Self-weight: concrete=%.2f kN/m², blocks=%.2f kN/m²"
            .format(concreteSelfWeight, blockSelfWeight))

        // Design moment per rib
        val spanM = span / 1000.0
        val loadPerMeter = totalLoad * ribSpacing / 1000.0  // kN/m per rib
        val supportType = determineSupportType(supportConditions)
        val coefficients = ribCoefficients(supportType)
        val Mu = coefficients.moment * loadPerMeter * spanM * spanM  // kN.m per rib

        codeNotes.add(String.format("Mu = %.1f kN.m per rib (w=%.1f kN/m, L=%.1f m)", Mu, loadPerMeter, spanM))

        // Flexure design for rib (treated as T-beam). The effective depth follows the bar this design
        // selects, not an assumed half bar: the section is designed with the smallest market bar first, the
        // requirement that produces selects the bar, and the section is designed once more at that bar's own
        // depth. One repeat, and if the repeat still asks for more steel than the bar carries, the next bar up
        // is taken and the section designed once at its depth; the note says when that happened, so the page
        // never claims a depth the design did not use.
        val bw = ribWidth  // mm
        val bf = ribSpacing  // mm (flange width = rib spacing)
        val hf = toppingThickness  // mm (flange depth = topping)
        val ribConcreteArea = ribWidth * ribDepth
        val asMinPerRib = max(MIN_REIN_RATIO * ribConcreteArea, 2.0 * PI * 10.0 * 10.0 / 4.0)
        fun barArea(dia: Double) = PI * dia * dia / 4.0

        fun sectionAt(barDia: Double): RibSection {
            val depth = ribDepth - cover - barDia / 2.0
            // Check if neutral axis is in flange: Mu < 0.85*fc'*bf*hf*(d-hf/2)
            val flangeMomentCapacity = 0.85 * fcPrime * bf * hf * (depth - hf / 2.0) / 1e6
            val inFlange = Mu <= flangeMomentCapacity
            val asReq = if (inFlange) {
                // Design as rectangular section with b = bf
                calculateRequiredAs(fcPrime, fy, Mu * 1e6, bf, depth)
            } else {
                // T-beam design: flange contribution + web contribution
                val muFlange = 0.85 * fcPrime * (bf - bw) * hf * (depth - hf / 2.0) / 1e6  // kN.m
                val muWeb = Mu - muFlange  // remaining moment for web
                val asWeb = calculateRequiredAs(fcPrime, fy, muWeb * 1e6, bw, depth)
                val asFlange = 0.85 * fcPrime * (bf - bw) * hf / fy  // kN to mm²
                asFlange + asWeb
            }
            return RibSection(depth, inFlange, asReq, max(asReq, asMinPerRib))
        }

        // One bar per rib, which is what the layout below draws: the smallest market diameter whose own
        // area covers the rib requirement. selectSaudiBar is not used here, because it answers a per-metre
        // question (one bar over its own spacing) and a rib quantity is per rib, not per metre.
        val smallestBar = SAUDI_BAR_DIAMETERS.first()
        val biggestBar = SAUDI_BAR_DIAMETERS.last()
        val firstPass = sectionAt(smallestBar)
        var ribBarDiameter = SAUDI_BAR_DIAMETERS.firstOrNull { barArea(it) >= firstPass.asRequiredPerRib } ?: biggestBar
        var finalPass = if (ribBarDiameter == smallestBar) firstPass else sectionAt(ribBarDiameter)
        if (finalPass.asRequiredPerRib > barArea(ribBarDiameter)) {
            // The depth that bar sets asks for more steel than the bar carries: take the next bar that covers
            // it and design once at that depth. Reported, never iterated silently.
            val escalated = SAUDI_BAR_DIAMETERS.firstOrNull { barArea(it) >= finalPass.asRequiredPerRib } ?: biggestBar
            codeNotes.add(String.format(
                "Rib depth second pass: Φ%.0f mm at its own depth asked for %.0f mm², so Φ%.0f mm is adopted and the section redesigned at its depth",
                ribBarDiameter, finalPass.asRequiredPerRib, escalated))
            ribBarDiameter = escalated
            finalPass = sectionAt(ribBarDiameter)
        }
        if (firstPass.asRequiredPerRib > barArea(biggestBar)) {
            warnings.add(String.format(
                "Rib reinforcement: %.0f mm² per rib exceeds one Φ%.0f mm (%.0f mm²), and this layout draws one bar per rib",
                firstPass.asRequiredPerRib, biggestBar, barArea(biggestBar)))
        }
        val d = finalPass.depth
        val isInFlange = finalPass.inFlange
        val asRequiredPerRib = finalPass.asRequiredPerRib
        val asFinal = barArea(ribBarDiameter)
        codeNotes.add(String.format("NA in %s: As_req = %.0f mm² per rib",
            if (isInFlange) "flange" else "web", finalPass.asRequired))
        codeNotes.add(String.format("d = %.0f - %.0f - Φ%.0f/2 = %.0f mm (the bar this design selects)",
            ribDepth, cover, ribBarDiameter, d))
        codeNotes.add(String.format("Rib reinforcement: 1×Φ%.0f mm per rib (As = %.0f mm² per rib)",
            ribBarDiameter, asFinal))

        // Shear check per rib
        val Vu = coefficients.shear * loadPerMeter * spanM  // kN per rib
        val Vc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * bw * d / 1000.0
        val isShearSafe = Vu <= Vc

        if (!isShearSafe) {
            warnings.add("SBC 304 §8.12: Shear in rib exceeds Vc — shear reinforcement needed")
        }

        // Deflection with hot climate factor — SBC modification
        val minThicknessSBC = span / coefficients.thicknessDivisor * hotClimateDeflectionFactor  // hot-climate multiplier, engineer's choice

        val deflectionCheck = DeflectionCheckResult(
            immediateDeflection = 0.0,
            longTermDeflection = 0.0,
            calculatedDeflection = 0.0,  // Simplified — span/thickness check used
            allowableDeflection = spanM * 1000.0 / (if (supportType == RibSupport.CANTILEVER) 180.0 else 250.0),
            isSafe = totalThickness >= minThicknessSBC,
            message = "SBC min thickness (hot-climate multiplier x%.2f, engineer's choice, not a code clause): %.0f mm"
                .format(hotClimateDeflectionFactor, minThicknessSBC),
            recommendation = if (totalThickness < minThicknessSBC)
                String.format("Increase total thickness to ≥ %.0f mm", minThicknessSBC)
            else "Hordi slab thickness adequate"
        )

        val shearCheckResult = ShearCheckResult(
            appliedShear = Vu, shearCapacity = Vc,
            isSafe = isShearSafe, utilizationRatio = Vu / Vc.coerceAtLeast(0.01),
            criticalSection = d, criticalPerimeter = 2.0 * (ribWidth + d)
        )

        val ribFlexureResult = SlabDesignResult(
            requiredReinforcement = asRequiredPerRib,
            providedReinforcement = asFinal,
            barDiameter = ribBarDiameter,
            barSpacing = ribSpacing,
            minThickness = minThicknessSBC,
            shearCapacity = Vc,
            // The flexure card's verdict is the flexure comparison. The shear verdict belongs to the
            // shear check above it: a rib short on steel must not read safe because shear passed.
            isSafe = asFinal >= asRequiredPerRib,
            utilizationRatio = asRequiredPerRib / asFinal.coerceAtLeast(1.0),
            warnings = warnings,
            codeNotes = codeNotes
        )

        val ribSlabType = SlabType.Hordi(totalThickness, ribWidth, ribSpacing,
            blockWidth, blockHeight, span, supportConditions)

        return AdvancedSlabResult(
            slabType = ribSlabType,
            flexureResult = ribFlexureResult,
            shearCheck = shearCheckResult,
            deflectionCheck = deflectionCheck,
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(
                topBars = BarLayout(ribBarDiameter, ribSpacing, BarDirection.SHORT,
                    span * 1.1, ceil(span / ribSpacing).toInt()),
                bottomBars = BarLayout(ribBarDiameter, ribSpacing, BarDirection.SHORT,
                    span * 1.1, ceil(span / ribSpacing).toInt()),
                distributionBars = BarLayout(10.0, 300.0, BarDirection.LONG,
                    span * 1.1, ceil(span / 300.0).toInt()),
                // SBC 304-CR-2018 Chapter 18 sets a minimum ratio and a spacing limit for a
                // diaphragm; it sets no additional bar layer. The rib reinforcement above already
                // carries both, so no extra layer is emitted.
                additionalBars = emptyList()
            ),
            concreteVolume = span * (ribAreaPerMeter + toppingAreaPerMeter) / 1e9,  // m³ per metre width: mm x mm²/m
            formworkArea = span * 1000.0 / 1e6,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. TWO-WAY WAFFLE SLAB — SBC 304 §8.12
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * تصميم البلاطة الوافل ذات الاتجاهين (Two-Way Waffle Slab)
     * Ribs in both directions with solid heads at columns
     *
     * SBC 304 §8.12 extended for two-way:
     * - Both direction ribs
     * - Solid head at columns (for punching resistance)
     * - SBC punching shear with enlarged perimeter
     *
     * @param ribDepth Depth of rib below topping (mm)
     */
    fun designTwoWayWaffleSlab(
        fcu: Double,
        fy: Double,
        totalThickness: Double,
        ribWidth: Double,
        ribDepth: Double,
        ribSpacing: Double,
        shortSpan: Double,
        longSpan: Double,
        solidHeadSize: Double,
        totalLoad: Double,
        supportConditions: SlabSupportConditions,
        exposure: ExposureClass = ExposureClass.NORMAL,
        isSeismic: Boolean = false
    ): AdvancedSlabResult {
        InputGuard.nonNegative("totalLoad", totalLoad)
        // Direct legacy API keeps mm spans; solidHeadSize is not an analysis input.
        return com.civileg.app.domain.calculations.base.SBCWaffleReview.advanced(
            SlabType.Waffle(totalThickness, ribWidth, ribDepth, ribSpacing, shortSpan / 1000.0, longSpan / 1000.0, supportConditions), fcu, fy)
    }


    // ─────────────────────────────────────────────────────────────────────────
    // 6. SEISMIC PROVISIONS — SBC 304-CR-2018 Chapter 18
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * تطبيق متطلبات الزلازل على البلاطة (Seismic Provisions for Slabs)
     * SBC 304-CR-2018 Chapter 18 (earthquake-resistant structures).
     *
     * When seismic load is active:
     * - Minimum reinforcement ratio follows 24.4, on the gross area (18.12.7.1 with Table 24.4.3.2)
     * - Bar spacing each way in a floor or roof system is limited to 450 mm (18.12.7.1)
     * - Top reinforcement at supports for moment reversal
     *
     * @param seismicZone SBC seismic zone (A, B, C, D)
     * @param designResult Existing non-seismic design result to modify
     */
    fun applySeismicProvisions(
        fcPrime: Double,
        fy: Double,
        seismicZone: String,
        designResult: SlabDesignResult,
        slabThickness: Double,
        span: Double
    ): SlabDesignResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("designResult", designResult)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("span", span)

        val warnings = designResult.warnings.toMutableList()
        val codeNotes = designResult.codeNotes.toMutableList()
        codeNotes.add("SBC 304-CR-2018 Chapter 18: seismic provisions applied (18.12 diaphragm, 18.14 member outside the SFRS)")
        codeNotes.add(String.format("Seismic Zone: %s", seismicZone))

        // SBC 304-CR-2018 Chapter 18 gates on the seismic design category, not on a zone factor. The
        // A-D label is the user's input and is recorded as such; no factor is derived from it or printed,
        // because a factor on a sheet that scales nothing reads as load-bearing to whoever checks it.
        if (seismicZone.uppercase() !in setOf("A", "B", "C", "D")) {
            warnings.add(String.format("Unknown seismic zone '%s' — SBC 304-CR-2018 Chapter 18 does not define one, so no zone-dependent value is applied", seismicZone))
        }

        // SBC 304-CR-2018 18.12.7.1: the diaphragm minimum reinforcement ratio follows 24.4, on the
        // GROSS area (Table 24.4.3.2). The beam As,min term of 9.6.1.2 is not a slab-diaphragm rule and
        // is not applied here.
        val seismicMinRatio = diaphragmMinRatio(fy)
        codeNotes.add("SBC 304-CR-2018 18.12.7.1 with 24.4 (Table 24.4.3.2): diaphragm min rho = %.4f on the gross area (zone '%s' recorded, no factor applied)"
            .format(seismicMinRatio, seismicZone))

        val b = 1000.0
        val asSeismicMin = seismicMinRatio * b * slabThickness
        val diaphragmSpacing = diaphragmMaxSpacing(slabThickness)
        codeNotes.add("SBC 304-CR-2018 18.12.7.1(b) with 24.4.3.3: spacing limit = min(450, 4h, 300) = %.0f mm for h = %.0f mm (18.12.7.1(b) alone would allow 450 mm)"
            .format(diaphragmSpacing, slabThickness))

        if (designResult.providedReinforcement < asSeismicMin) {
            // Upgrade to seismic minimum using Saudi bars
            // The bar and its spacing are recorded as one layout: the area reported is the area that
            // layout provides per metre. selectSaudiBar returns one bar over its own spacing, so the
            // bar area alone is not the area per metre.
            val newBar = selectSaudiBar(asSeismicMin, diaphragmSpacing, 100.0)
            val newBarArea = PI * newBar.second * newBar.second / 4.0
            val newSpacing = minOf(1000.0 * newBarArea / asSeismicMin,
                diaphragmSpacing, designResult.barSpacing).coerceAtLeast(100.0)
            val newAs = 1000.0 * newBarArea / newSpacing

            warnings.add("SBC 304-CR-2018 18.12.7.1 / 24.4: reinforcement increased to the diaphragm minimum: %.0f → %.0f mm²/m"
                .format(designResult.providedReinforcement, newAs))
            codeNotes.add("Seismic upgrade: Φ%.0f mm @ %.0f mm"
                .format(newBar.second, newSpacing))

            return designResult.copy(
                providedReinforcement = newAs,
                barDiameter = newBar.second,
                barSpacing = newSpacing,
                warnings = warnings,
                codeNotes = codeNotes
            )
        }

        // SBC 304-CR-2018 18.12.7.1(b) with 24.4.3.3: 450 mm each way, and the lesser of 4h and 300 mm
        // for the shrinkage and temperature bars, which the same bars are.
        if (designResult.barSpacing > diaphragmSpacing) {
            warnings.add("SBC 304-CR-2018 18.12.7.1(b) with 24.4.3.3: spacing reduced from %.0f to %.0f mm (limit min(450, 4h, 300) for h = %.0f mm)"
                .format(designResult.barSpacing, diaphragmSpacing, slabThickness))
            return designResult.copy(
                barSpacing = diaphragmSpacing,
                providedReinforcement = PI * designResult.barDiameter * designResult.barDiameter / 4.0 *
                        1000.0 / diaphragmSpacing,
                warnings = warnings,
                codeNotes = codeNotes
            )
        }

        // The 21.5.4 rule this path used to apply - bottom bars extended into the support by at least
        // span/4 - has no SBC 304-CR-2018 clause behind it. 18.12.8.1 sends diaphragm flexure to Chapter 12
        // and development is Chapter 25; no seismic clause sets a span/4 extension for a slab. It is
        // removed rather than left citing a number the code does not contain.
        codeNotes.add("SBC 304-CR-2018 18.12.8.1: diaphragm flexure is designed per Chapter 12; bar development is Chapter 25. No seismic clause sets a span/4 bottom-bar extension, so none is applied.")

        return designResult.copy(warnings = warnings, codeNotes = codeNotes)
    }

    /**
     * حساب الحد الأدنى لتسليح البلاطة العاملة كحجاب (Diaphragm minimum reinforcement)
     * SBC 304-CR-2018 18.12.7.1 with 24.4 (Table 24.4.3.2): the minimum reinforcement ratio of a
     * diaphragm is a ratio of the GROSS concrete area, and it is the only seismic reinforcement
     * quantity the chapter sets for a slab. No clause of 18.12 requires extra top reinforcement at
     * supports for moment reversal, so none is computed here.
     *
     * @return SlabDesignResult whose requiredReinforcement is that minimum
     */
    fun calculateDiaphragmMinimumReinforcement(
        fy: Double,
        slabThickness: Double,
        seismicZone: String
    ): SlabDesignResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        codeNotes.add("SBC 304-CR-2018 18.12.7.1 with 24.4 (Table 24.4.3.2): diaphragm minimum on the gross area")

        // SBC 304-CR-2018 Chapter 18 gates on the seismic design category, not on a zone factor. The
        // A-D label is the user's input and is recorded as such; no factor is derived from it or printed,
        // because a factor on a sheet that scales nothing reads as load-bearing to whoever checks it.
        if (seismicZone.uppercase() !in setOf("A", "B", "C", "D")) {
            warnings.add(String.format("Unknown seismic zone '%s' — SBC 304-CR-2018 Chapter 18 does not define one, so no zone-dependent value is applied", seismicZone))
        }

        val b = 1000.0
        val rhoMin = diaphragmMinRatio(fy)
        val asRequired = rhoMin * b * slabThickness

        val diaphragmSpacing = diaphragmMaxSpacing(slabThickness)
        val bar = selectSaudiBar(asRequired, diaphragmSpacing, 100.0)
        val barArea = PI * bar.second * bar.second / 4.0
        val spacing = min(1000.0 * barArea / asRequired, diaphragmSpacing).coerceAtLeast(100.0)
        val asProvided = 1000.0 * barArea / spacing

        codeNotes.add("Zone %s recorded: As_min = %.0f mm²/m on the gross area"
            .format(seismicZone, asRequired))
        codeNotes.add("SBC 304-CR-2018 18.12.7.1(b) with 24.4.3.3: spacing limit = min(450, 4h, 300) = %.0f mm for h = %.0f mm (18.12.7.1(b) alone would allow 450 mm)"
            .format(diaphragmSpacing, slabThickness))
        // SBC 304-CR-2018 18.12.6.1: a slab serving as a diaphragm to transmit earthquake forces is
        // at least 50 mm thick.
        codeNotes.add("SBC 304-CR-2018 18.12.6.1: minimum thickness of a slab serving as a diaphragm = 50 mm")

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            barDiameter = bar.second,
            barSpacing = spacing,
            minThickness = 50.0,
            shearCapacity = 0.0,
            isSafe = asProvided >= asRequired,
            utilizationRatio = asRequired / asProvided.coerceAtLeast(1.0),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PRIVATE HELPER METHODS
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Flexure section design using Rn-ρ method (SBC 304 / ACI 318)
     * Returns SlabDesignResult with bar selection from Saudi market diameters
     */
    private fun designFlexureSection(
        fcPrime: Double,
        fy: Double,
        momentPerMeter: Double,
        effectiveDepth: Double,
        slabThickness: Double,
        isSeismic: Boolean,
        warnings: MutableList<String>,
        codeNotes: MutableList<String>,
        codeRef: String
    ): SlabDesignResult {
        val Mu = momentPerMeter * 1e6  // N.mm/m
        val b = 1000.0
        val Rn = Mu / (PHI_FLEXURE * b * effectiveDepth * effectiveDepth)

        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (discriminant > 0) {
            (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add(String.format("%s: Compression failure — increase depth or strength", codeRef))
            0.025
        }

        // Minimum reinforcement (SBC 304-8.4). A diaphragm minimum (18.12.7.1 with 24.4) is added
        // beside it, never in place of it: for the same member a seismic minimum below the
        // non-seismic one is not a clause outcome, so the non-seismic minimum stays a floor.
        val rhoMin = max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)

        val rhoFinal = rho.coerceIn(0.0, 0.025)
        // SBC 304-CR-2018 18.12.7.1 with 24.4.3.2: the diaphragm minimum is a ratio of the GROSS
        // area, so it is compared on b x h; the flexural minimum above is on b x d.
        val asMinDiaphragm = if (isSeismic) diaphragmMinRatio(fy) * b * slabThickness else 0.0
        val asRequired = maxOf(
            rhoFinal * b * effectiveDepth,
            rhoMin * b * effectiveDepth,
            asMinDiaphragm
        )

        // Select bar from Saudi market diameters
        val maxSpacing = if (isSeismic) diaphragmMaxSpacing(slabThickness)
            else min(3.0 * slabThickness, 450.0)
        val bar = selectSaudiBar(asRequired, maxSpacing, 100.0)
        val barArea = PI * bar.second * bar.second / 4.0
        val nominalSpacing = barArea * 1000.0 / asRequired
        val finalSpacing = nominalSpacing.coerceIn(100.0, maxSpacing)
        val asProvided = barArea * 1000.0 / finalSpacing

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            barDiameter = bar.second,
            barSpacing = finalSpacing,
            minThickness = 0.0,
            shearCapacity = 0.0,
            isSafe = discriminant > 0,
            utilizationRatio = rhoFinal / rhoMin.coerceAtLeast(0.001),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * Calculate required As using Rn-ρ method
     * @return Required steel area (mm²)
     */
    private fun calculateRequiredAs(
        fcPrime: Double, fy: Double,
        Mu: Double,  // N.mm
        b: Double,   // mm
        d: Double    // mm
    ): Double {
        val Rn = Mu / (PHI_FLEXURE * b * d * d)
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (discriminant > 0) {
            (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant))
        } else {
            0.025  // compression failure
        }
        val rhoMin = max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)
        return max(rho, rhoMin) * b * d
    }

    /**
     * Select bars from Saudi market diameters [14, 16, 20, 25, 32]
     * @return Pair of (numberOfBars, barDiameter) for the given spacing constraint
     */
    private fun selectSaudiBar(
        asRequired: Double,
        maxSpacing: Double,
        minSpacing: Double
    ): Pair<Int, Double> {
        for (dia in SAUDI_BAR_DIAMETERS) {
            val area = PI * dia * dia / 4.0
            val spacing = area * 1000.0 / asRequired
            if (spacing in minSpacing..maxSpacing) {
                return Pair(1, dia)  // 1 bar per spacing unit
            }
        }
        // Fallback: smallest bar that can carry the load
        val smallestDia = SAUDI_BAR_DIAMETERS.first()
        val area = PI * smallestDia * smallestDia / 4.0
        val spacing = (area * 1000.0 / asRequired).coerceIn(minSpacing, maxSpacing)
        return Pair(ceil(1000.0 / spacing).toInt(), smallestDia)
    }

    /**
     * Punching shear check — SBC 304 §8.6
     * Critical section at d/2 from column face (or drop panel face)
     *
     * vc = 0.33 × √fc' × β (SBC modification — higher factor than ACI's 0.17)
     * For interior columns: bo = 4 × (c + d)
     */
    private fun checkPunchingShear(
        fcPrime: Double,
        columnSize: Double,     // mm
        effectiveDepth: Double, // mm
        totalLoad: Double,      // kN/m²
        panelLength: Double,    // mm
        panelWidth: Double,     // mm
        dropPanelWidth: Double, // mm (0 for flat plate)
        codeRef: String
    ): PunchingShearCheckResult {
        val d = effectiveDepth
        val c = if (dropPanelWidth > 0) dropPanelWidth else columnSize

        // Critical perimeter at d/2 from column/drop face
        val bo = 4.0 * (c + d)  // mm — interior column
        val criticalArea = (c + d) * (c + d)  // mm² (tributary area within perimeter)

        // Factored shear force
        val tributaryArea = panelLength * panelWidth / 1e6  // m²
        val Vu = totalLoad * tributaryArea  // kN (simplified — full panel load)
        val VuNet = max(Vu - 0.0, 0.0)  // No subtraction for simplicity (conservative)

        // SBC 304 §8.6: vc = 0.33 × √fc' (SBC uses 0.33 vs ACI's 0.17 for punching)
        // Actually SBC uses same as ACI for two-way shear: vc = 0.33√fc' for β=1.0
        val vc = 0.33 * sqrt(fcPrime)  // MPa (N/mm²)
        val phiVc = PHI_SHEAR * vc * bo * d / 1000.0  // kN

        // Also check β = 1.0 (no eccentricity) case
        val vcBeta1 = 0.33 * sqrt(fcPrime)
        val phiVcBeta1 = PHI_SHEAR * vcBeta1 * bo * d / 1000.0

        // Maximum shear capacity (SBC 304 §8.6.3): vn_max = 0.5√fc'
        val vnMax = 0.5 * sqrt(fcPrime)
        val phiVnMax = PHI_SHEAR * vnMax * bo * d / 1000.0

        val isSafe = VuNet <= phiVc
        val shearHeadsRequired = VuNet > phiVc && VuNet <= phiVnMax

        val warnings = mutableListOf<String>()
        if (shearHeadsRequired) {
            warnings.add("%s: Shear reinforcement (studs/stirrups) required — Vu=%.0f > φVc=%.0f kN"
                .format(codeRef, VuNet, phiVc))
        }
        if (VuNet > phiVnMax) {
            warnings.add("%s: Maximum shear exceeded — redesign slab (increase thickness or drop panel)"
                .format(codeRef))
        }

        return PunchingShearCheckResult(
            appliedShear = VuNet,
            shearCapacity = phiVc,
            utilizationRatio = VuNet / phiVc.coerceAtLeast(1.0),
            isSafe = isSafe,
            criticalPerimeter = bo,
            shearHeadsRequired = shearHeadsRequired,
            codeReference = codeRef,
            warnings = warnings
        )
    }

    /**
     * Crack width check per SBC 304 with hot climate factor
     * Uses Gergely-Lutz equation with SBC modification for Saudi climate
     *
     * SBC modification: wk × 1.25 for hot/arid climate (thermal cycling)
     * Allowable crack width: 0.30 mm (interior), 0.20 mm (exterior/coastal)
     */
    private fun checkCrackWidthSBC(
        fcPrime: Double,
        fy: Double,
        asProvided: Double,
        effectiveDepth: Double,
        slabThickness: Double,
        momentPerMeter: Double,
        totalLoad: Double,
        span: Double,
        exposure: ExposureClass,
        warnings: MutableList<String>
    ): CrackWidthCheckResult {
        val d = effectiveDepth
        val h = slabThickness
        val b = 1000.0
        val As = asProvided

        // Service moment (approximate: factored / 1.5)
        val Ms = momentPerMeter / 1.5
        val n = 200000.0 / (4700.0 * sqrt(fcPrime))  // Es / Ec
        val rho = As / (b * d)
        val fs = max(Ms * 1e6 / (As * d * 0.85), fy * 0.5)  // Service stress in steel (N/mm²)

        // Gergely-Lutz equation: w = 0.076 × fs × (dc × A)^(1/3) / (d × 1e5)
        // Simplified for slabs:
        val dc = h - d  // distance from extreme tension fiber to steel center
        val A = b * dc  // concrete area per bar
        val crackWidthBase = 0.076 * fs * (dc * A).pow(1.0 / 3.0) / (d * 1e5) * 1000.0  // mm

        val crackWidth = crackWidthBase

        // Allowable per SBC (more restrictive in coastal/severe)
        val allowable = when (exposure) {
            ExposureClass.NORMAL -> 0.30
            ExposureClass.COASTAL -> 0.20
            ExposureClass.SEVERE -> 0.15
        }

        val isSafe = crackWidth <= allowable
        if (!isSafe) {
            warnings.add("SBC 304: Crack width = %.3f mm > allowable %.2f mm (%s) — increase reinforcement or reduce bar spacing"
                .format(crackWidth, allowable, exposure.displayNameEn))
        }

        return CrackWidthCheckResult(
            calculatedWidth = crackWidth,
            allowableWidth = allowable,
            isSafe = isSafe,
            codeReference = "SBC 304 §8.7"
        )
    }

    /**
     * SBC 304 minimum flat plate thickness — Table 8.3.1.1
     * Modified for SBC with hot climate consideration
     */
    private fun getSBCMinFlatPlateThickness(
        shortSpan: Double,  // mm
        longSpan: Double,   // mm
        fy: Double          // MPa
    ): Double {
        val lx = shortSpan / 1000.0
        val ly = longSpan / 1000.0
        val alpha = 0.0  // beam stiffness ratio (0 for flat plate)

        // SBC 304 Table 8.3.1.1 (similar to ACI but with SBC safety margin)
        // For flat plate (no beams): ln/33 (interior panel), ln/30 (exterior)
        val baseThickness = lx * 1000.0 / 33.0

        // Correction for fy (SBC 304)
        val fyFactor = min(1.0, 420.0 / fy.coerceAtLeast(200.0))

        return baseThickness * fyFactor
    }

    /**
     * The three ribbed-slab rows this engine implements. Its own type, not the shared SupportCondition, so the
     * table lookup below has no row for a support type this engine cannot form and needs no refusal for one.
     */
    private enum class RibSupport { SIMPLE, CONTINUOUS, CANTILEVER }

    /**
     * Moment, shear and minimum-thickness coefficients for one ribbed span, by support type, from the
     * SBC 304 §8.12 ribbed-slab table this engine cites.
     */
    private data class RibSupportCoefficients(val moment: Double, val shear: Double, val thicknessDivisor: Double)

    /** One ribbed section designed at the depth of a named bar: the depth, the NA location, and the steel. */
    private data class RibSection(
        val depth: Double,
        val inFlange: Boolean,
        val asRequired: Double,
        val asRequiredPerRib: Double
    )

    private fun ribCoefficients(supportType: RibSupport): RibSupportCoefficients = when (supportType) {
        RibSupport.SIMPLE -> RibSupportCoefficients(1.0 / 8.0, 0.5, 20.0)
        RibSupport.CONTINUOUS -> RibSupportCoefficients(1.0 / 10.0, 0.6, 28.0)
        RibSupport.CANTILEVER -> RibSupportCoefficients(1.0 / 2.0, 1.0, 8.0)
    }

    /**
     * Determine support type from SlabSupportConditions. It can form only the three rows above: a FREE edge
     * is a cantilever, any CONTINUOUS edge is continuous, and everything else is simply supported.
     */
    private fun determineSupportType(conditions: SlabSupportConditions): RibSupport {
        return when {
            conditions.edgeA == EdgeCondition.FREE || conditions.edgeC == EdgeCondition.FREE
                    || conditions.edgeB == EdgeCondition.FREE || conditions.edgeD == EdgeCondition.FREE
            -> RibSupport.CANTILEVER

            conditions.edgeA == EdgeCondition.CONTINUOUS || conditions.edgeC == EdgeCondition.CONTINUOUS
                    || conditions.edgeB == EdgeCondition.CONTINUOUS || conditions.edgeD == EdgeCondition.CONTINUOUS
            -> RibSupport.CONTINUOUS

            else -> RibSupport.SIMPLE
        }
    }

}