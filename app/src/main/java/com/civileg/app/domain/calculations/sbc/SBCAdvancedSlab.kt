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
 * - Seismic requirements per SBC 304 Chapter 18: 18.12 for a slab acting as a diaphragm,
 *   18.14 for a member not designated as part of the seismic-force-resisting system
 * - Hot climate crack width and deflection factors
 *
 * المراجع:
 * - SBC 304 البند 8 (البلاطات)
 * - SBC 304 البند 8.10 (طريقة التصميم المباشر)
 * - SBC 304 البند 8.4 (البلاطات المقلوبة/البردورية)
 * - SBC 304 البند 18 (متطلبات الزلازل)
 * - SBC 304 البند 22.6 (الثقب)
 * - SBC 304 الجدول 8.10.2.2 (توزيع العزوم)
 */
class SBCAdvancedSlab {

    companion object {
        // SBC 304 Strength Reduction Factors (Bond 9.3)
        private const val PHI_FLEXURE = 0.90
        private const val PHI_SHEAR = 0.75

        // SBC 304-8.4: Minimum reinforcement ratio (equals ACI 7.6.1.1)
        private const val MIN_REIN_RATIO = 0.0018

        // SBC 304 Material Conversion: f'c = 0.8 x fcu. (This comment used to say 0.67 x fcu / gamma_c =
        // 0.447 fcu, which nothing here computes: SBC 304 follows ACI 318 and takes f'c = 0.8 fcu. The comment
        // was wrong, the constant was right.)
        private const val FCU_TO_FC_PRIME_FACTOR = 0.8  // SBC 304 follows ACI 318: f'c = 0.8 x fcu
        private const val GAMMA_C = 1.5

        // Saudi market bar diameters (mm) — standard in Saudi construction
        val SAUDI_BAR_DIAMETERS = listOf(14.0, 16.0, 20.0, 25.0, 32.0)

        /**
         * The half-bar the rib's effective depth is seeded on, in mm: the "estimated ~10mm for d~25" this line has
         * always carried, which is half of a Dia 20. It is a SEED, not a design decision - the rib's bar is chosen
         * below and the depth is re-formed on it once, which the site says in a comment.
         */
        private const val RIB_SEED_HALF_BAR_MM = 10.0

        // Hot climate factors — SBC modification for Saudi environment
        /** Hot-climate deflection multiplier, an engineer's choice with no clause behind it. The page starts its
         *  input at this value and the engine applies it when a caller names no factor, so no caller loses the
         *  multiplier by omission; a caller that wants no adjustment passes 1.0 and the result prints x1.00. */
        const val DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR = 1.15

        // SBC 304 18.12.7.1: the minimum reinforcement ratio for diaphragms follows 24.4, and
        // reinforcement spacing each way in floor or roof systems shall not exceed 450 mm.
        private const val SEISMIC_MAX_BAR_SPACING = 450.0         // mm, SBC 304 18.12.7.1

        /** SBC 304 24.4 (Table 24.4.3.2) shrinkage and temperature ratio of the GROSS area, which
         *  18.12.7.1 makes the diaphragm minimum: 0.0020 for fy below 420, otherwise the greater of
         *  0.0018 x 420/fy and 0.0014. */
        /** SBC 304 Table 7.6.1.1 (one-way slabs) and Table 8.6.1.1 (two-way slabs), which print the same
         *  values: 0.0020 of the gross area below fy 420, and the greater of 0.0018 x 420/fy and 0.0014 above it. */
        fun slabMinRatio(fy: Double): Double =
            if (fy < 420.0) 0.0020 else maxOf(0.0018 * 420.0 / fy, 0.0014)

        fun diaphragmMinRatio(fy: Double): Double =
            if (fy < 420.0) 0.0020 else maxOf(0.0018 * 420.0 / fy, 0.0014)

        /** SBC 304 18.12.7.1(b) allows 450 mm each way in floor and roof systems, and 24.4.3.3
         *  limits shrinkage and temperature reinforcement spacing to the lesser of 4h and 300 mm. The
         *  same bars carry both duties, so both limits bind and the smaller governs. On a 200 mm slab
         *  that is 300 mm, not the 450 mm 18.12.7.1(b) alone would allow. */
        fun diaphragmMaxSpacing(slabThickness: Double): Double =
            minOf(SEISMIC_MAX_BAR_SPACING, 4.0 * slabThickness, 300.0)

        // The application's flat-plate floor (mm). NOT Table 8.3.1.1: the table gives l/30 to l/36 divisors with
        // an absolute minimum of 125 mm without drop panels and 100 mm with them (8.3.1.1 (a), (b)). 200 mm is
        // this application's own, stricter than either, and every note that uses it says so.
        private const val FLAT_PLATE_MIN_THICKNESS = 200.0
        private const val RIB_MIN_WIDTH = 100.0                   // mm, SBC 304 9.8.1.2
        /** SBC 304 9.8.1.4 caps the CLEAR spacing between ribs at 750 mm, not the centre-to-centre spacing. */
        private const val RIB_MAX_CLEAR_SPACING = 750.0            // mm, clear
        /** SBC 304 9.8.3.1: with removable forms or fillers not complying with 9.8.2.1, the slab over the
         *  ribs is at least the greater of one-twelfth the clear rib spacing and 50 mm. */
        private const val TOPPING_MIN_THICKNESS = 50.0            // mm, 9.8.3.1

        // SBC 304 22.6: Punching shear
        private const val BETA_1_DEFAULT = 0.85                   // for fc' <= 28 MPa

        // SBC Fire resistance — minimum thickness for 1hr/2hr fire rating
        private const val FIRE_1HR_MIN_THICKNESS = 150.0
        private const val FIRE_2HR_MIN_THICKNESS = 200.0

    }

