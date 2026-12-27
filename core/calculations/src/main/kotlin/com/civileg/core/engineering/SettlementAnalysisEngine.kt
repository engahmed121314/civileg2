package com.civileg.core.engineering

import kotlin.math.*

/**
 * محرك تحليل هبوط التربة (Soil Settlement Analysis)
 * يدعم الهبوط الفوري وهبوط التصلب لطبقات التربة المتعددة.
 */
object SettlementAnalysisEngine {

    data class SoilLayer(
        val name: String,
        val thickness: Double,      // m
        val unitWeight: Double,     // kN/m3
        val elasticModulus: Double, // kPa (Es)
        val poissonRatio: Double = 0.3,
        val cc: Double? = null,     // Compression Index (Consolidation)
        val cr: Double? = null,     // Recompression Index
        val e0: Double? = null,     // Initial void ratio
        val pc: Double? = null      // Pre-consolidation pressure
    )

    data class SettlementResult(
        val immediateSettlement: Double,      // mm
        val consolidationSettlement: Double,  // mm
        val totalSettlement: Double,          // mm
        val isSafe: Boolean,
        val notes: List<String> = emptyList()
    )

    /**
     * حساب الهبوط لمجموعة أحمال على مساحة محددة
     *
     * The immediate settlement is one elastic estimate for the profile, not one per layer: the formula
     * below was inside the layer loop and had no layer thickness in it, so a two-layer profile added the
     * same number twice. Es and mu are the thickness-weighted averages over the layers supplied, which is
     * the simplification the single Es in the elastic formula already assumes.
     *
     * The consolidation term is per layer, evaluated at the layer's mid-height. It used to take the
     * vertical stress increase at the layer top, which for a 2:1 distribution overstates the increase
     * over the whole layer: on the two-layer case in the test that alone takes the first layer from
     * 255.3 mm to 177.0 mm, before pc is read at all.
     *
     * pc is the pre-consolidation pressure and it decides which index applies: below pc the soil is
     * reloading and Cr governs; above it the virgin line with Cc governs, and a layer that crosses pc
     * takes both parts, up to pc on Cr and beyond it on Cc.
     */
    fun calculateSettlement(
        bearingPressure: Double, // kPa (Service)
        width: Double,           // m (Footing width)
        length: Double,          // m
        layers: List<SoilLayer>,
        limit: Double = 50.0      // mm (Standard limit)
    ): SettlementResult {
        require(bearingPressure >= 0.0) { "Bearing pressure must be >= 0" }
        require(width > 0.0) { "Footing width must be > 0" }
        require(length > 0.0) { "Footing length must be > 0" }
        require(layers.isNotEmpty()) { "At least one soil layer is required" }

        val notes = mutableListOf<String>()

        // 1. Immediate Settlement (Elastic), once for the profile:
        //    Si = q * B * (1 - mu^2) / Es * I, with Es and mu the thickness-weighted averages.
        val totalThickness = layers.sumOf { it.thickness }
        require(totalThickness > 0.0) { "Total layer thickness must be > 0" }
        val esEquivalent = layers.sumOf { it.elasticModulus * it.thickness } / totalThickness
        require(esEquivalent > 0.0) { "Thickness-weighted elastic modulus must be > 0" }
        val muEquivalent = layers.sumOf { it.poissonRatio * it.thickness } / totalThickness
        val shapeFactor = 1.0 // Shape factor (Simplified)
        val si = bearingPressure * width * (1 - muEquivalent.pow(2)) / esEquivalent * shapeFactor * 1000.0

        // 2. Consolidation Settlement (One-dimensional), per layer, at the layer mid-height:
        //    Sc = Σ [Cc/(1+e0) * H * log10((σ0 + Δσ) / σ0)], with the pc branch in [consolidationOfLayer].
        var sc = 0.0
        var currentDepth = 0.0
        var overBurden = 0.0

        layers.forEach { layer ->
            val sigma0 = overBurden + (layer.thickness / 2.0) * layer.unitWeight
            val depthToMidHeight = currentDepth + layer.thickness / 2.0
            // Simplified stress distribution (2:1 Method), at the mid-height of the layer it belongs to.
            val deltaSigma = (bearingPressure * width * length) /
                ((width + depthToMidHeight) * (length + depthToMidHeight))

            if (layer.cc != null && layer.e0 != null && sigma0 > 0.0) {
                sc += consolidationOfLayer(layer, sigma0, deltaSigma) * 1000.0
            }

            overBurden += layer.thickness * layer.unitWeight
            currentDepth += layer.thickness
        }

        val total = si + sc
        notes.add("Immediate: ${"%.1f".format(si)} mm (one elastic estimate, Es ${"%.0f".format(esEquivalent)} kPa weighted)")
        notes.add("Consolidation: ${"%.1f".format(sc)} mm")

        return SettlementResult(
            immediateSettlement = si,
            consolidationSettlement = sc,
            totalSettlement = total,
            isSafe = total <= limit,
            notes = notes
        )
    }

    /**
     * The consolidation settlement of one layer, in metres.
     *
     * pc decides the branch. Below it the layer is reloading and Cr applies; above it the virgin line
     * with Cc applies; a layer that starts below pc and ends above it takes Cr up to pc and Cc beyond.
     * With no pc the layer is treated as normally consolidated and Cc governs, which is what the engine
     * did for every layer before it read the field at all.
     */
    private fun consolidationOfLayer(layer: SoilLayer, sigma0: Double, deltaSigma: Double): Double {
        val e0 = layer.e0 ?: return 0.0
        val cc = layer.cc ?: return 0.0
        val cr = layer.cr
        val pc = layer.pc
        val sigmaFinal = sigma0 + deltaSigma
        val h = layer.thickness

        return when {
            pc != null && pc > sigma0 && sigmaFinal > pc -> {
                val recompression = cr ?: cc
                (recompression / (1 + e0)) * h * log10(pc / sigma0) +
                    (cc / (1 + e0)) * h * log10(sigmaFinal / pc)
            }
            pc != null && sigmaFinal <= pc && cr != null ->
                (cr / (1 + e0)) * h * log10(sigmaFinal / sigma0)
            else ->
                (cc / (1 + e0)) * h * log10(sigmaFinal / sigma0)
        }
    }
}
