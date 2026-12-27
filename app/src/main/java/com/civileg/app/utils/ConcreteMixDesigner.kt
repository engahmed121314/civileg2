// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Concrete Mix Design per ACI 211.1.
 * Supports OPC, SRC, PPC cement types with exposure condition adjustments.
 * Standard grades: C20, C25, C30, C35, C40, C45, C50.
 */
object ConcreteMixDesigner {

    // ── Cement Types ──
    enum class CementType(val label: String, val specificGravity: Double) {
        OPC("Ordinary Portland Cement", 3.15),
        SRC("Sulfate Resisting Cement", 3.14),
        PPC("Portland Pozzolana Cement", 3.10)
    }

    // ── Exposure Conditions ──
    enum class Exposure(val label: String, val minCement: Double, val maxWCRatio: Double, val minCover: Double) {
        MILD("Mild (dry interior)", 220.0, 0.60, 25.0),
        MODERATE("Moderate (sheltered)", 260.0, 0.55, 30.0),
        SEVERE("Severe (exposed)", 300.0, 0.50, 40.0),
        VERY_SEVERE("Very Severe (aggressive)", 340.0, 0.45, 50.0),
        EXTREME("Extreme (chemical attack)", 380.0, 0.40, 60.0)
    }

    // ── Standard Concrete Grades ──
    val STANDARD_GRADES = listOf(20, 25, 30, 35, 40, 45, 50)

    // ── Water/cement table bounds (ACI 211.1 Table 5.3.4, non-air-entrained) ──
    private const val TABLE_BOTTOM_STRENGTH = 15.0
    private const val TABLE_TOP_STRENGTH = 50.0
    private const val TABLE_TOP_WCRATIO = 0.35
    // Above the last printed row the app continues that row's segment at 0.006 per MPa, floored at w/c 0.30.
    // That continuation is the app's basis, not a printed row, and the page says so beside the result.
    private const val WCRATIO_STEP_PER_MPA = 0.006
    private const val MIN_WCRATIO = 0.30
    /** The strength at which the app's w/c floor is reached: 50 + (0.35 - 0.30) / 0.006 = 58.3 MPa. */
    val MAX_APP_STRENGTH = TABLE_TOP_STRENGTH + (TABLE_TOP_WCRATIO - MIN_WCRATIO) / WCRATIO_STEP_PER_MPA

    // ── Input Parameters ──
    data class MixInput(
        val targetStrength: Double,       // MPa (f'c)
        val standardDeviation: Double,    // MPa (S)
        val maxAggregateSize: Double,     // mm
        val slump: Double,                // mm
        val exposure: Exposure,
        val cementType: CementType,
        val finenessModulus: Double,      // fine aggregate
        val hasAdmixture: Boolean = false,
        val admixtureType: String = "None",
        val admixtureDosage: Double = 0.0, // % of cement weight
        val isPumpable: Boolean = false,
        val weatherCondition: String = "Normal",
        val useNoTestData: Boolean = false,
        val fineAggSG: Double = 2.65,
        val coarseAggSG: Double = 2.70,
        /** Oven-dry-rodded density of the coarse aggregate, kg/m3 (ASTM C29). The app's assumed value unless a test result is entered. */
        val dryRoddedDensity: Double = 1550.0
    )

    // ── Result ──
    data class MixResult(
        val targetStrength: Double,
        val requiredStrength: Double,
        val waterCementRatio: Double,
        val cementContent: Double,
        val waterContent: Double,
        val coarseAggContent: Double,
        val fineAggContent: Double,
        val coarseBulkVolume: Double,
        val dryRoddedDensity: Double,
        val airContent: Double,
        val admixtureContent: Double,
        val wCmRatio: Double,
        val yield: Double,
        val unitWeight: Double,
        val cementType: String,
        val exposure: String,
        val mixRatio: String,
        val notes: List<String>,
        val trialBatch: TrialBatch
    )

    data class TrialBatch(
        val batchSize: Double,
        val cement: Double,
        val water: Double,
        val fineAgg: Double,
        val coarseAgg: Double,
        val admixture: Double,
        val waterCorrection: Double
    )

    // ══════════════════════════════════════════════════════════════
    //  MAIN MIX DESIGN (ACI 211.1)
    // ══════════════════════════════════════════════════════════════

