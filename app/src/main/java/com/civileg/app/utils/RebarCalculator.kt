package com.civileg.app.utils


import com.civileg.app.domain.calculations.ecp.EcpCrackWidth
import kotlin.math.*

/**
 * Comprehensive Rebar Calculator supporting ECP 203, ACI 318 and SBC 304.
 * Note: SBC 304-2018 adopts the ACI 318 methodology with Saudi modifications,
 * so SBC_304 uses the ACI 318 development-length / splice formulas labelled
 * as SBC 304 (documented in the notes of each result).
 * Covers weight, area, development length, lap splice, spacing, bundling,
 * rebar scheduling, and crack width calculations.
 */
object RebarCalculator {

    // ── Standard metric bar diameters (mm) ──
    val STANDARD_DIAMETERS = listOf(
        6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40
    )

    // ── Design Code enum ──
    enum class DesignCode { ECP_203, ACI_318, SBC_304 }

    // ── Lap type ──
    enum class LapType { TENSION, COMPRESSION }

    // ── Element type for schedule ──
    enum class ElementType { BEAM, SLAB, COLUMN }

    // ══════════════════════════════════════════════════════════════
    //  DATA CLASSES
    // ══════════════════════════════════════════════════════════════

    data class BarProperties(
        val diameter: Double,       // mm
        val weightPerMeter: Double, // kg/m
        val area: Double,           // mm²
        val weightPerBundle: Double // kg (20m bundle)
    )

    data class WeightResult(
        val weightPerMeter: Double,
        val totalWeight: Double,
        val totalLength: Double,
        val quantity: Int,
        val diameter: Double
    )

    data class DevelopmentLengthResult(
        val basicLd: Double,
        val modifiedLd: Double,
        val code: DesignCode,
        val topBarModifier: Double,
        val confinementModifier: Double,
        val excessRebarModifier: Double,
        val notes: List<String>
    )

    data class LapSpliceResult(
        val lapLength: Double,
        val lapType: LapType,
        val basicLd: Double,
        val modifier: Double,
        val code: DesignCode
    )

    data class SpacingResult(
        val minimumSpacing: Double,
        val clearSpacing: Double,
        val governingCriterion: String,
        val maxBarsInWidth: Int,
        val requiredWidth: Double
    )

    data class BundledBarResult(
        val numberOfBars: Int,
        val individualDiameter: Double,
        val equivalentDiameter: Double,
        val equivalentArea: Double,
        val equivalentWeightPerMeter: Double
    )

    data class RebarScheduleItem(
        val mark: String,
        val diameter: Int,
        val numberOfBars: Int,
        val barLength: Double,
        val totalLength: Double,
        val weightPerMeter: Double,
        val totalWeight: Double,
        val shape: String,
        val description: String
    )

    data class RebarScheduleResult(
        val elementType: ElementType,
        val items: List<RebarScheduleItem>,
        val totalWeight: Double,
        val totalBars: Int
    )

    data class CrackWidthResult(
        val crackWidth: Double,
        val meanStrain: Double,
        val effectiveModularRatio: Double,
        val steelStress: Double,
        val barSpacing: Double,
        val coverToBarCenter: Double,
        val isAcceptable: Boolean,
        val limitingCrackWidth: Double,
        val notes: List<String>,
        /** ECP exposure class of Table 4-11 that carried the limit. */
        val exposureClassNumber: Int? = null,
        /** Average crack spacing s_rm, Eq 4-84, mm. */
        val crackSpacingMm: Double = 0.0,
        /** rho_r = A_s / A_cef, printed 4-70. */
        val rhoR: Double = 0.0
    )

    // ══════════════════════════════════════════════════════════════
    //  WEIGHT CALCULATIONS
    // ══════════════════════════════════════════════════════════════

    /**
     * Weight per meter for metric rebar: w = d² / 162.2 (kg/m)
     * Derived from: w = ρ * A = 7850 kg/m³ * π * d² / (4 * 1e6)
     */
    fun weightPerMeter(diameterMm: Double): Double {
        return diameterMm.pow(2) / 162.2
    }

