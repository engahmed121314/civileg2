package com.civileg.app.domain.calculations.compositebeam

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Composite steel-concrete beam strength basis.
 *
 * Composite beam member strength is NOT covered by the reinforced-concrete codes
 * (ECP 203 / ACI 318 / SBC 304); the printed composite design reference on hand is
 * AISC 360-16 Chapter I (printed 16.1-95..16.1-106). The two options differ ONLY
 * in the factored load combination; member strength is AISC 360-16 Chapter I in both.
 *
 * The former "ECP 203" strength path (0.67fcu/1.5 concrete, 0.8*As*fu studs) and the
 * "ACI 318 / SBC 304" labels had no printed basis for composite steel beams and were
 * removed, together with the unsourced bf+16t / bf+12t effective-width rules (AISC
 * 360-16 I3.1a, printed 16.1-95, has no slab-thickness term).
 */
enum class CompositeDesignCode(val code: String, val label: String, val deadFactor: Double, val liveFactor: Double) {
    AISC_LRFD("AISC 360-16", "AISC 360-16 Chapter I, LRFD 1.2D + 1.6L", 1.2, 1.6),
    AISC_ECP_LOADS(
        "AISC 360-16 · ECP loads",
        "AISC 360-16 Chapter I with ECP 203-2025 factored loads 1.4D + 1.6L",
        1.4, 1.6
    )
}

data class CompositeBeamInput(
    val code: CompositeDesignCode,
    val spanM: Double,
    val beamSpacingM: Double,
    val slabThicknessMm: Double,
    val steelBeamDepthMm: Double,
    val steelBeamAreaMm2: Double,
    val steelBeamInertiaMm4: Double,
    val steelYieldStrengthMPa: Double,
    /** Concrete CUBE strength fcu (MPa); cylinder fc' = 0.8*fcu per app convention. */
    val concreteStrengthMPa: Double,
    val steelFlangeWidthMm: Double = 200.0,
    val shearStudDiameterMm: Double = 19.0,
    val shearStudHeightMm: Double = 100.0,
    val shearStudUltimateStrengthMPa: Double = 450.0,
    val studsPerRow: Int = 1,
    val liveLoadKPa: Double = 5.0,
    val superimposedDeadLoadKPa: Double = 2.0,
    val steelSelfWeightKNPerM: Double = 0.0,
    val partialShearConnectionRatio: Double = 1.0,
    val deflectionLimitRatio: Double = 360.0,
    val steelModulusMPa: Double = 210_000.0,
    val concreteModulusMPa: Double? = null,
    val providedStuds: Int? = null
) {
    init {
        require(spanM > 0.0) { "Span must be positive" }
        require(beamSpacingM > 0.0) { "Beam spacing must be positive" }
        require(slabThicknessMm > 0.0) { "Slab thickness must be positive" }
        require(steelBeamDepthMm > 0.0) { "Steel beam depth must be positive" }
        require(steelBeamAreaMm2 > 0.0) { "Steel beam area must be positive" }
        require(steelBeamInertiaMm4 > 0.0) { "Steel beam inertia must be positive" }
        require(steelYieldStrengthMPa > 0.0) { "Steel yield strength must be positive" }
        require(concreteStrengthMPa > 0.0) { "Concrete strength must be positive" }
        require(steelFlangeWidthMm > 0.0) { "Steel flange width must be positive" }
        require(shearStudDiameterMm > 0.0) { "Shear stud diameter must be positive" }
        require(shearStudHeightMm > 0.0) { "Shear stud height must be positive" }
        require(shearStudUltimateStrengthMPa > 0.0) { "Shear stud ultimate strength must be positive" }
        require(studsPerRow >= 1) { "At least one stud per row is required" }
        require(liveLoadKPa >= 0.0) { "Live load cannot be negative" }
        require(superimposedDeadLoadKPa >= 0.0) { "Superimposed dead load cannot be negative" }
        require(steelSelfWeightKNPerM >= 0.0) { "Steel self weight cannot be negative" }
        require(partialShearConnectionRatio > 0.0 && partialShearConnectionRatio <= 1.0) {
            "Partial shear connection ratio must be in (0, 1]"
        }
        require(deflectionLimitRatio > 0.0) { "Deflection limit ratio must be positive" }
        require(steelModulusMPa > 0.0) { "Steel modulus must be positive" }
        require(concreteModulusMPa == null || concreteModulusMPa > 0.0) {
            "Concrete modulus must be positive"
        }
        require(providedStuds == null || providedStuds >= 0) { "Provided studs cannot be negative" }
    }
}