    fun designMix(input: MixInput): MixResult {
        require(input.targetStrength.isFinite() && input.targetStrength > 0.0) {
            LocaleHelper.text("المقاومة المطلوبة f'c يجب أن تكون رقماً أكبر من الصفر", "Target strength must be a number greater than zero")
        }
        require(input.standardDeviation.isFinite() && input.standardDeviation > 0.0) {
            LocaleHelper.text("الانحراف المعياري S يجب أن يكون رقماً أكبر من الصفر", "Standard deviation must be a number greater than zero")
        }
        require(input.maxAggregateSize.isFinite() && input.maxAggregateSize in 10.0..75.0) {
            LocaleHelper.text("أقصى مقاس للركام يجب أن يكون بين 10 و75 مم", "Maximum aggregate size must be between 10 and 75 mm")
        }
        require(input.slump.isFinite() && input.slump in 25.0..200.0) {
            LocaleHelper.text("الهبوط يجب أن يكون بين 25 و200 مم", "Slump must be between 25 and 200 mm")
        }
        require(input.finenessModulus.isFinite() && input.finenessModulus in 2.4..3.2) {
            LocaleHelper.text("معامل النعومة يجب أن يكون بين 2.4 و3.2", "Fineness modulus must be between 2.4 and 3.2")
        }
        require(input.fineAggSG.isFinite() && input.fineAggSG > 0.0) {
            LocaleHelper.text("الوزن النوعي للركام الناعم يجب أن يكون أكبر من الصفر", "Fine aggregate specific gravity must be greater than zero")
        }
        require(input.coarseAggSG.isFinite() && input.coarseAggSG > 0.0) {
            LocaleHelper.text("الوزن النوعي للركام الخشن يجب أن يكون أكبر من الصفر", "Coarse aggregate specific gravity must be greater than zero")
        }
        require(input.admixtureDosage.isFinite() && input.admixtureDosage >= 0.0) {
            LocaleHelper.text("نسبة الإضافات يجب أن تكون صفراً أو أكثر", "Admixture dosage must be zero or more")
        }
        require(input.dryRoddedDensity.isFinite() && input.dryRoddedDensity in 1000.0..2200.0) {
            LocaleHelper.text(
                "الكثافة الجافة المدكوكة للركام الخشن يجب أن تكون بين 1000 و2200 كجم/م³",
                "Dry-rodded density of the coarse aggregate must be between 1000 and 2200 kg/m3"
            )
        }

        val notes = mutableListOf<String>()

        // Step 1: Determine required average strength f'cr
        val estS = estimateStandardDeviation(input.targetStrength)
        val fcr = if (input.useNoTestData) {
            val fcrVal = input.targetStrength + 2.33 * estS - 3.45
            notes.add("No test data: estimated S = ${"%.1f".format(estS)} MPa")
            notes.add("f'cr = f'c + 2.33×S - 3.45 = ${"%.1f".format(fcrVal)} MPa")
            fcrVal
        } else {
            val fcrVal = input.targetStrength + 1.34 * input.standardDeviation
            notes.add("f'cr = f'c + 1.34×S = ${input.targetStrength} + 1.34×${input.standardDeviation} = ${"%.1f".format(fcrVal)} MPa")
            fcrVal
        }
        // The printed table runs from 15 MPa (w/c 0.70) to 50 MPa (w/c 0.35). Above 50 the app continues the last
        // segment at 0.006 per MPa down to a w/c floor of 0.30, which is reached at 58.3 MPa; that continuation is the
        // app's basis and the page names it. C45 (f'cr 52.4) and C50 (f'cr 57.4) fall inside it and design.
        require(fcr.isFinite() && fcr in TABLE_BOTTOM_STRENGTH..MAX_APP_STRENGTH) {
            val number = if (fcr.isFinite()) "%.1f".format(java.util.Locale.US, fcr) else "-"
            val basis = if (input.useNoTestData)
                "f'cr = f'c + 2.33 S - 3.45 = %.1f + 2.33 x %.1f - 3.45 = $number MPa".format(java.util.Locale.US, input.targetStrength, estS)
            else
                "f'cr = f'c + 1.34 S = %.1f + 1.34 x %.1f = $number MPa".format(java.util.Locale.US, input.targetStrength, input.standardDeviation)
            val top = "%.1f".format(java.util.Locale.US, MAX_APP_STRENGTH)
            LocaleHelper.text(
                "المقاومة المتوسطة المطلوبة f'cr = $number ميجاباسكال، والمدى الذي يغطيه هذا التطبيق من 15 إلى $top ميجاباسكال. الأساس: $basis. أعلى من 50 ميجاباسكال يستمر التطبيق في آخر قطعة من الجدول المطبوع بمعدل 0.006 لكل ميجاباسكال حتى حد أدنى لنسبة الماء/الأسمنت = 0.30.",
                "Required average strength f'cr = $number MPa, and the range this app covers is 15 to $top MPa. Basis: $basis. Above the printed 50 MPa the app continues the table's last segment at 0.006 per MPa down to a w/c floor of 0.30."
            )
        }

        // Step 2: Select water-cement ratio from ACI Table 5.3.4
        val wcRatio = selectWCRatio(fcr)
        notes.add("w/c from ACI Table 5.3.4 for f'cr=${"%.1f".format(fcr)}: ${"%.3f".format(wcRatio)}")

        // Apply exposure limits
        val maxWc = input.exposure.maxWCRatio
        val effectiveWc = minOf(wcRatio, maxWc)
        if (wcRatio > maxWc) {
            notes.add("⚠ Exposure requires max w/c = $maxWc, adjusted")
        }

        // Step 3: Select water content (ACI Table 5.3.3)
        var waterContent = selectWaterContent(input.slump, input.maxAggregateSize)
        notes.add("Water content = ${"%.0f".format(waterContent)} kg/m³")

        // Air content
        val airContent = estimateAirContent(input.maxAggregateSize)
        notes.add("Entrapped air ≈ ${"%.1f".format(airContent)}%")

        // Step 4: Cement content
        var cementContent = waterContent / effectiveWc
        val minCement = input.exposure.minCement
        if (cementContent < minCement) {
            notes.add("⚠ Exposure requires min cement = ${"%.0f".format(minCement)} kg/m³")
            cementContent = minCement
        }
        notes.add("Cement content = ${"%.0f".format(cementContent)} kg/m³")

        val actualWc = waterContent / cementContent

        // Step 5: Coarse aggregate volume fraction (ACI Table 5.3.6)
        val coarseVolFraction = selectCoarseAggregateVolume(
            input.maxAggregateSize, input.finenessModulus
        )
        notes.add(
            LocaleHelper.text(
                "حجم الركام الخشن المدكوك جافاً = ${"%.3f".format(coarseVolFraction)} م³ لكل م³ خرسانة (جدول 5.3.6 عند ${"%.0f".format(input.maxAggregateSize)} مم ومعامل نعومة ${"%.2f".format(input.finenessModulus)})",
                "Coarse aggregate oven-dry-rodded volume = ${"%.3f".format(coarseVolFraction)} m³ per m³ of concrete (Table 5.3.6 at ${"%.0f".format(input.maxAggregateSize)} mm, FM ${"%.2f".format(input.finenessModulus)})"
            )
        )

        // Step 6: Absolute volume method. The table's number is a BULK volume - aggregate plus the voids between the
        // particles - so it is not the volume the aggregate displaces. It becomes a weight through the rodded density,
        // and the displaced volume is that weight over the specific gravity, which is the volume ACI 211.1's own
        // step 7 subtracts from the unit volume. Using the bulk volume as a displaced volume overstates the coarse
        // aggregate by the voids factor and starves the fine aggregate.
        val cementVol = cementContent / input.cementType.specificGravity / 1000.0
        val waterVol = waterContent / 1000.0
        val airVol = airContent / 100.0
        val caWeight = coarseVolFraction * input.dryRoddedDensity
        val caVol = caWeight / (input.coarseAggSG * 1000.0)
        val faVol = fineAggregateVolume(cementVol, waterVol, airVol, caVol)

        val faWeight = maxOf(faVol, 0.0) * input.fineAggSG * 1000.0

        notes.add("Coarse agg = ${"%.0f".format(caWeight)} kg/m³, displacing ${"%.3f".format(caVol)} m³")
        notes.add("Fine agg = ${"%.0f".format(faWeight)} kg/m³")
        notes.add(
            LocaleHelper.text(
                "أساس هذا التطبيق: الكثافة الجافة المدكوكة ${"%.0f".format(input.dryRoddedDensity)} كجم/م³ قيمة افتراضية لهذا التطبيق وليست بنداً في الكود، ويحل مكانها ناتج اختبار ASTM C29 عند توفره. وحجم الركام من جدول 5.3.6 محوَّل إلى وزن ثم إلى الحجم الذي يشغله الركام.",
                "App basis: the dry-rodded density ${"%.0f".format(input.dryRoddedDensity)} kg/m³ is this app's assumed value, not a code row, and an ASTM C29 test result replaces it. The Table 5.3.6 volume is converted to a weight and then to the volume the aggregate displaces."
            )
        )

        // Step 7: Admixture
        var admixtureContent = 0.0
        var effectiveWcRatio = actualWc
        if (input.hasAdmixture && input.admixtureDosage > 0) {
            admixtureContent = cementContent * input.admixtureDosage / 100.0
            val waterReduction = when (input.admixtureType) {
                "Water Reducer" -> 0.10
                "Superplasticizer" -> 0.20
                "Retarder" -> 0.05
                "Accelerator" -> 0.00
                else -> 0.00
            }
            if (waterReduction > 0) {
                val reduced = waterContent * (1.0 - waterReduction)
                effectiveWcRatio = reduced / cementContent
                notes.add("${input.admixtureType}: water -${"%.0f".format(waterReduction * 100)}%, effective w/c = ${"%.3f".format(effectiveWcRatio)}")
            }
            notes.add("Admixture = ${"%.1f".format(admixtureContent)} kg (or L)")
        }

        // Pumpable adjustment
        if (input.isPumpable) {
            notes.add("Pumpable: increase fines, adjust slump to 75-100mm")
        }

        // Weather notes
        when (input.weatherCondition) {
            "Hot" -> notes.add("Hot weather: use ice/cold water, consider retarder")
            "Cold" -> notes.add("Cold weather: use heated water, consider accelerator")
        }

        // Unit weight & yield
        val totalWeight = cementContent + waterContent + caWeight + faWeight
        notes.add("Unit weight ≈ ${"%.0f".format(totalWeight)} kg/m³")

        // Mix ratio
        val ratioFine = if (cementContent > 0) faWeight / cementContent else 0.0
        val ratioCoarse = if (cementContent > 0) caWeight / cementContent else 0.0
        val mixRatio = "1 : ${"%.2f".format(ratioFine)} : ${"%.2f".format(ratioCoarse)}"
        notes.add("Mix ratio (C:FA:CA) = $mixRatio")

        // Trial batch (0.05 m³)
        val tb = computeTrialBatch(
            0.05, cementContent, waterContent, faWeight, caWeight,
            admixtureContent, fineAggMoistureContent(), coarseAggMoistureContent()
        )

        return MixResult(
            targetStrength = input.targetStrength,
            requiredStrength = fcr,
            waterCementRatio = actualWc,
            cementContent = cementContent,
            waterContent = waterContent,
            coarseAggContent = caWeight,
            fineAggContent = faWeight,
            coarseBulkVolume = coarseVolFraction,
            dryRoddedDensity = input.dryRoddedDensity,
            airContent = airContent,
            admixtureContent = admixtureContent,
            wCmRatio = effectiveWcRatio,
            yield = 1.0,
            unitWeight = totalWeight,
            cementType = input.cementType.label,
            exposure = input.exposure.label,
            mixRatio = mixRatio,
            notes = notes,
            trialBatch = tb
        )
    }