    /**
     * Total weight for given quantity and bar length.
     */
    fun totalWeight(
        diameterMm: Double,
        barLengthM: Double,
        quantity: Int
    ): WeightResult {
        val wpm = weightPerMeter(diameterMm)
        val totalLength = barLengthM * quantity
        return WeightResult(
            weightPerMeter = wpm,
            totalWeight = wpm * totalLength,
            totalLength = totalLength,
            quantity = quantity,
            diameter = diameterMm
        )
    }

    /**
     * Weight per bundle (standard 20m bars).
     */
    fun weightPerBundle(diameterMm: Double, barsPerBundle: Int = 1, bundleLengthM: Double = 20.0): Double {
        return weightPerMeter(diameterMm) * barsPerBundle * bundleLengthM
    }

    /**
     * Get complete bar properties for a given diameter.
     */
    fun getBarProperties(diameterMm: Double): BarProperties {
        val wpm = weightPerMeter(diameterMm)
        val area = barArea(diameterMm)
        return BarProperties(
            diameter = diameterMm,
            weightPerMeter = wpm,
            area = area,
            weightPerBundle = wpm * 20.0
        )
    }

    /**
     * Get properties for all standard diameters.
     */
    fun getAllBarProperties(): List<BarProperties> {
        return STANDARD_DIAMETERS.map { getBarProperties(it.toDouble()) }
    }

    // ══════════════════════════════════════════════════════════════
    //  AREA CALCULATIONS
    // ══════════════════════════════════════════════════════════════

    /**
     * Cross-sectional area of a single bar: A = π * d² / 4
     */
    fun barArea(diameterMm: Double): Double {
        return PI * diameterMm.pow(2) / 4.0
    }

    /**
     * Total area for multiple bars.
     */
    fun totalArea(diameterMm: Double, numberOfBars: Int): Double {
        return barArea(diameterMm) * numberOfBars
    }

    /**
     * Find the minimum number of bars of given diameter to achieve required area.
     */
    fun minBarsForArea(requiredArea: Double, diameterMm: Double): Int {
        val singleArea = barArea(diameterMm)
        return ceil(requiredArea / singleArea).toInt().coerceAtLeast(1)
    }

    /**
     * Find bars that provide area >= required, returning (diameter, count) pairs.
     */
    fun findBarCombination(requiredArea: Double): List<Pair<Int, Int>> {
        val results = mutableListOf<Pair<Int, Int>>()
        for (dia in STANDARD_DIAMETERS) {
            val count = minBarsForArea(requiredArea, dia.toDouble())
            results.add(dia to count)
        }
        return results
    }

    // ══════════════════════════════════════════════════════════════
    //  DEVELOPMENT LENGTH
    // ══════════════════════════════════════════════════════════════

    /**
     * Calculate development length per ECP 203.
     * Ld = (0.5 * fy / sqrt(fcu)) * dia * modifiers
     */
    fun developmentLengthECP(
        diameterMm: Double,
        fy: Double,     // N/mm² (yield strength)
        fcu: Double,    // N/mm² (concrete compressive strength)
        isTopBar: Boolean = false,
        isConfined: Boolean = false,
        excessReinforcementRatio: Double = 1.0, // As provided / As required
        barType: String = "deformed" // "deformed" or "plain"
    ): DevelopmentLengthResult {
        val notes = mutableListOf<String>()

        // Basic development length
        var basicLd = (0.5 * fy / sqrt(fcu)) * diameterMm
        notes.add("Basic Ld = (0.5 × $fy / √$fcu) × $diameterMm = ${"%.1f".format(basicLd)} mm")

        // Bar type modifier
        val barTypeModifier = if (barType == "plain") 1.4 else 1.0
        if (barType == "plain") notes.add("Plain bar modifier: ×1.4")

        // Top bar modifier (ECP 203: 1.3 for horizontal bars with >300mm fresh concrete below)
        val topBarModifier = if (isTopBar) 1.3 else 1.0
        if (isTopBar) notes.add("Top bar modifier (fresh concrete > 300mm below): ×1.3")

        // Confinement modifier
        val confinementModifier = if (isConfined) 0.7 else 1.0
        if (isConfined) notes.add("Confinement modifier (tied/stirrup confined): ×0.7")

        // Excess reinforcement modifier
        val excessModifier = if (excessReinforcementRatio > 1.0) {
            val m = 1.0 / excessReinforcementRatio
            m
        } else {
            1.0
        }
        if (excessReinforcementRatio > 1.0) {
            notes.add("Excess reinforcement (As/As,req = ${"%.2f".format(excessReinforcementRatio)}): ×${"%.2f".format(excessModifier)}")
        }

        val modifiedLd = basicLd * barTypeModifier * topBarModifier * confinementModifier * excessModifier

        // Minimum development length per ECP 203
        val minLd = maxOf(12.0 * diameterMm, 200.0)
        val finalLd = maxOf(modifiedLd, minLd)

        if (modifiedLd < minLd) {
            notes.add("Minimum Ld = max(12d, 200mm) = $minLd mm applied")
        }

        return DevelopmentLengthResult(
            basicLd = basicLd,
            modifiedLd = finalLd,
            code = DesignCode.ECP_203,
            topBarModifier = topBarModifier,
            confinementModifier = confinementModifier,
            excessRebarModifier = excessModifier,
            notes = notes
        )
    }