data class CompositeBeamDesignResult(
    val effectiveWidthMm: Double,
    val concreteDesignStrengthMPa: Double,
    val steelTensionForceKN: Double,
    val concreteCompressionForceKN: Double,
    val fullShearConnectionForceKN: Double,
    val designShearConnectionForceKN: Double,
    val compressionBlockDepthMm: Double,
    val nominalFlexuralCapacityKNm: Double,
    val flexuralCapacityKNm: Double,
    val designMomentKNm: Double,
    val momentUtilization: Double,
    val flexureOk: Boolean,
    val shearStudCapacityKN: Double,
    val requiredStuds: Int,
    val requiredStudRows: Int,
    val providedStuds: Int,
    val shearConnectionOk: Boolean,
    val concreteModulusMPa: Double,
    val modularRatio: Double,
    val transformedInertiaMm4: Double,
    val serviceLoadKNPerM: Double,
    val deflectionMm: Double,
    val deflectionLimitMm: Double,
    val deflectionOk: Boolean,
    val warnings: List<String>,
    val notes: List<String>
)

object CompositeBeamDesign {

    const val CONCRETE_UNIT_WEIGHT_KN_M3 = 24.0

    /** App-wide convention: cylinder strength fc' = 0.8 * cube strength fcu. */
    fun cylinderStrengthMPa(input: CompositeBeamInput): Double = 0.8 * input.concreteStrengthMPa

    /**
     * AISC 360-16 I3.1a (printed 16.1-95): effective width = sum over both sides of
     * min(L/8, half distance to adjacent beam, slab edge) -> min(L/4, beam spacing).
     * No slab-thickness term exists in I3.1a; the former bf+16t/bf+12t rules were
     * unsourced for composite steel beams and are removed.
     */
    fun effectiveWidthMm(input: CompositeBeamInput): Double {
        val spanLimitMm = input.spanM * 1000.0 / 4.0
        val spacingMm = input.beamSpacingM * 1000.0
        return minOf(spanLimitMm, spacingMm)
    }

    /** Plastic stress distribution: uniform 0.85*fc' (AISC 360-16 I3.2a). */
    fun concreteDesignStrengthMPa(input: CompositeBeamInput): Double =
        0.85 * cylinderStrengthMPa(input)

    /** AISC 360-16 I3.2a (printed 16.1-97): phi_b = 0.90 (LRFD). */
    fun flexuralResistanceFactor(@Suppress("UNUSED_PARAMETER") code: CompositeDesignCode): Double = 0.90

    /**
     * Ec = 0.043*wc^1.5*sqrt(fc') for normal-weight concrete = 4700*sqrt(fc') MPa
     * (AISC 360-16 I8.2a notation, printed 16.1-105; normal-weight form of ACI 318M-14 19.2.2.1).
     */
    fun concreteModulusMPa(input: CompositeBeamInput): Double =
        input.concreteModulusMPa ?: 4700.0 * sqrt(cylinderStrengthMPa(input))

    fun fullShearConnectionForceKN(input: CompositeBeamInput): Double {
        val steelTensionKN = input.steelBeamAreaMm2 * input.steelYieldStrengthMPa / 1000.0
        val concreteCompressionKN = concreteDesignStrengthMPa(input) *
            effectiveWidthMm(input) * input.slabThicknessMm / 1000.0
        return min(steelTensionKN, concreteCompressionKN)
    }

    /**
     * AISC 360-16 I8.2a Eq. I8-1 (printed 16.1-105):
     * Qn = 0.5*Asa*sqrt(fc'*Ec) <= Rg*Rp*Asa*Fu.
     * Model assumes a solid slab with studs welded directly to the steel flange:
     * Rg = 1.0 (any number welded in a row directly to the steel shape) and Rp = 0.75
     * (stud anchors welded directly to the steel shape).
     */
    fun shearStudCapacityKN(input: CompositeBeamInput): Double {
        val areaMm2 = PI * input.shearStudDiameterMm * input.shearStudDiameterMm / 4.0
        val fcPrime = cylinderStrengthMPa(input)
        val concreteModulus = concreteModulusMPa(input)
        val concreteLimitN = 0.5 * areaMm2 * sqrt(fcPrime * concreteModulus)
        val steelLimitN = 1.0 * 0.75 * areaMm2 * input.shearStudUltimateStrengthMPa
        return min(concreteLimitN, steelLimitN) / 1000.0
    }