    /**
     * SBC 304 Table 20.6.1.3.1 — "Specified concrete cover for cast-in-place nonprestressed
     * concrete members", read from the SBC 304 print in our files. One entry per printed row:
     * exposure condition, member, reinforcement and the millimetres the table gives.
     *
     * The engine never picks a row, holds no value outside this table and has no fallback: a caller
     * that names no row gets no design. A corrosive environment has no row here — 20.6.1.4.1
     * says the cover "shall be increased as deemed necessary" and defers to the
     * exposure categories in 19.3, so that cover is an engineering judgement, not a table value.
     *
     * جدول 20.6.1.3.1 من SBC 304 — الغطاء الخرساني المحدد، صف واحد لكل صف مطبوع.
     * المحرك لا يختار صفاً ولا يحمل رقماً خارج هذا الجدول. البيئة التآكلية بلا صف في الجدول:
     * البند 20.6.1.4.1 يترك الزيادة للتقدير الهندسي وفق فئات التعرض في البند 19.3.
     */
    enum class SbcCoverRow(
        val conditionEn: String,
        val conditionAr: String,
        val memberEn: String,
        val memberAr: String,
        val reinforcementEn: String,
        val coverMm: Double
    ) {
        CAST_AGAINST_GROUND(
            "Cast against and permanently in contact with ground",
            "مصبوبة على الأرض وملامسة للتربة بشكل دائم",
            "All", "الكل", "All", 75.0),
        EXPOSED_DIA_18_TO_50(
            "Exposed to weather or in contact with ground",
            "معرضة للجو أو ملامسة للتربة",
            "All", "الكل", "Dia 18 through Dia 50 bars", 50.0),
        EXPOSED_DIA_16_AND_SMALLER(
            "Exposed to weather or in contact with ground",
            "معرضة للجو أو ملامسة للتربة",
            "All", "الكل", "Dia 16 bar, MW200 or MD200 wire, and smaller", 40.0),
        NOT_EXPOSED_SLAB_DIA_40_50(
            "Not exposed to weather or in contact with ground",
            "غير معرضة للجو أو للتربة",
            "Slabs, joists, and walls", "البلاطات والكمرات الفرعية والجدران", "Dia 40 and Dia 50 bars", 40.0),
        NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER(
            "Not exposed to weather or in contact with ground",
            "غير معرضة للجو أو للتربة",
            "Slabs, joists, and walls", "البلاطات والكمرات الفرعية والجدران", "Dia 36 bar and smaller", 20.0),
        NOT_EXPOSED_BEAM_COLUMN(
            "Not exposed to weather or in contact with ground",
            "غير معرضة للجو أو للتربة",
            "Beams, columns, pedestals, and tension ties",
            "الكمرات والأعمدة والقوائم وأربطة الشد",
            "Primary reinforcement, stirrups, ties, spirals, and hoops", 40.0);

        /** The row as the sheet prints it: table, condition, member, bars, millimetres. */
        val noteEn: String
            get() = "Concrete cover ${coverMm.toInt()} mm — SBC 304 Table 20.6.1.3.1: " +
                "$conditionEn; $memberEn; $reinforcementEn"

        val noteAr: String
            get() = "الغطاء الخرساني ${coverMm.toInt()} مم — SBC 304 جدول 20.6.1.3.1: " +
                "$conditionAr؛ $memberAr؛ $reinforcementEn"
    }

