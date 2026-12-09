package com.civileg.app.utils


import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth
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
    // 6, 8, 10, 12, 14, 16, 20, 25, 28, 32, 40 and 50 are ES 262-2/2021 Table 2 diameters (printed 8).
    // 18, 22 and 36 are not in that table: clause 5 permits other nominal diameters by agreement between
    // producer and purchaser, so they are offered as app values and labelled as such wherever a row names
    // the standard. See Es262RebarTable.rowLabel.
    val STANDARD_DIAMETERS = listOf(
        6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40, 50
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

    /** Why a crack-width check produced no width. A check that could not be made is not a pass. */
    enum class CrackWidthNotComputed(val sentence: String) {
        NO_THICKNESS("The check needs the element thickness.")
    }

    data class CrackWidthResult(
        /** null when the check could not be made; [notComputed] then says why. */
        val crackWidth: Double?,
        val meanStrain: Double?,
        val effectiveModularRatio: Double,
        val steelStress: Double,
        val barSpacing: Double,
        val coverToBarCenter: Double,
        /** null when the check could not be made. */
        val isAcceptable: Boolean?,
        val limitingCrackWidth: Double,
        val notes: List<String>,
        /**
         * Set when the print's limit on fs could not be applied, naming why. The sentence the row
         * shows for it lives in the string resources.
         */
        val capNoteReason: EcpcCrackWidth.CapNote? = null,
        val notComputed: CrackWidthNotComputed? = null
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
     * ECP 203 development length of a deformed bar in tension, section 4-2-5-1:
     * Ld = alpha beta eta (fy / gamma_s) / (4 fbu) * db, with fbu = 0.30 sqrt(fcu / gamma_c),
     * gamma_s = 1.15, gamma_c = 1.5, beta = 0.75 for a deformed bar in tension, alpha = 1.0 for a
     * straight end, and eta = 1.30 for a horizontal bar with more than 300 mm of concrete cast
     * below it. Minimum: 40 db or 300 mm, whichever is larger.
     *
     * The arithmetic is not repeated here. It lives in RcDevelopmentLength.ecpTension, which every
     * other engine in the app calls, so this tool and the beam, slab and detailing engines cannot
     * drift apart. This function maps that result into the tool's shape and applies the
     * excess-reinforcement reduction the tool offers.
     */
    fun developmentLengthECP(
        diameterMm: Double,
        fyMpa: Double,
        fcuMpa: Double,
        isTopBar: Boolean = false,
        excessReinforcementRatio: Double = 1.0
    ): DevelopmentLengthResult {
        val ecp = RcDevelopmentLength.ecpTension(
            fcuMpa = fcuMpa,
            fyMpa = fyMpa,
            dbMm = diameterMm,
            topBarWithMoreThan300mmBelow = isTopBar
        )
        val excessModifier = if (excessReinforcementRatio > 1.0) 1.0 / excessReinforcementRatio else 1.0
        val modified = maxOf(ecp.formulaLength * excessModifier, ecp.minimum)
        val eta = if (isTopBar) 1.30 else 1.00
        val fbu = 0.30 * sqrt(fcuMpa / 1.5)
        val notes = mutableListOf<String>()
        notes.add("ECP 203 section 4-2-5-1, Eq 4-66 with Eq 4-67: Ld = alpha beta eta (fy / gamma_s) / (4 fbu) * db, with fbu = 0.30 sqrt(fcu / gamma_c) = ${"%.3f".format(fbu)} MPa, gamma_s = 1.15, gamma_c = 1.5")
        notes.add("alpha = 1.00 straight end, beta = 0.75 deformed bar, eta = ${"%.2f".format(eta)} (${if (isTopBar) "more than 300 mm of concrete cast below the bar" else "no concrete cast below the bar"})")
        notes.add("Minimum 40 db or 300 mm = ${"%.0f".format(ecp.minimum)} mm${if (ecp.formulaLength < ecp.minimum) "; the minimum governs" else ""}")
        if (excessReinforcementRatio > 1.0) {
            notes.add("Excess reinforcement (As provided / As required = ${"%.2f".format(excessReinforcementRatio)}): x${"%.2f".format(excessModifier)}")
        }
        return DevelopmentLengthResult(
            basicLd = ecp.formulaLength,
            modifiedLd = modified,
            code = DesignCode.ECP_203,
            topBarModifier = eta,
            confinementModifier = 1.0,
            excessRebarModifier = excessModifier,
            notes = notes
        )
    }

    /**
     * ACI 318 and SBC 304 development length of a deformed bar in tension, 25.4.2: ld is the greater
     * of the Table 25.4.2.2 value and 300 mm.
     *
     * Table 25.4.2.2, metric edition, is four numbers: the spacing and cover row gives
     * fy psi_t psi_e / (2.1 lambda sqrt(fc')) db for a bar of 20 mm and under and / (1.7 ...) for a
     * larger bar, and the other-cases row gives / (1.4 ...) and / (1.1 ...). The spacing and cover
     * row needs clear spacing of at least db, clear cover of at least db and minimum ties through
     * ld, or clear spacing of at least 2 db and clear cover of at least db. This tool asks for the
     * cover and the spacing and takes the second of those two conditions; ties are not an input, so
     * a tie-only case cannot reach the shorter row. When the numbers are not entered the row is
     * other cases, and the card says which row it used and why: the longer length is the code's own
     * answer for the case where the condition is not established, not a cover assumed on the user's
     * behalf.
     *
     * fc' is the cylinder strength and the tool's input is the cube strength, so fc' = 0.8 fcu is
     * applied once here and printed. lambda = 1.0 for normalweight concrete and psi_e = 1.0 for an
     * uncoated bar are the code's values for the only concrete and the only bar the tool can mean.
     * The bar size effect is inside the table row, so there is no separate psi_s.
     *
     * The arithmetic lives in RcDevelopmentLength.aciSbcTension for the whole app.
     */
    fun developmentLengthAciSbc(
        diameterMm: Double,
        fyMpa: Double,
        fcuMpa: Double,
        code: DesignCode,
        isTopBar: Boolean = false,
        clearCoverMm: Double? = null,
        clearSpacingMm: Double? = null,
        excessReinforcementRatio: Double = 1.0
    ): DevelopmentLengthResult {
        val sbc = code == DesignCode.SBC_304
        val smallBarLimit = if (sbc) 20.0 else 19.0
        val smallBar = diameterMm <= smallBarLimit
        val coverMet = clearCoverMm != null && clearSpacingMm != null &&
            clearCoverMm >= diameterMm && clearSpacingMm >= 2.0 * diameterMm
        val fcPrime = 0.8 * fcuMpa
        val aci = RcDevelopmentLength.aciSbcTension(
            fcPrimeMpa = fcPrime,
            fyMpa = fyMpa,
            dbMm = diameterMm,
            smallBarLimitMm = smallBarLimit,
            spacingAndCoverMet = coverMet,
            topBarWithMoreThan300mmBelow = isTopBar
        )
        val excessModifier = if (excessReinforcementRatio > 1.0) 1.0 / excessReinforcementRatio else 1.0
        val modified = maxOf(aci.formulaLength * excessModifier, aci.minimum)
        val psiT = if (isTopBar) 1.3 else 1.0
        val codeName = if (sbc) "SBC 304" else "ACI 318"
        val rowName = if (coverMet) "spacing and cover row" else "other-cases row"
        val sizeText = if (smallBar) {
            if (sbc) "bar of 20 mm and under" else "bar of 19 mm and under"
        } else {
            "bar larger than ${"%.0f".format(smallBarLimit)} mm"
        }
        val notes = mutableListOf<String>()
        notes.add("$codeName 25.4.2 with Table 25.4.2.2: $rowName, $sizeText")
        notes.add(
            when {
                coverMet -> "Clear cover ${"%.0f".format(clearCoverMm!!)} mm >= db = ${"%.0f".format(diameterMm)} mm and clear spacing ${"%.0f".format(clearSpacingMm!!)} mm >= 2 db = ${"%.0f".format(2.0 * diameterMm)} mm, so the spacing and cover row applies"
                clearCoverMm == null || clearSpacingMm == null -> "Clear cover and clear spacing are not both entered, so the spacing and cover condition is not established and the other-cases row applies"
                else -> "Clear cover ${"%.0f".format(clearCoverMm)} mm and clear spacing ${"%.0f".format(clearSpacingMm)} mm do not meet the spacing and cover condition (cover >= db = ${"%.0f".format(diameterMm)} mm and spacing >= 2 db = ${"%.0f".format(2.0 * diameterMm)} mm), so the other-cases row applies"
            }
        )
        notes.add("fc' = 0.8 fcu = ${"%.1f".format(fcPrime)} MPa, lambda = 1.0 normalweight, psi_e = 1.0 uncoated, psi_t = ${"%.1f".format(psiT)}; the bar size effect is in the table row, so there is no separate psi_s")
        notes.add("Minimum 300 mm${if (aci.formulaLength < aci.minimum) "; the minimum governs" else ""}")
        if (excessReinforcementRatio > 1.0) {
            notes.add("Excess reinforcement (As provided / As required = ${"%.2f".format(excessReinforcementRatio)}): x${"%.2f".format(excessModifier)}")
        }
        return DevelopmentLengthResult(
            basicLd = aci.formulaLength,
            modifiedLd = modified,
            code = code,
            topBarModifier = psiT,
            confinementModifier = 1.0,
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
        spliceClass: String = "B" // "A" or "B"
    ): LapSpliceResult {
        val devResult = when (code) {
            DesignCode.ECP_203 -> developmentLengthECP(diameterMm, fy, fcu, isTopBar)
            DesignCode.ACI_318, DesignCode.SBC_304 ->
                developmentLengthAciSbc(diameterMm, fy, fcu, code, isTopBar)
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
     * Crack width to the ECP print, through EcpcCrackWidth so the app has one implementation of it.
     *
     * The tool works on a 1000 mm strip: the tension steel per metre comes from the bar diameter and
     * the spacing, the strip is the section width, and t_cef is the print's 2.5 x the distance from
     * the tension face to the steel. The slab cap on t_cef needs a neutral axis depth, which this
     * tool does not ask for, so the strip is treated as a beam; that leaves t_cef larger than a slab
     * would give, which makes the width larger, so the tool errs towards reporting a crack rather
     * than towards passing one. The note on the result says so.
     *
     * fs is capped when a cap is supplied. The code points at Table (1-م-1) in the Elastic Method
     * appendix for the grade's allowable working stress, so with no cap the width is computed from
     * the service stress itself and the result carries the reason the cap was not applied.
     */
    fun crackWidth(
        steelStress: Double,
        barDiameter: Double,
        barSpacing: Double,
        coverToBarCenter: Double,
        thickness: Double,
        section: EcpcCrackWidth.Section,
        steelStressCapMpa: Double? = null,
        es: Double = 200_000.0
    ): CrackWidthResult {
        val limitingWidth = section.allowableMm
        if (thickness <= 0.0) {
            return CrackWidthResult(
                crackWidth = null, meanStrain = null, effectiveModularRatio = es / 30000.0,
                steelStress = steelStress, barSpacing = barSpacing, coverToBarCenter = coverToBarCenter,
                isAcceptable = null, limitingCrackWidth = limitingWidth,
                notes = listOf(CrackWidthNotComputed.NO_THICKNESS.sentence),
                notComputed = CrackWidthNotComputed.NO_THICKNESS
            )
        }
        val barArea = PI * barDiameter * barDiameter / 4.0
        val steelPerMetre = barArea / barSpacing * 1000.0
        val geometry = EcpcCrackWidth.Geometry(
            widthMm = 1000.0,
            totalDepthMm = thickness,
            coverToSteelCentroidMm = coverToBarCenter,
            steelAreaMm2 = steelPerMetre
        )
        val inputs = EcpcCrackWidth.Inputs(
            geometry = geometry,
            barDiameterMm = barDiameter,
            steelStressMpa = steelStress,
            steelStressCapMpa = steelStressCapMpa,
            // The tool does not compute a cracking moment, so the member is taken as cracked and the
            // printed bracket reduces to its strain term. Said plainly in the notes.
            steelStressAtCrackingMpa = 0.0,
            section = section,
            coefficients = EcpcCrackWidth.Coefficients(
                beta = EcpcCrackWidth.Beta.Load,
                beta1 = EcpcCrackWidth.Beta1.RIBBED,
                beta2 = EcpcCrackWidth.Beta2.SHORT_TERM,
                k1 = EcpcCrackWidth.K1.FromSection(EcpcCrackWidth.Surface.RIBBED),
                k2 = EcpcCrackWidth.K2.Bending
            ),
            steelModulusMpa = es
        )
        val r = EcpcCrackWidth.result(inputs)

        val notes = mutableListOf<String>()
        notes.add("Steel per metre: ${"%.1f".format(steelPerMetre)} mm² from Ø${"%.0f".format(barDiameter)} at ${"%.0f".format(barSpacing)} mm")
        notes.add("Effective tension area: b ${"%.0f".format(geometry.widthMm)} × t_cef ${"%.1f".format(r.tCefMm)} mm², rho_r = ${"%.5f".format(r.rhoR)}")
        notes.add("s_rm = 50 + 0.25 × k1 × k2 × Ø / rho_r = ${"%.1f".format(r.sRmMm)} mm")
        notes.add("eps_sm = fs / Es = ${"%.6f".format(r.epsSm)} with fs = ${"%.1f".format(r.steelStressUsedMpa)} N/mm²")
        if (r.steelStressCapped) notes.add("fs was capped at ${"%.1f".format(r.steelStressUsedMpa)} N/mm²")
        notes.add("wk = beta × s_rm × eps_sm = ${"%.3f".format(r.widthMm)} mm against ${"%.2f".format(r.allowableMm)} mm for the section")
        notes.add("The slab cap on t_cef is not applied: this tool treats the strip as a beam, which gives a larger t_cef and a wider crack than a slab would.")
        if (barSpacing > 0) {
            val maxSpacing = when {
                steelStress > 200 -> 125.0
                steelStress > 160 -> 150.0
                steelStress > 120 -> 175.0
                else -> 200.0
            }
            notes.add("Max spacing for fs=${"%.0f".format(steelStress)} N/mm²: ${"%.0f".format(maxSpacing)} mm")
        }
        val maxDia = when {
            steelStress > 200 -> 10.0
            steelStress > 160 -> 12.0
            steelStress > 120 -> 16.0
            else -> 20.0
        }
        if (barDiameter > maxDia) {
            notes.add("Bar diameter ${"%.0f".format(barDiameter)} mm is above the ${"%.0f".format(maxDia)} mm recommended at this stress")
        }

        return CrackWidthResult(
            crackWidth = r.widthMm,
            meanStrain = r.epsSm,
            effectiveModularRatio = es / 30000.0,
            steelStress = steelStress,
            barSpacing = barSpacing,
            coverToBarCenter = coverToBarCenter,
            isAcceptable = r.isSafe,
            limitingCrackWidth = r.allowableMm,
            notes = notes,
            capNoteReason = r.capNoteReason
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  HELPER FORMATTING
    // ══════════════════════════════════════════════════════════════

    fun formatWeight(value: Double): String = "%.3f".format(value)
    fun formatArea(value: Double): String = "%.1f".format(value)
    fun formatLength(value: Double): String = "%.1f".format(value)
}