    /**
     * Calculate development length per ACI 318.
     * Ld = (fy * ψt * ψe * ψs) / (1.1 * λ * sqrt(f'c)) * db
     * Simplified for normal weight concrete, deformed bars.
     */
    fun developmentLengthACI(
        diameterMm: Double,
        fy: Double,       // psi
        fPrimeC: Double,  // psi
        isTopBar: Boolean = false,
        isConfined: Boolean = false,
        excessReinforcementRatio: Double = 1.0,
        epoxyCoated: Boolean = false,
        lightweightConcrete: Boolean = false
    ): DevelopmentLengthResult {
        val notes = mutableListOf<String>()

        // Convert mm to inches for ACI formulas (1 inch = 25.4 mm)
        val db = diameterMm / 25.4

        // Location modifier ψt
        val psiT = if (isTopBar) 1.3 else 1.0
        if (isTopBar) notes.add("Top bar modifier ψt = 1.3")

        // Coating modifier ψe
        val psiE = when {
            epoxyCoated && diameterMm <= 19.0 -> 1.5
            epoxyCoated -> 1.2
            else -> 1.0
        }
        if (epoxyCoated) notes.add("Epoxy coating modifier ψe = $psiE")

        // Bar size modifier ψs
        val psiS = if (diameterMm <= 19.0) 1.0 else 1.0
        notes.add("Bar size modifier ψs = $psiS")

        // Lightweight modifier λ
        val lambda = if (lightweightConcrete) 0.75 else 1.0
        if (lightweightConcrete) notes.add("Lightweight concrete modifier λ = 0.75")

        // Basic development length (inches)
        var basicLdIn = (fy * psiT * psiE * psiS) / (1.1 * lambda * sqrt(fPrimeC)) * db
        notes.add("Basic Ld = (${"%.0f".format(fy)} × $psiT × $psiE × $psiS) / (1.1 × $lambda × √${"%.0f".format(fPrimeC)}) × ${"%.3f".format(db)}")

        // Convert to mm
        var basicLdMm = basicLdIn * 25.4

        // Confinement modifier
        val confinementModifier = if (isConfined) 0.67 else 1.0
        if (isConfined) notes.add("Confinement modifier: ×0.67")

        // Excess reinforcement
        val excessModifier = if (excessReinforcementRatio > 1.0) {
            1.0 / excessReinforcementRatio
        } else 1.0
        if (excessReinforcementRatio > 1.0) {
            notes.add("Excess reinforcement: ×${"%.2f".format(excessModifier)}")
        }

        val modifiedLdMm = basicLdMm * confinementModifier * excessModifier

        // Minimum per ACI 318
        val minLd = 300.0
        val finalLd = maxOf(modifiedLdMm, minLd)

        if (modifiedLdMm < minLd) {
            notes.add("Minimum Ld = 300mm applied")
        }

        return DevelopmentLengthResult(
            basicLd = basicLdMm,
            modifiedLd = finalLd,
            code = DesignCode.ACI_318,
            topBarModifier = psiT,
            confinementModifier = confinementModifier,
            excessRebarModifier = excessModifier,
            notes = notes
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  LAP SPLICE LENGTH
    // ══════════════════════════════════════════════════════════════

    /**
     * Lap splice length calculation.
     * Tension: Class A splice = 1.0*Ld, Class B splice = 1.3*Ld
     * Compression: 1.0*Ld
     */
    fun lapSpliceLength(
        diameterMm: Double,
        fy: Double,
        fcu: Double,
        lapType: LapType,
        code: DesignCode,
        isTopBar: Boolean = false,
        isConfined: Boolean = false,
        spliceClass: String = "B" // "A" or "B"
    ): LapSpliceResult {
        val devResult = when (code) {
            DesignCode.ECP_203 -> developmentLengthECP(
                diameterMm, fy, fcu, isTopBar, isConfined
            )
            DesignCode.ACI_318, DesignCode.SBC_304 -> {
                // Convert to psi (SBC 304 follows ACI 318 methodology)
                val fyPsi = fy * 145.038
                val fcPsi = fcu * 145.038
                val aci = developmentLengthACI(
                    diameterMm, fyPsi, fcPsi, isTopBar, isConfined
                )
                if (code == DesignCode.SBC_304) {
                    aci.copy(
                        code = DesignCode.SBC_304,
                        notes = aci.notes + "SBC 304-2018 adopts ACI 318 methodology with Saudi modifications (psi factors identical)"
                    )
                } else aci
            }
        }

        val modifier = when (lapType) {
            LapType.TENSION -> {
                when (code) {
                    DesignCode.ECP_203 -> if (spliceClass == "A") 1.0 else 1.3
                    DesignCode.ACI_318, DesignCode.SBC_304 -> if (spliceClass == "A") 1.0 else 1.3
                }
            }
            LapType.COMPRESSION -> 1.0
        }

        val lapLength = devResult.modifiedLd * modifier

        return LapSpliceResult(
            lapLength = lapLength,
            lapType = lapType,
            basicLd = devResult.modifiedLd,
            modifier = modifier,
            code = code
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  MINIMUM SPACING
    // ══════════════════════════════════════════════════════════════

    /**
     * Minimum spacing between parallel bars.
     * max(25mm, diameter, aggregate max size + 5mm)
     * Per ECP 203 / ACI 318.
     */
    fun minimumSpacing(
        diameterMm: Double,
        maxAggregateSize: Double = 20.0,
        memberWidth: Double = 0.0
    ): SpacingResult {
        val s1 = 25.0
        val s2 = diameterMm
        val s3 = maxAggregateSize + 5.0

        val minSpacing = maxOf(s1, s2, s3)

        val governingCriterion = when {
            minSpacing == s1 -> "25 mm (code minimum)"
            minSpacing == s2 -> "Bar diameter ($diameterMm mm)"
            else -> "Aggregate size + 5mm ($maxAggregateSize + 5 = $s3 mm)"
        }

        val maxBars = if (memberWidth > 0) {
            val clearCover = 40.0 // typical cover
            val stirrupDia = 10.0 // typical
            val available = memberWidth - 2 * (clearCover + stirrupDia) - diameterMm
            floor(available / (diameterMm + minSpacing)).toInt().coerceAtLeast(0) + 1
        } else 0

        val requiredWidth = if (memberWidth <= 0 && maxBars > 0) {
            2 * 50.0 + (maxBars - 1) * (diameterMm + minSpacing) + diameterMm
        } else memberWidth

        return SpacingResult(
            minimumSpacing = minSpacing,
            clearSpacing = minSpacing,
            governingCriterion = governingCriterion,
            maxBarsInWidth = maxBars,
            requiredWidth = requiredWidth
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  BUNDLED BARS
    // ══════════════════════════════════════════════════════════════

    /**
     * Equivalent diameter for bundled bars.
     * deq = d * √n
     */
    fun bundledBarProperties(
        numberOfBars: Int,
        individualDiameter: Double
    ): BundledBarResult {
        require(numberOfBars in 2..4) { "Bundled bars must be 2 to 4 in a group" }

        val equivalentDiameter = individualDiameter * sqrt(numberOfBars.toDouble())
        val equivalentArea = barArea(individualDiameter) * numberOfBars
        val equivalentWpm = weightPerMeter(individualDiameter) * numberOfBars

        return BundledBarResult(
            numberOfBars = numberOfBars,
            individualDiameter = individualDiameter,
            equivalentDiameter = equivalentDiameter,
            equivalentArea = equivalentArea,
            equivalentWeightPerMeter = equivalentWpm
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  REBAR SCHEDULE GENERATOR
    // ══════════════════════════════════════════════════════════════

    /**
     * Generate a standard rebar schedule for a beam.
     */
    fun generateBeamSchedule(
        beamWidth: Double,       // mm
        beamDepth: Double,       // mm
        beamLength: Double,      // mm
        spanCount: Int,
        topBarsDia: Int,
        topBarsCount: Int,
        bottomBarsDia: Int,
        bottomBarsCount: Int,
        stirrupDia: Int,
        stirrupSpacing: Double,  // mm (c/c)
        cover: Double = 40.0     // mm
    ): RebarScheduleResult {
        val items = mutableListOf<RebarScheduleItem>()
        var markNum = 1

        // Bottom longitudinal bars (straight)
        val bottomBarLength = beamLength * spanCount / 1000.0 // convert to meters
        val bottomItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = bottomBarsDia,
            count = bottomBarsCount * spanCount,
            barLength = bottomBarLength,
            shape = "Straight",
            description = "Bottom longitudinal bars"
        )
        items.add(bottomItem)

        // Top longitudinal bars (over supports, assume 1/3 span each side)
        val topBarLength = beamLength * 2.0 / 3.0 / 1000.0
        val topItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = topBarsDia,
            count = topBarsCount * (spanCount + 1),
            barLength = topBarLength,
            shape = "Straight",
            description = "Top bars over supports"
        )
        items.add(topItem)

        // Stirrups
        val stirrupWidth = beamWidth - 2 * cover + 2 * stirrupDia
        val stirrupHeight = beamDepth - 2 * cover + 2 * stirrupDia
        val stirrupPerimeter = 2 * (stirrupWidth + stirrupHeight) + 2 * 10 * stirrupDia // 10d hook
        val stirrupLengthMm = stirrupPerimeter
        val totalBeamLengthMm = beamLength * spanCount
        val numberOfStirrups = ceil(totalBeamLengthMm / stirrupSpacing).toInt() + 1

        val stirrupItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = stirrupDia,
            count = numberOfStirrups,
            barLength = stirrupLengthMm / 1000.0,
            shape = "Stirrup (rectangular)",
            description = "Shear stirrups @ ${stirrupSpacing}mm c/c"
        )
        items.add(stirrupItem)

        // Top bars in mid-span (hanger bars, 2 bars)
        val hangerItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = minOf(topBarsDia, 12),
            count = 2 * spanCount,
            barLength = bottomBarLength,
            shape = "Straight",
            description = "Top hanger bars"
        )
        items.add(hangerItem)

        return RebarScheduleResult(
            elementType = ElementType.BEAM,
            items = items,
            totalWeight = items.sumOf { it.totalWeight },
            totalBars = items.sumOf { it.numberOfBars }
        )
    }

    /**
     * Generate a standard rebar schedule for a slab.
     */
    fun generateSlabSchedule(
        slabLength: Double,       // m
        slabWidth: Double,        // m
        slabThickness: Double,    // mm
        bottomShortDia: Int,
        bottomShortSpacing: Double, // mm
        bottomLongDia: Int,
        bottomLongSpacing: Double,  // mm
        topShortDia: Int,
        topShortSpacing: Double,
        cover: Double = 20.0
    ): RebarScheduleResult {
        val items = mutableListOf<RebarScheduleItem>()
        var markNum = 1

        // Bottom short direction bars
        val shortBarsCount = ceil(slabWidth * 1000.0 / bottomShortSpacing).toInt() + 1
        val shortItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = bottomShortDia,
            count = shortBarsCount,
            barLength = slabLength,
            shape = "Straight",
            description = "Bottom short span bars @ ${bottomShortSpacing}mm c/c"
        )
        items.add(shortItem)

        // Bottom long direction bars
        val longBarsCount = ceil(slabLength * 1000.0 / bottomLongSpacing).toInt() + 1
        val longItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = bottomLongDia,
            count = longBarsCount,
            barLength = slabWidth,
            shape = "Straight",
            description = "Bottom long span bars @ ${bottomLongSpacing}mm c/c"
        )
        items.add(longItem)

        // Top short direction bars (over supports)
        if (topShortDia > 0) {
            val topShortCount = ceil(slabWidth * 1000.0 / topShortSpacing).toInt() + 1
            val topShortLength = slabLength * 0.25 // 1/4 span each side
            val topItem = createScheduleItem(
                mark = "${markNum++}",
                diameter = topShortDia,
                count = topShortCount,
                barLength = topShortLength,
                shape = "Straight",
                description = "Top short span bars @ ${topShortSpacing}mm c/c"
            )
            items.add(topItem)
        }

        return RebarScheduleResult(
            elementType = ElementType.SLAB,
            items = items,
            totalWeight = items.sumOf { it.totalWeight },
            totalBars = items.sumOf { it.numberOfBars }
        )
    }

    /**
     * Generate a standard rebar schedule for a column.
     */
    fun generateColumnSchedule(
        columnWidth: Double,    // mm
        columnDepth: Double,    // mm
        columnHeight: Double,   // m
        mainBarsDia: Int,
        mainBarsCount: Int,
        tiesDia: Int,
        tiesSpacing: Double,    // mm
        cover: Double = 40.0
    ): RebarScheduleResult {
        val items = mutableListOf<RebarScheduleItem>()
        var markNum = 1

        // Main longitudinal bars
        val mainItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = mainBarsDia,
            count = mainBarsCount,
            barLength = columnHeight + 0.6, // 0.6m for lapping into footing/slab above
            shape = "Straight",
            description = "Main longitudinal bars"
        )
        items.add(mainItem)

        // Ties / links
        val tieWidth = columnWidth - 2 * cover + 2 * tiesDia
        val tieDepth = columnDepth - 2 * cover + 2 * tiesDia
        val tiePerimeter = 2 * (tieWidth + tieDepth) + 2 * 10 * tiesDia
        val numberOfTies = ceil(columnHeight * 1000.0 / tiesSpacing).toInt() + 1

        val tieItem = createScheduleItem(
            mark = "${markNum++}",
            diameter = tiesDia,
            count = numberOfTies,
            barLength = tiePerimeter / 1000.0,
            shape = "Tie (rectangular)",
            description = "Lateral ties @ ${tiesSpacing}mm c/c"
        )
        items.add(tieItem)

        return RebarScheduleResult(
            elementType = ElementType.COLUMN,
            items = items,
            totalWeight = items.sumOf { it.totalWeight },
            totalBars = items.sumOf { it.numberOfBars }
        )
    }

    private fun createScheduleItem(
        mark: String,
        diameter: Int,
        count: Int,
        barLength: Double,
        shape: String,
        description: String
    ): RebarScheduleItem {
        val wpm = weightPerMeter(diameter.toDouble())
        return RebarScheduleItem(
            mark = mark,
            diameter = diameter,
            numberOfBars = count,
            barLength = barLength,
            totalLength = barLength * count,
            weightPerMeter = wpm,
            totalWeight = wpm * barLength * count,
            shape = shape,
            description = description
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  CRACK WIDTH CALCULATION
    // ══════════════════════════════════════════════════════════════

    /**
     * ECP 203-2025, البند ٤-٣-٢: عرض الشروخ بالمعادلات (٤-٨٣) و(٤-٨٤) و(٤-٨٥) والجدول (٤-١٢), printed 4-67 to 4-70.
     *
     * The three equations are evaluated in [EcpCrackWidth]; this reads a strip of [widthMm] wide and hands it the
     * quantities the print defines. f_s is the service steel stress the user enters. f_sr is the tension-steel stress
     * of the cracked section at the moment that causes the first crack, which is how printed 4-70 defines it.
     *
     * The strip and the cracked section are an app assumption, not a condition of the code: a bar at [barSpacing]
     * repeated across [widthMm] gives the steel area, and the tension zone runs 2.5 × the cover to the steel
     * centroid (printed 4-70).
     *
     * A null exposure class means no Table 4-12 limit, so there is no result at all.
     */
    fun crackWidth(
        steelStress: Double,
        barDiameter: Double,
        barSpacing: Double,
        coverToBarCenter: Double,
        fcu: Double,
        widthMm: Double,
        effectiveDepthMm: Double,
        exposureClass: EcpCrackWidth.ExposureClass?,
        es: Double = 200000.0
    ): CrackWidthResult? {
        val exposure = exposureClass ?: return null
        if (barSpacing <= 0.0 || barDiameter <= 0.0) return null
        if (widthMm <= 0.0 || effectiveDepthMm <= 0.0 || coverToBarCenter <= 0.0) return null
        if (steelStress <= 0.0 || fcu <= 0.0) return null

        val notes = mutableListOf<String>()

        // Steel area of one bar repeated at barSpacing across the strip.
        val barArea = PI * barDiameter * barDiameter / 4.0
        val steelArea = barArea / barSpacing * widthMm
        val h = effectiveDepthMm + coverToBarCenter

        // Cracked section: b·x²/2 = n·As·(d − x)
        val ec = 4400.0 * sqrt(fcu)
        val n = es / ec
        val nAs = n * steelArea
        val x = (-nAs + sqrt(nAs * nAs + 2.0 * widthMm * nAs * effectiveDepthMm)) / widthMm
        val icr = widthMm * x.pow(3) / 3.0 + nAs * (effectiveDepthMm - x).pow(2)
        val lever = effectiveDepthMm - x
        if (lever <= 0.0) return null

        // Moment that causes the first crack, and the steel stress it produces (printed 4-70).
        val ig = widthMm * h.pow(3) / 12.0
        val fct = 0.62 * sqrt(fcu)
        val mcr = fct * ig / (h / 2.0)
        val fsr = n * mcr * lever / icr

        val crack = EcpCrackWidth.compute(
            EcpCrackWidth.Section(
                exposureClass = exposure,
                barDiameterMm = barDiameter,
                tensionSteelMm2 = steelArea,
                widthMm = widthMm,
                tensionFaceToSteelCentroidMm = coverToBarCenter,
                serviceSteelStressMpa = steelStress,
                firstCrackSteelStressMpa = fsr,
                steelModulusMpa = es
            )
        ) ?: return null

        notes.add("A_s = ${"%.0f".format(steelArea)} mm² per ${"%.0f".format(widthMm)} mm strip (Ø${"%.0f".format(barDiameter)} @ ${"%.0f".format(barSpacing)} mm)")
        notes.add("h_eff = ${"%.1f".format(crack.effectiveTensionDepthMm)} mm, ρ_r = A_s / (b · h_eff) = ${"%.4f".format(crack.rhoR)}")
        notes.add("s_rm = 50 + 0.25 · k1 · k2 · φ / ρ_r = ${"%.1f".format(crack.srmMm)} mm (Eq 4-84)")
        notes.add("ε_sm = (f_s / E_s) · [1 − β1 · β2 · (f_sr / f_s)²] = ${"%.6f".format(crack.epsilonSm)} (Eq 4-85)")
        notes.add("w_k = β · s_rm · ε_sm = ${"%.3f".format(crack.wkMm)} mm (Eq 4-83)")
        notes.add("Limit for exposure class ${crack.classNumber}: ${"%.2f".format(crack.limitMm)} mm (Table 4-12)")
        notes.add(
            if (crack.withinLimit) {
                "✓ w_k ${"%.3f".format(crack.wkMm)} mm ≤ ${"%.2f".format(crack.limitMm)} mm — OK"
            } else {
                "✗ w_k ${"%.3f".format(crack.wkMm)} mm > ${"%.2f".format(crack.limitMm)} mm — NOT OK"
            }
        )

        return CrackWidthResult(
            crackWidth = crack.wkMm,
            meanStrain = crack.epsilonSm,
            effectiveModularRatio = n,
            steelStress = steelStress,
            barSpacing = barSpacing,
            coverToBarCenter = coverToBarCenter,
            isAcceptable = crack.withinLimit,
            limitingCrackWidth = crack.limitMm,
            notes = notes,
            exposureClassNumber = crack.classNumber,
            crackSpacingMm = crack.srmMm,
            rhoR = crack.rhoR
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  HELPER FORMATTING
    // ══════════════════════════════════════════════════════════════

    fun formatWeight(value: Double): String = "%.3f".format(value)
    fun formatArea(value: Double): String = "%.1f".format(value)
    fun formatLength(value: Double): String = "%.1f".format(value)
}