    /** The refusal a caller gets for naming no row, or for asking the engine to invent a corrosive cover. */
    private fun noCoverRow(): Nothing = throw IllegalArgumentException(
        "SBC 304 Table 20.6.1.3.1 gives the cover by exposure condition and bar size, " +
            "so this design needs the printed row: pass the row that matches the member. The engine has no default. " +
            "For a corrosive environment 20.6.1.4.1 gives no number - it says the cover shall be " +
            "increased as deemed necessary and defers to the exposure categories in 19.3 - so that cover is an " +
            "engineering judgement to be entered, not a row this engine can pick. / " +
            "حدد صف التعرض من جدول 20.6.1.3.1: الغطاء يعتمد على حالة التعرض وقطر السيخ، ولا يختار المحرك صفاً بدلاً منك. " +
            "البيئة التآكلية (20.6.1.4.1) بلا رقم في الجدول وتترك الزيادة للتقدير الهندسي وفق البند 19.3."
    )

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
        coverRow: SbcCoverRow? = null,
        hotClimateDeflectionFactor: Double = DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR
    ): AdvancedSlabResult {
        val cover = coverRow ?: noCoverRow()
        InputGuard.positive("hotClimateDeflectionFactor", hotClimateDeflectionFactor)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("slabType", slabType)

        // SBC 304 Table 5.3.1 per load, not one averaged factor: (dead + live) x 1.55 was neither Eq 5.3.1a
        // nor 5.3.1b, it was over on a dead-heavy slab and under on a live-heavy one, because the right
        // combined factor depends on the D/L ratio. The same row the six kinds print is prepended to the notes.
        val ld = SBCSlabCommon.loads(deadLoad, liveLoad, loadCombination)
        val totalLoad = ld.wu
        val defaultSupports = SlabSupportConditions(EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED)

        return (when (slabType) {
            is SlabType.FlatPlate -> designFlatPlate(fcu, fy, slabType.thickness, slabType.panelLength * 1000.0, slabType.panelWidth * 1000.0, slabType.columnSize, totalLoad, coverRow, hotClimateDeflectionFactor = hotClimateDeflectionFactor).withLoadRow(ld.text)
            is SlabType.FlatSlab -> designFlatSlabWithDropPanels(fcu, fy, slabType.thickness, slabType.dropPanelThickness, slabType.dropPanelSize, slabType.panelLength * 1000.0, slabType.panelWidth * 1000.0, slabType.columnSize, totalLoad, coverRow).withLoadRow(ld.text)
            is SlabType.Hordi -> designOneWayHordiSlab(fcu, fy, slabType.totalThickness, slabType.ribWidth, slabType.ribSpacing, slabType.blockWidth, slabType.blockHeight, slabType.span * 1000.0, slabType.supportConditions, totalLoad, coverRow, hotClimateDeflectionFactor = hotClimateDeflectionFactor).withLoadRow(ld.text)
            is SlabType.Waffle -> com.civileg.app.domain.calculations.base.SBCWaffleReview.advanced(slabType, fcu, fy, false)
            is SlabType.Solid -> SBCSolidSlabKind.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, coverRow.coverMm)
            // One-way: the engine reads only the entered inputs. fcu is the f'c cylinder strength for this kind (no cube conversion), as on the solid slab page.
            is SlabType.OneWay -> SBCOneWaySlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, coverRow.coverMm)
            is SlabType.TwoWay -> SBCTwoWaySlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, coverRow.coverMm)
            is SlabType.PostTensioned -> SBCPostTensionedSlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, coverRow.coverMm)
            is SlabType.Precast -> SBCPrecastSlab.design(slabType, fcu, fy, deadLoad, liveLoad, loadCombination, coverRow.coverMm)
        }).withCoverRow(cover)
    }

    /**
     * The printed cover row every kind carries in its notes, so a sheet can be checked without the app.
     * It goes first, the way the factored-load row does, unless the kind declares a headline: a two-way
     * slab opens with the governing strip, which is the line its flexure card reports, so the cover row
     * sits directly under it rather than above it.
     */
    private fun AdvancedSlabResult.withCoverRow(row: SbcCoverRow): AdvancedSlabResult {
        val at = if (codeNotes.firstOrNull()?.startsWith("Governing strip:") == true) 1 else 0
        return copy(codeNotes = codeNotes.toMutableList().apply { add(at, row.noteEn) })
    }

    /** The factored-load row, first in the notes: the same sentence the six kinds print. */
    private fun AdvancedSlabResult.withLoadRow(row: String): AdvancedSlabResult =
        copy(codeNotes = listOf(row) + codeNotes)

    /**
     * Cantilever slab kind of the advanced page (there is no SlabType for it, so it has its own entry point). fcu is the f'c cylinder strength as entered.
     * It replaces the old designCantileverSlab (deleted: L/8 thickness limit instead of L/10, a no-op balcony flag, an invented development length).
     */
    fun designCantileverKind(
        thickness: Double, cantileverLength: Double, backSpan: Double, width: Double,
        fcu: Double, fy: Double, deadLoad: Double, liveLoad: Double,
        loadCombination: LoadCombination = LoadCombination.DEAD_LIVE,
        coverRow: SbcCoverRow? = null
    ): AdvancedSlabResult {
        val cover = coverRow ?: noCoverRow()
        return SBCCantileverSlab.design(thickness, cantileverLength, backSpan, width, fcu, fy, deadLoad, liveLoad, loadCombination, cover.coverMm)
            .withCoverRow(cover)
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
     * @param coverRow the printed SBC 304 Table 20.6.1.3.1 row this design is covered by
     * @param isSeismic Whether seismic provisions apply (SBC 304 Chapter 18)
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
        coverRow: SbcCoverRow,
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
        val fcPrime = FCU_TO_FC_PRIME_FACTOR * fcu
        codeNotes.add(String.format("fcu=%.0f MPa → fc'=%.1f MPa (SBC: 0.8×fcu)", fcu, fcPrime))

        val cover = coverRow.coverMm
        val effectiveDepth = slabThickness - cover - 8.0  // cover + bar radius (estimated)
        codeNotes.add(String.format("d=%.0f mm = h %.0f mm - cover %.0f mm - 8 mm bar radius", effectiveDepth, slabThickness, cover))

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

        // Punching shear check — SBC 304 §22.6
        val punchingCheck = checkPunchingShear(
            fcPrime = fcPrime,
            columnSize = columnSize,
            effectiveDepth = effectiveDepth,
            totalLoad = totalLoad,
            panelLength = panelLength,
            panelWidth = panelWidth,
            dropPanelWidth = 0.0,  // flat plate has no drop panel
            codeRef = "SBC 304 §22.6"
        )

        if (!punchingCheck.isSafe) {
            warnings.add("SBC §22.6: Punching shear NOT satisfied — consider drop panels or shear reinforcement")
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
        // 8.3.1.1 is two limits in one sentence: the Table 8.3.1.1 value, and an absolute minimum of 125 mm
        // for a slab without drop panels or 100 mm with them (printed 8.3.1.1 (a) and (b)). A slab can clear
        // its table value and still fail the floor, so both bind. This application also floors a flat plate
        // at FLAT_PLATE_MIN_THICKNESS = 200 mm, which the table does not require and this note therefore
        // names as the application's floor rather than as a code value.
        val sbcTableMinMm = getSBCMinFlatPlateThickness(lx * 1000.0, ly * 1000.0, fy)
        val sbcCodeFloorMm = 125.0          // 8.3.1.1(a), slab without drop panels
        val minThicknessSBC = max(FLAT_PLATE_MIN_THICKNESS, max(sbcTableMinMm, sbcCodeFloorMm))
        codeNotes.add(String.format(java.util.Locale.US, "Hot-climate deflection multiplier x%.2f applied to the calculated deflection (engineer's choice, not a code clause)", hotClimateDeflectionFactor))
        // One row, one route. Table 8.3.1.1 deems a flat plate satisfactory on thickness alone; where that
        // minimum is not met, 8.3.2 requires the calculated deflection against Table 24.2.2. The row used to
        // print a calculated deflection beside a verdict that came from the thickness test, which told the
        // reader two different things about the same slab.
        val flatPlateCalcMm = (5.0 * totalLoad * (lx * 1000.0).pow(4)) /
                (384.0 * 25000.0 * 1000.0 * (slabThickness / 12.0).pow(3) * 1000.0) * hotClimateDeflectionFactor
        val flatPlateLimitMm = lx * 1000.0 / 360.0
        val flatPlateDefl = if (slabThickness >= minThicknessSBC - 1e-9) {
            DeflectionNote.thickness(
                code = DesignCode.SBC,
                twoWay = true,
                providedMm = slabThickness,
                requiredMm = sbcTableMinMm,
                basis = "SBC 304 Table 8.3.1.1 flat plate minimum thickness",
                site = "SBCAdvancedSlab.designFlatPlate",
                floors = listOf(
                    "SBC 304 8.3.1.1(a) absolute minimum without drop panels" to sbcCodeFloorMm,
                    "the application's flat-plate floor, which is not a code requirement" to FLAT_PLATE_MIN_THICKNESS
                )
            )
        } else {
            DeflectionNote.calculated(
                code = DesignCode.SBC,
                twoWay = true,
                valueMm = flatPlateCalcMm,
                limitMm = flatPlateLimitMm,
                sentence = String.format(java.util.Locale.US,
                    "SBC 304 8.3.2: calculated deflection %.1f mm against the Table 24.2.2 immediate live-load limit l/360 = %.1f mm",
                    flatPlateCalcMm, flatPlateLimitMm),
                site = "SBCAdvancedSlab.designFlatPlate"
            )
        }
        val deflectionCheck = DeflectionCheckResult(
            immediateDeflection = 0.0,
            longTermDeflection = 0.0,
            calculatedDeflection = if (flatPlateDefl.state == NoteState.CALCULATED) flatPlateCalcMm else 0.0,
            allowableDeflection = flatPlateLimitMm,
            isSafe = flatPlateDefl.satisfied,
            message = flatPlateDefl.text,
            recommendation = if (flatPlateDefl.satisfied)
                "Thickness meets SBC 304 Table 8.3.1.1"
            else
                String.format(java.util.Locale.US,
                    "Increase thickness to at least %.0f mm for Table 8.3.1.1, or design the deflection per 8.3.2",
                    minThicknessSBC)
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
    // 2. FLAT SLAB WITH DROP PANELS — SBC 304 §8.10 + §22.6
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * تصميم البلاطة المسطحة مع أطباق الدعم (Flat Slab with Drop Panels)
     * SBC 304 §8.10 (Direct Design) + §22.6 (Punching with enlarged perimeter)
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
        coverRow: SbcCoverRow,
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
        codeNotes.add("Reference: SBC 304 §8.10, §22.6")

        val fcPrime = FCU_TO_FC_PRIME_FACTOR * fcu
        codeNotes.add(String.format("fcu=%.0f MPa → fc'=%.1f MPa (SBC conversion)", fcu, fcPrime))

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
        val cover = coverRow.coverMm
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

        // Punching shear — SBC 304 §22.6 with drop panel perimeter
        // Critical section at d/2 from face of drop panel (larger perimeter)
        val punchingCheck = checkPunchingShear(
            fcPrime = fcPrime,
            columnSize = dropPanelSize,  // Use drop panel as effective column
            effectiveDepth = effectiveDepth,
            totalLoad = totalLoad,
            panelLength = panelLength,
            panelWidth = panelWidth,
            dropPanelWidth = dropPanelSize,
            codeRef = "SBC 304 §22.6 (with drop panel)"
        )

        if (!punchingCheck.isSafe) {
            warnings.add("SBC §22.6: Punching shear critical — shear studs or enlarged drop panel required")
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
        val sbcTableMinMm = getSBCMinFlatPlateThickness(lx * 1000.0, ly * 1000.0, fy)
        val sbcCodeFloorMm = 100.0          // 8.3.1.1(b), slab with drop panels
        val minThicknessSBC = max(FLAT_PLATE_MIN_THICKNESS, max(sbcTableMinMm, sbcCodeFloorMm))
        val dropPanelDefl = DeflectionNote.thickness(
            code = DesignCode.SBC,
            twoWay = true,
            providedMm = slabThickness,
            requiredMm = sbcTableMinMm,
            basis = "SBC 304 Table 8.3.1.1 flat plate minimum thickness",
            site = "SBCAdvancedSlab.dropPanel",
            floors = listOf(
                "SBC 304 8.3.1.1(b) absolute minimum with drop panels" to sbcCodeFloorMm,
                "the application's flat-plate floor, which is not a code requirement" to FLAT_PLATE_MIN_THICKNESS
            )
        )
        val deflectionCheck = DeflectionCheckResult(
            calculatedDeflection = 0.0,
            allowableDeflection = lx * 1000.0 / 360.0,
            isSafe = dropPanelDefl.satisfied,
            message = dropPanelDefl.text,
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
     * @param isSeismic Accepted for the API. SBC 304 Chapter 18 adds no bar layer to this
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
        coverRow: SbcCoverRow,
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
        // This path designs no support negative moment at all: it forms one span moment. determineSupportType used
        // to fold FIXED into the simply-supported row, so a condition the user declared was answered with a
        // different one, silently. Refuse by name.
        //
        // The refusal is a statement about this app, not about the code. Table 7.3.1.1 is a minimum-thickness table
        // for solid nonprestressed one-way slabs and it says nothing about which support conditions a member may
        // carry, so it cannot be the authority for refusing one; neither do 9.8.1.1 to 9.8.1.6. The message
        // therefore says what the app does not do and offers the route, and it does not claim SBC forbids a fixed
        // edge.
        val edges = listOf(supportConditions.edgeA, supportConditions.edgeB, supportConditions.edgeC, supportConditions.edgeD)
        require(edges.none { it == EdgeCondition.FIXED }) {
            "fixed edge on a ribbed span: this page designs one span moment and forms no support negative " +
                "moment, so a fixed edge cannot be honoured here. SBC 304 does not forbid a fixed edge on a ribbed " +
                "slab - the refusal is this app's scope, not the code's. Declare the edge continuous if the slab is " +
                "monolithic with its support, or design the fixed-end moment on a page that forms one."
        }

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        codeNotes.add("SBC 304: One-Way Hordi/Ribbed Slab")
        codeNotes.add("Reference: SBC 304 9.8")

        val fcPrime = FCU_TO_FC_PRIME_FACTOR * fcu
        codeNotes.add(String.format("fcu=%.0f MPa → fc'=%.1f MPa (SBC conversion)", fcu, fcPrime))

        // SBC 304 9.8.1.2 (rib width), 9.8.1.3 (rib depth against 3.5 x minimum width)
        if (ribWidth < RIB_MIN_WIDTH) {
            warnings.add(String.format("SBC 304 9.8.1.2: Rib width %.0f mm < minimum %.0f mm", ribWidth, RIB_MIN_WIDTH))
        }
        val clearRibSpacing = ribSpacing - ribWidth
        if (clearRibSpacing > RIB_MAX_CLEAR_SPACING) {
            warnings.add(String.format(
                "SBC 304 9.8.1.4: clear rib spacing %.0f mm > %.0f mm (maximum) - the section is outside the " +
                    "9.8.1 limits and is treated as slabs and beams per 9.8.1.8",
                clearRibSpacing, RIB_MAX_CLEAR_SPACING))
        }

        // The web runs from the soffit to the underside of the topping, so its depth IS the block height.
        // totalThickness - blockHeight is the topping, and it is computed once below under that name.
        val ribDepth = blockHeight
        // 9.8.1.3 limits the OVERALL depth of the rib, measured from the top of the slab to the soffit, which is
        // the total thickness - not the stem depth the section is designed on.
        if (totalThickness > 3.5 * ribWidth) {
            warnings.add(String.format("SBC 304 9.8.1.3: Rib overall depth/h (%.1f) > 3.5 — design as beam", totalThickness / ribWidth))
        }

        val toppingThickness = totalThickness - blockHeight
        // 9.8.3.1: with removable forms, or fillers not complying with 9.8.2.1, the slab over the ribs is at least
        // the greater of one-twelfth the clear distance between ribs and 50 mm. 9.8.2.1.1 gives 40 mm for permanent
        // structural fillers, and this page takes no filler type, so it cannot claim that branch: the 50 mm value
        // governs and clear/12 can raise it.
        val minTopping = maxOf(TOPPING_MIN_THICKNESS, clearRibSpacing / 12.0)
        if (toppingThickness < minTopping) {
            warnings.add("SBC 304 9.8.3.1: topping %.0f mm < minimum %.0f mm (greater of clear/12 = %.1f mm and %.0f mm; no filler type is entered, so the removable-forms value governs)"
                .format(toppingThickness, minTopping, clearRibSpacing / 12.0, TOPPING_MIN_THICKNESS))
        }

        codeNotes.add(String.format("Rib: %.0f×%.0f mm, spacing: %.0f mm c/c", ribWidth, ribDepth, ribSpacing))
        codeNotes.add(String.format("Topping: %.0f mm, Block: %.0f×%.0f mm", toppingThickness, blockWidth, blockHeight))

        // Effective depth for rib (main reinforcement)
        val cover = coverRow.coverMm
        // The rib's bar is chosen below, after this depth is formed, so the depth is formed twice: on a half-Dia-20
        // seed (the "estimated ~10mm for d~25" this line has always carried) and then on the bar the rib design chose.
        // ONE PASS, not a fixed point - the bar is not re-chosen at the second depth.
        //
        // There is no topping effective depth on this path and there should not be one. SBC's topping enters as a
        // minimum-thickness check (9.8.3.1) and as the T-beam flange depth hf; its steel is the temperature steel
        // SBCWaffleReview forms as rho x 1000 x topping, which names no bar diameter at all. The effectiveDepthTopping
        // that used to sit on this line subtracted half a Dia 12 from a member nothing ever read, and it is deleted
        // rather than converted: it fed nothing.
        val seedDepth = ribDepth - cover - RIB_SEED_HALF_BAR_MM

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

        // Flexure design for rib (treated as T-beam)
        val bw = ribWidth  // mm
        val bf = ribSpacing  // mm (flange width = rib spacing)
        val hf = toppingThickness  // mm (flange depth = topping)

        // The requirement at the seed depth, computed only so a bar can be chosen from it.
        val (asSeed, _) = ribRequiredAs(fcPrime, fy, Mu, bw, bf, hf, seedDepth)

        // Minimum reinforcement per rib. SBC 304 9.8 gives no rib minimum of its own: a rib is a
        // one-way flexural member, and 9.8.1.8 sends joist construction that misses 9.8.1.1 to 9.8.1.4 to be
        // designed as slabs and beams. The 0.0018 below is therefore an app floor on the web area, not a
        // printed ratio, and no clause number is cited for it.
        val ribConcreteArea = ribWidth * ribDepth
        val asMinPerRib = max(MIN_REIN_RATIO * ribConcreteArea, 2.0 * PI * 10.0 * 10.0 / 4.0)
        val asRequiredPerRib = max(asSeed, asMinPerRib)

        // One bar per rib, which is what the layout below draws: the smallest market diameter whose own
        // area covers the rib requirement. selectSaudiBar is not used here, because it answers a per-metre
        // question (one bar over its own spacing) and a rib quantity is per rib, not per metre.
        val ribBarDia = SAUDI_BAR_DIAMETERS.firstOrNull { PI * it * it / 4.0 >= asRequiredPerRib }
        if (ribBarDia == null) {
            val biggest = SAUDI_BAR_DIAMETERS.last()
            warnings.add(String.format(
                "Rib reinforcement: %.0f mm² per rib exceeds one Φ%.0f mm (%.0f mm²), and this layout draws one bar per rib",
                asRequiredPerRib, biggest, PI * biggest * biggest / 4.0))
        }
        val ribBarDiameter = ribBarDia ?: SAUDI_BAR_DIAMETERS.last()
        val asFinal = PI * ribBarDiameter * ribBarDiameter / 4.0

        // The chosen bar forms the depth the design is reported at, and the requirement is computed there. ONE PASS:
        // the bar is not re-chosen at this depth, so if the requirement grew past the bar the warning below says so
        // rather than a second pass silently making it true.
        val d = ribDepth - cover - ribBarDiameter / 2.0
        val (asRequired, isInFlange) = ribRequiredAs(fcPrime, fy, Mu, bw, bf, hf, d)
        // The requirement the result reports is the one at the depth the design was formed at, with the same app
        // minimum the bar was chosen against. The seed's requirement stays in the note, not in the result.
        val asRequiredAtDesign = max(asRequired, asMinPerRib)

        codeNotes.add(String.format("NA in %s: As_req = %.0f mm² per rib at d=%.0f mm (the Φ%.0f seed depth %.0f mm gave %.0f mm² per rib, and the bar was chosen from that)",
            if (isInFlange) "flange" else "web", asRequired, d, ribBarDiameter, seedDepth, asSeed))
        codeNotes.add(String.format("Rib reinforcement: 1×Φ%.0f mm per rib (As = %.0f mm² per rib)",
            ribBarDiameter, asFinal))
        if (asRequiredAtDesign > asFinal) {
            warnings.add(String.format(
                "Rib reinforcement: at the depth the chosen Φ%.0f bar gives (d=%.0f mm) the rib needs %.0f mm² per rib and the bar provides %.0f mm². One pass: the bar was chosen at the seed depth %.0f mm and is not re-chosen here, so a larger bar may be required",
                ribBarDiameter, d, asRequiredAtDesign, asFinal, seedDepth))
        }

        // Shear check per rib
        val Vu = coefficients.shear * loadPerMeter * spanM  // kN per rib
        val Vc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * bw * d / 1000.0
        val isShearSafe = Vu <= Vc

        if (!isShearSafe) {
            warnings.add("SBC 304 §8.12: Shear in rib exceeds Vc — shear reinforcement needed")
        }

        // Deflection: the Table 7.3.1.1 row for the declared support, then the application's hot-climate
        // factor (DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR, an engineer's choice with no clause behind it).
        val tableThickness = span / coefficients.thicknessDivisor
        val hordiDefl = DeflectionNote.thicknessWithFactor(
            code = DesignCode.SBC,
            twoWay = false,
            providedMm = totalThickness,
            tableRequiredMm = tableThickness,
            factor = hotClimateDeflectionFactor,
            factorName = "hot-climate deflection multiplier",
            basis = "SBC 304 Table 7.3.1.1 for the declared support condition",
            site = "SBCAdvancedSlab.designOneWayHordiSlab"
        )

        val deflectionCheck = DeflectionCheckResult(
            immediateDeflection = 0.0,
            longTermDeflection = 0.0,
            calculatedDeflection = 0.0,  // Simplified — span/thickness check used
            allowableDeflection = spanM * 1000.0 / (if (supportType == RibSupport.CANTILEVER) 180.0 else 250.0),
            isSafe = hordiDefl.satisfied,
            message = hordiDefl.text,
            recommendation = if (hordiDefl.satisfied)
                "Hordi slab thickness adequate"
            else
                String.format(java.util.Locale.US,
                    "Increase total thickness to at least %.0f mm, or design the calculated deflection",
                    tableThickness * hotClimateDeflectionFactor)
        )

        val shearCheckResult = ShearCheckResult(
            appliedShear = Vu, shearCapacity = Vc,
            isSafe = isShearSafe, utilizationRatio = Vu / Vc.coerceAtLeast(0.01),
            criticalSection = d, criticalPerimeter = 2.0 * (ribWidth + d)
        )

        val ribFlexureResult = SlabDesignResult(
            requiredReinforcement = asRequiredAtDesign,
            providedReinforcement = asFinal,
            barDiameter = ribBarDiameter,
            barSpacing = ribSpacing,
            // The one-way hordi requirement: the table thickness times the hot-climate factor, the same
            // expression the deflection note above compares against.
            minThickness = tableThickness * hotClimateDeflectionFactor,
            shearCapacity = Vc,
            // The flexure card's verdict is the flexure comparison. The shear verdict belongs to the
            // shear check above it: a rib short on steel must not read safe because shear passed.
            isSafe = asFinal >= asRequiredAtDesign,
            utilizationRatio = asRequiredAtDesign / asFinal.coerceAtLeast(1.0),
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
                // SBC 304 Chapter 18 sets a minimum ratio and a spacing limit for a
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
        coverRow: SbcCoverRow,
        isSeismic: Boolean = false
    ): AdvancedSlabResult {
        InputGuard.nonNegative("totalLoad", totalLoad)
        // Direct legacy API keeps mm spans; solidHeadSize is not an analysis input.
        return com.civileg.app.domain.calculations.base.SBCWaffleReview.advanced(
            SlabType.Waffle(totalThickness, ribWidth, ribDepth, ribSpacing, shortSpan / 1000.0, longSpan / 1000.0, supportConditions), fcu, fy)
    }


    // ─────────────────────────────────────────────────────────────────────────
    // 6. SEISMIC PROVISIONS — SBC 304 Chapter 18
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * تطبيق متطلبات الزلازل على البلاطة (Seismic Provisions for Slabs)
     * SBC 304 Chapter 18 (earthquake-resistant structures).
     *
     * When seismic load is active:
     * - Minimum reinforcement ratio follows 24.4, on the gross area (18.12.7.1 with Table 24.4.3.2)
     * - Bar spacing each way in a floor or roof system is limited to 450 mm (18.12.7.1)
     *
     * The list above is what this function does. It does not add top reinforcement at supports for moment reversal and
     * it does not extend bottom bars into the support: no seismic clause sets either for a slab, and the note this
     * function writes says so. It makes no thickness adjustment either. The comment used to list the top steel among
     * what happens here, and nothing in the body computed it.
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
        codeNotes.add("SBC 304 Chapter 18: seismic provisions applied (18.12 diaphragm, 18.14 member outside the SFRS)")
        codeNotes.add(String.format("Seismic Zone: %s", seismicZone))

        // SBC 304 Chapter 18 gates on the seismic design category, not on a zone factor. The
        // A-D label is the user's input and is recorded as such; no factor is derived from it or printed,
        // because a factor on a sheet that scales nothing reads as load-bearing to whoever checks it.
        if (seismicZone.uppercase() !in setOf("A", "B", "C", "D")) {
            warnings.add(String.format("Unknown seismic zone '%s' — SBC 304 Chapter 18 does not define one, so no zone-dependent value is applied", seismicZone))
        }

        // SBC 304 18.12.7.1: the diaphragm minimum reinforcement ratio follows 24.4, on the
        // GROSS area (Table 24.4.3.2). The beam As,min term of 9.6.1.2 is not a slab-diaphragm rule and
        // is not applied here.
        val seismicMinRatio = diaphragmMinRatio(fy)
        codeNotes.add("SBC 304 18.12.7.1 with 24.4 (Table 24.4.3.2): diaphragm min rho = %.4f on the gross area (zone '%s' recorded, no factor applied)"
            .format(seismicMinRatio, seismicZone))

        val b = 1000.0
        val asSeismicMin = seismicMinRatio * b * slabThickness
        val diaphragmSpacing = diaphragmMaxSpacing(slabThickness)
        codeNotes.add("SBC 304 18.12.7.1(b) with 24.4.3.3: spacing limit = min(450, 4h, 300) = %.0f mm for h = %.0f mm (18.12.7.1(b) alone would allow 450 mm)"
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

            warnings.add("SBC 304 18.12.7.1 / 24.4: reinforcement increased to the diaphragm minimum: %.0f → %.0f mm²/m"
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

        // SBC 304 18.12.7.1(b) with 24.4.3.3: 450 mm each way, and the lesser of 4h and 300 mm
        // for the shrinkage and temperature bars, which the same bars are.
        if (designResult.barSpacing > diaphragmSpacing) {
            warnings.add("SBC 304 18.12.7.1(b) with 24.4.3.3: spacing reduced from %.0f to %.0f mm (limit min(450, 4h, 300) for h = %.0f mm)"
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
        // span/4 - has no SBC 304 clause behind it. 18.12.8.1 sends diaphragm flexure to Chapter 12
        // and development is Chapter 25; no seismic clause sets a span/4 extension for a slab. It is
        // removed rather than left citing a number the code does not contain.
        codeNotes.add("SBC 304 18.12.8.1: diaphragm flexure is designed per Chapter 12; bar development is Chapter 25. No seismic clause sets a span/4 bottom-bar extension, so none is applied.")

        return designResult.copy(warnings = warnings, codeNotes = codeNotes)
    }

    /**
     * حساب الحد الأدنى لتسليح البلاطة العاملة كحجاب (Diaphragm minimum reinforcement)
     * SBC 304 18.12.7.1 with 24.4 (Table 24.4.3.2): the minimum reinforcement ratio of a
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
        codeNotes.add("SBC 304 18.12.7.1 with 24.4 (Table 24.4.3.2): diaphragm minimum on the gross area")

        // SBC 304 Chapter 18 gates on the seismic design category, not on a zone factor. The
        // A-D label is the user's input and is recorded as such; no factor is derived from it or printed,
        // because a factor on a sheet that scales nothing reads as load-bearing to whoever checks it.
        if (seismicZone.uppercase() !in setOf("A", "B", "C", "D")) {
            warnings.add(String.format("Unknown seismic zone '%s' — SBC 304 Chapter 18 does not define one, so no zone-dependent value is applied", seismicZone))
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
        codeNotes.add("SBC 304 18.12.7.1(b) with 24.4.3.3: spacing limit = min(450, 4h, 300) = %.0f mm for h = %.0f mm (18.12.7.1(b) alone would allow 450 mm)"
            .format(diaphragmSpacing, slabThickness))
        // SBC 304 18.12.6.1: a slab serving as a diaphragm to transmit earthquake forces is
        // at least 50 mm thick.
        codeNotes.add("SBC 304 18.12.6.1: minimum thickness of a slab serving as a diaphragm = 50 mm")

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
     * SBC cylinder conversion: fc' = 0.67 × fcu / γc
     * This is the KEY DIFFERENCE from ACI (which uses 0.8 × fcu)
     */
    private fun sbcFcPrime(fcu: Double): Double = FCU_TO_FC_PRIME_FACTOR * fcu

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

        // Minimum reinforcement, SBC 304 Table 7.6.1.1 for a one-way slab and Table 8.6.1.1 for a two-way
        // one. Both tables print the same values, so one expression serves both: 0.0020 of the gross area below
        // fy 420, and the greater of 0.0018 x 420/fy and 0.0014 at or above it. The beam expression of 9.6.1.2
        // that stood beside this was not a slab rule and is no longer applied here; the ratio is on the GROSS area,
        // which is what both tables print.
        val rhoMin = slabMinRatio(fy)
        codeNotes.add(String.format(
            "Minimum reinforcement: SBC 304 Table 7.6.1.1 / Table 8.6.1.1 (same values), rho = %.4f of the gross area at fy %.0f MPa%s",
            rhoMin, fy,
            if (fy < 420.0) " - 0.0020 below 420" else " - greater of 0.0018 x 420/fy and 0.0014"))

        val rhoFinal = rho.coerceIn(0.0, 0.025)
        // SBC 304 18.12.7.1 with 24.4.3.2: the diaphragm minimum is also a ratio of the GROSS area.
        val asMinDiaphragm = if (isSeismic) diaphragmMinRatio(fy) * b * slabThickness else 0.0
        val asMinFlexure = rhoMin * b * slabThickness
        val asRequired = maxOf(
            rhoFinal * b * effectiveDepth,
            asMinFlexure,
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
     * The steel a rib needs at one effective depth, as a T-beam with the flange the topping gives it, and whether the
     * neutral axis stayed inside that flange. [designOneWayHordiSlab] calls it twice: once at the seed depth, so a bar
     * can be chosen from the requirement, and once at the depth the chosen bar gives. That is one pass, not a fixed
     * point - the bar is not re-chosen at the second depth.
     */
    private fun ribRequiredAs(
        fcPrime: Double, fy: Double, Mu: Double,
        bw: Double, bf: Double, hf: Double, d: Double
    ): Pair<Double, Boolean> {
        val flangeMomentCapacity = 0.85 * fcPrime * bf * hf * (d - hf / 2.0) / 1e6
        return if (Mu <= flangeMomentCapacity) {
            calculateRequiredAs(fcPrime, fy, Mu * 1e6, bf, d) to true
        } else {
            val MuFlange = 0.85 * fcPrime * (bf - bw) * hf * (d - hf / 2.0) / 1e6
            val MuWeb = Mu - MuFlange
            val asWeb = calculateRequiredAs(fcPrime, fy, MuWeb * 1e6, bw, d)
            val asFlange = 0.85 * fcPrime * (bf - bw) * hf / fy
            (asFlange + asWeb) to false
        }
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
     * Punching shear check — SBC 304 §22.6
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

        // SBC 304 §22.6: vc = 0.33 × √fc' (SBC uses 0.33 vs ACI's 0.17 for punching)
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