    /**
     * The volume left for the fine aggregate once cement, water, air and the coarse aggregate have taken theirs.
     * The coarse aggregate's number is the oven-dry-rodded BULK volume Table 5.3.6 prints, so it is not passed here as
     * a volume at all: the caller turns it into a weight with the rodded density and into the volume it displaces with
     * the specific gravity, which is the volume ACI 211.1's own step 7 subtracts from the unit volume.
     * Refuses, with the four volumes named, when they leave nothing for the fine aggregate.
     */
    fun fineAggregateVolume(
        cementVol: Double,
        waterVol: Double,
        airVol: Double,
        coarseDisplacedVol: Double
    ): Double {
        val faVol = 1.0 - cementVol - waterVol - airVol - coarseDisplacedVol
        require(faVol >= -1e-9) {
            LocaleHelper.text(
                "لا يتبقى حجم للركام الناعم: الأسمنت ${"%.3f".format(cementVol)} + الماء ${"%.3f".format(waterVol)} + الهواء ${"%.3f".format(airVol)} + الركام الخشن ${"%.3f".format(coarseDisplacedVol)} م³ في المتر المكعب، والمتبقي ${"%.3f".format(faVol)} م³.",
                "No volume is left for fine aggregate: cement ${"%.3f".format(cementVol)} + water ${"%.3f".format(waterVol)} + air ${"%.3f".format(airVol)} + coarse aggregate ${"%.3f".format(coarseDisplacedVol)} m³ in a cubic metre, leaving ${"%.3f".format(faVol)} m³."
            )
        }
        return faVol
    }