    fun deadLoadKNPerM(input: CompositeBeamInput): Double {
        val slabSelfWeight = CONCRETE_UNIT_WEIGHT_KN_M3 *
            (input.slabThicknessMm / 1000.0) * input.beamSpacingM
        val superimposed = input.superimposedDeadLoadKPa * input.beamSpacingM
        return slabSelfWeight + superimposed + input.steelSelfWeightKNPerM
    }

    fun liveLoadKNPerM(input: CompositeBeamInput): Double =
        input.liveLoadKPa * input.beamSpacingM

    /** Factored load combination per the selected option (see [CompositeDesignCode]). */
    fun factoredLoadKNPerM(input: CompositeBeamInput): Double =
        input.code.deadFactor * deadLoadKNPerM(input) + input.code.liveFactor * liveLoadKNPerM(input)

    fun serviceLoadKNPerM(input: CompositeBeamInput): Double =
        deadLoadKNPerM(input) + liveLoadKNPerM(input)

    fun designMomentKNm(input: CompositeBeamInput): Double =
        factoredLoadKNPerM(input) * input.spanM * input.spanM / 8.0

    fun design(input: CompositeBeamInput): CompositeBeamDesignResult {
        val effectiveWidth = effectiveWidthMm(input)
        val concreteStress = concreteDesignStrengthMPa(input)
        val steelTensionKN = input.steelBeamAreaMm2 * input.steelYieldStrengthMPa / 1000.0
        val concreteCompressionKN =
            concreteStress * effectiveWidth * input.slabThicknessMm / 1000.0
        val fullShearForceKN = min(steelTensionKN, concreteCompressionKN)
        val designShearForceKN = fullShearForceKN * input.partialShearConnectionRatio
        val compressionForceKN = min(steelTensionKN, designShearForceKN)
        val compressionBlockDepthMm = compressionForceKN * 1000.0 / (concreteStress * effectiveWidth)
        val nominalMomentKNm = if (compressionBlockDepthMm <= input.slabThicknessMm) {
            compressionForceKN * (
                input.steelBeamDepthMm / 2.0 +
                    input.slabThicknessMm -
                    compressionBlockDepthMm / 2.0
                ) / 1000.0
        } else {
            (
                compressionForceKN * input.steelBeamDepthMm / 2.0 +
                    concreteCompressionKN * input.slabThicknessMm / 2.0
                ) / 1000.0
        }
        val capacityKNm = flexuralResistanceFactor(input.code) * nominalMomentKNm
        val momentKNm = designMomentKNm(input)
        val utilization = if (capacityKNm > 0.0) momentKNm / capacityKNm else Double.POSITIVE_INFINITY

        val studCapacityKN = shearStudCapacityKN(input)
        val requiredStuds = if (studCapacityKN > 0.0) {
            ceil(designShearForceKN / studCapacityKN).toInt().coerceAtLeast(1)
        } else {
            Int.MAX_VALUE
        }
        val providedStuds = input.providedStuds ?: requiredStuds
        val requiredStudRows = ceil(requiredStuds.toDouble() / input.studsPerRow).toInt()

        val concreteModulus = concreteModulusMPa(input)
        val modularRatio = input.steelModulusMPa / concreteModulus
        val transformedSlabWidthMm = effectiveWidth / modularRatio
        val slabAreaMm2 = transformedSlabWidthMm * input.slabThicknessMm
        val steelCentroidMm = input.steelBeamDepthMm / 2.0
        val slabCentroidMm = input.steelBeamDepthMm + input.slabThicknessMm / 2.0
        val centroidMm = (
            slabAreaMm2 * slabCentroidMm +
                input.steelBeamAreaMm2 * steelCentroidMm
            ) / (slabAreaMm2 + input.steelBeamAreaMm2)
        val transformedSlabInertiaMm4 = transformedSlabWidthMm *
            input.slabThicknessMm.pow(3) / 12.0 +
            slabAreaMm2 * (slabCentroidMm - centroidMm).pow(2)
        val steelInertiaMm4 = input.steelBeamInertiaMm4 +
            input.steelBeamAreaMm2 * (steelCentroidMm - centroidMm).pow(2)
        val transformedInertiaMm4 = transformedSlabInertiaMm4 + steelInertiaMm4

        val spanMm = input.spanM * 1000.0
        val serviceLoad = serviceLoadKNPerM(input)
        val deflectionMm = if (transformedInertiaMm4 > 0.0) {
            5.0 * serviceLoad * spanMm.pow(4) /
                (384.0 * input.steelModulusMPa * transformedInertiaMm4)
        } else {
            Double.POSITIVE_INFINITY
        }
        val deflectionLimitMm = spanMm / input.deflectionLimitRatio
        val deflectionOk = deflectionMm <= deflectionLimitMm

        val warnings = mutableListOf<String>()
        val notes = mutableListOf<String>()

        if (steelTensionKN > concreteCompressionKN + 1e-6) {
            warnings.add(
                "Plastic neutral axis lies in the steel section; capacity is limited by the " +
                    "concrete slab compression strength."
            )
        }
        if (utilization > 1.0) {
            warnings.add(
                "Flexural demand ${format(momentKNm)} kN.m exceeds capacity " +
                    "${format(capacityKNm)} kN.m."
            )
        }
        if (!deflectionOk) {
            warnings.add(
                "Service deflection ${format(deflectionMm)} mm exceeds the limit " +
                    "${format(deflectionLimitMm)} mm."
            )
        }
        if (providedStuds < requiredStuds) {
            warnings.add(
                "Provided studs ($providedStuds) are fewer than the required " +
                    "$requiredStuds studs."
            )
        }
        if (input.shearStudHeightMm < 4.0 * input.shearStudDiameterMm) {
            // AISC 360-16 I8.2 (printed 16.1-105): stud length after installation >= 4 diameters.
            warnings.add("Headed stud length must be at least 4 stud diameters (AISC 360-16 I8.2).")
        }
        if (input.partialShearConnectionRatio < 1.0) {
            notes.add(
                "Partial shear connection applied with ratio " +
                    "${format(input.partialShearConnectionRatio)}."
            )
        }
        if (requiredStuds == Int.MAX_VALUE) {
            warnings.add("Shear stud capacity is not positive; check stud properties.")
        }
        notes.add("Strength basis: AISC 360-16 Chapter I (printed 16.1-95..16.1-106): beff per I3.1a, " +
            "phi_b = 0.90 per I3.2a, stud Qn per Eq. I8-1 with Rg = 1.0, Rp = 0.75 (studs welded " +
            "directly to the flange of a solid-slab beam).")
        notes.add("Loads: ${input.code.label}.")
        notes.add("fc' = 0.8*fcu = ${format(cylinderStrengthMPa(input))} MPa; deflection limit L/${input.deflectionLimitRatio.toInt()} applied to TOTAL service load.")
        notes.add("Model assumes a solid concrete slab (no steel deck) and shored construction; construction-stage and longitudinal-shear checks are outside this calculator's scope.")

        return CompositeBeamDesignResult(
            effectiveWidthMm = effectiveWidth,
            concreteDesignStrengthMPa = concreteStress,
            steelTensionForceKN = steelTensionKN,
            concreteCompressionForceKN = concreteCompressionKN,
            fullShearConnectionForceKN = fullShearForceKN,
            designShearConnectionForceKN = designShearForceKN,
            compressionBlockDepthMm = compressionBlockDepthMm,
            nominalFlexuralCapacityKNm = nominalMomentKNm,
            flexuralCapacityKNm = capacityKNm,
            designMomentKNm = momentKNm,
            momentUtilization = utilization,
            flexureOk = momentKNm <= capacityKNm,
            shearStudCapacityKN = studCapacityKN,
            requiredStuds = requiredStuds,
            requiredStudRows = requiredStudRows,
            providedStuds = providedStuds,
            shearConnectionOk = providedStuds >= requiredStuds,
            concreteModulusMPa = concreteModulus,
            modularRatio = modularRatio,
            transformedInertiaMm4 = transformedInertiaMm4,
            serviceLoadKNPerM = serviceLoad,
            deflectionMm = deflectionMm,
            deflectionLimitMm = deflectionLimitMm,
            deflectionOk = deflectionOk,
            warnings = warnings,
            notes = notes
        )
    }

    private fun format(value: Double): String = "%.2f".format(value)
}