    // ══════════════════════════════════════════════════════════════
    //  INTERNAL HELPER: Trial batch
    // ══════════════════════════════════════════════════════════════

    private fun computeTrialBatch(
        volume: Double,
        cement: Double, water: Double, fineAgg: Double, coarseAgg: Double,
        admixture: Double, fineMoisture: Double, coarseMoisture: Double
    ): TrialBatch {
        val tbCement = cement * volume
        val tbWater = water * volume
        val tbFine = fineAgg * volume
        val tbCoarse = coarseAgg * volume
        val tbAdmixture = admixture * volume
        // Water correction for moisture
        val waterCorrection = tbFine * fineMoisture / 100.0 + tbCoarse * coarseMoisture / 100.0
        return TrialBatch(
            batchSize = volume,
            cement = tbCement,
            water = tbWater,
            fineAgg = tbFine,
            coarseAgg = tbCoarse,
            admixture = tbAdmixture,
            waterCorrection = waterCorrection
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  ACI 211.1 TABLES (interpolated)
    // ══════════════════════════════════════════════════════════════

    /**
     * Estimate standard deviation when no test data available (ACI Table 5.3.2.2).
     */
    fun estimateStandardDeviation(fc: Double): Double {
        return when {
            fc < 21 -> 2.8
            fc < 28 -> 3.5
            fc < 35 -> 4.2
            fc < 42 -> 4.8
            else -> 5.5
        }
    }

    /**
     * Water-cement ratio vs compressive strength (ACI Table 5.3.4).
     * Non-air-entrained concrete, approximate.
     */
    fun selectWCRatio(requiredStrength: Double): Double {
        // Printed rows: ACI 211.1 Table 5.3.4, non-air-entrained, from 15 MPa (w/c 0.70) to 50 MPa (w/c 0.35).
        val data = listOf(
            15.0 to 0.70,
            20.0 to 0.62,
            25.0 to 0.55,
            30.0 to 0.50,
            35.0 to 0.45,
            40.0 to 0.42,
            45.0 to 0.38,
            50.0 to 0.35
        )
        if (requiredStrength > TABLE_TOP_STRENGTH) {
            // The app's continuation of the printed table, not a printed row: 0.006 per MPa, floored at 0.30.
            return (TABLE_TOP_WCRATIO - WCRATIO_STEP_PER_MPA * (requiredStrength - TABLE_TOP_STRENGTH))
                .coerceIn(MIN_WCRATIO, TABLE_TOP_WCRATIO)
        }
        return interpolate(data, requiredStrength).coerceIn(MIN_WCRATIO, 0.70)
    }

    /**
     * Mixing water content selection (ACI Table 5.3.3).
     * Non-air-entrained concrete, approximate values.
     */
    fun selectWaterContent(slump: Double, maxAggSize: Double): Double {
        // Base water for 75-100mm slump, 20mm agg = 185 kg/m³
        // Adjustments per ACI
        val baseFor20mm = 185.0

        // Slump adjustment: ±3% for each 25mm change from 75mm
        val slumpAdjust = (slump - 75.0) / 25.0 * 0.03

        // Aggregate size adjustment from ACI table (base = 20mm)
        val aggFactor = when {
            maxAggSize <= 10.0 -> 1.20
            maxAggSize <= 12.5 -> 1.12
            maxAggSize <= 20.0 -> 1.00
            maxAggSize <= 25.0 -> 0.93
            maxAggSize <= 40.0 -> 0.81
            maxAggSize <= 50.0 -> 0.75
            maxAggSize <= 75.0 -> 0.66
            else -> 0.60
        }

        return (baseFor20mm * aggFactor * (1.0 + slumpAdjust)).coerceIn(130.0, 230.0)
    }

    /**
     * Estimated air content for non-air-entrained concrete (ACI Table 5.3.3).
     */
    fun estimateAirContent(maxAggSize: Double): Double {
        return when {
            maxAggSize <= 10.0 -> 3.0
            maxAggSize <= 12.5 -> 2.5
            maxAggSize <= 20.0 -> 2.0
            maxAggSize <= 25.0 -> 1.5
            maxAggSize <= 40.0 -> 1.0
            maxAggSize <= 50.0 -> 0.8
            maxAggSize <= 75.0 -> 0.5
            else -> 0.3
        }
    }

    /**
     * Bulk volume of oven-dry-rodded coarse aggregate per unit volume of concrete (ACI Table 5.3.6).
     * Depends on max aggregate size and fineness modulus of fine aggregate.
     */
    fun selectCoarseAggregateVolume(maxAggSize: Double, fm: Double): Double {
        // Table: rows = max agg size, columns = FM of fine agg (2.4 to 3.0)
        val table = mapOf(
            10.0 to listOf(0.50, 0.48, 0.46, 0.44),
            12.5 to listOf(0.59, 0.57, 0.55, 0.53),
            20.0 to listOf(0.66, 0.64, 0.62, 0.60),
            25.0 to listOf(0.71, 0.69, 0.67, 0.65),
            40.0 to listOf(0.75, 0.73, 0.71, 0.69),
            50.0 to listOf(0.78, 0.76, 0.74, 0.72),
            75.0 to listOf(0.82, 0.80, 0.78, 0.76)
        )

        // The print's four FM columns: 2.40, 2.60, 2.80, 3.00. Outside them the nearest printed column is used.
        val fmValues = listOf(2.4, 2.6, 2.8, 3.0)

        // Find closest aggregate size
        val aggSizes = table.keys.sorted()
        val lowerIdx = aggSizes.indexOfLast { it <= maxAggSize }.coerceAtLeast(0)
        val upperIdx = (lowerIdx + 1).coerceAtMost(aggSizes.lastIndex)
        val lowerAgg = aggSizes[lowerIdx]
        val upperAgg = aggSizes[upperIdx]

        // Interpolate for FM, against the columns the table prints
        val fmUsed = fm.coerceIn(fmValues.first(), fmValues.last())
        fun interpRow(row: List<Double>): Double {
            val fmLow = fmValues.indexOfLast { it <= fmUsed }.coerceAtLeast(0)
            val fmHigh = (fmLow + 1).coerceAtMost(fmValues.lastIndex)
            val fLo = fmValues[fmLow]
            val fHi = fmValues[fmHigh]
            return if (fHi == fLo) row[fmLow]
            else row[fmLow] + (fmUsed - fLo) / (fHi - fLo) * (row[fmHigh] - row[fmLow])
        }

        val lowerVal = interpRow(table[lowerAgg]!!)
        val upperVal = interpRow(table[upperAgg]!!)
        return if (upperAgg == lowerAgg) lowerVal
        else lowerVal + (maxAggSize - lowerAgg) / (upperAgg - lowerAgg) * (upperVal - lowerVal)
    }

    // ══════════════════════════════════════════════════════════════
    //  QUICK GRADE DESIGN
    // ══════════════════════════════════════════════════════════════

    /**
     * Quick mix design for standard grades with defaults.
     */
    fun quickDesign(grade: Int, exposure: Exposure, cementType: CementType): MixResult {
        return designMix(
            MixInput(
                targetStrength = grade.toDouble(),
                standardDeviation = estimateStandardDeviation(grade.toDouble()),
                maxAggregateSize = 20.0,
                slump = 75.0,
                exposure = exposure,
                cementType = cementType,
                finenessModulus = 2.70
            )
        )
    }

    // ══════════════════════════════════════════════════════════════
    //  UTILITIES
    // ══════════════════════════════════════════════════════════════

    private fun interpolate(data: List<Pair<Double, Double>>, x: Double): Double {
        if (x <= data.first().first) return data.first().second
        if (x >= data.last().first) return data.last().second

        for (i in 0 until data.size - 1) {
            if (x >= data[i].first && x <= data[i + 1].first) {
                val x0 = data[i].first
                val y0 = data[i].second
                val x1 = data[i + 1].first
                val y1 = data[i + 1].second
                return y0 + (x - x0) / (x1 - x0) * (y1 - y0)
            }
        }
        return data.last().second
    }

    fun fineAggMoistureContent(): Double = 3.0
    fun coarseAggMoistureContent(): Double = 1.0
}
