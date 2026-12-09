package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DoublyReinforcedResult
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.PI

/**
 * The bridge from a doubly reinforced design to the result the beam page prints.
 *
 * Each code engine carries a doubly reinforced design that returns [DoublyReinforcedResult] with its bars as
 * strings; the page path asks the same engines for [ReinforcementResult], which carries the areas and the counts.
 * Without this the page had no way to reach the doubly reinforced design at all, so a section past its
 * single-reinforcement limit was answered with tension steel alone.
 *
 * The compression steel's development length is computed by the caller, because it comes from the code the design
 * was made to (ECP 4-2-5-1, SBC/ACI 25.4.9) and only the caller knows which code that is.
 */
object DoublyReinforcedResultMapping {

    /** Count and diameter from a bar string like "5Ø20"; null for "None" or a refusal sentence. */
    fun bars(barString: String): Pair<Int, Double>? {
        if (!barString.contains("Ø")) return null
        return try {
            val parts = barString.split("Ø")
            parts[0].trim().toInt() to parts[1].trim().toDouble()
        } catch (e: Exception) {
            null
        }
    }

    /** The compression bar diameter the design chose, or 0 when it chose none. */
    fun compressionDiameterMm(result: DoublyReinforcedResult): Double = bars(result.compressionBars)?.second ?: 0.0

    /**
     * One design, one result. [compressionDevelopmentLengthMm] is 0 when the design chose no compression bars, and
     * the result then says it needs none.
     */
    fun toReinforcementResult(
        result: DoublyReinforcedResult,
        compressionDevelopmentLengthMm: Double,
        warnings: List<String>,
        codeNotes: List<String>
    ): ReinforcementResult {
        val tension = bars(result.tensionBars)
        val compression = bars(result.compressionBars)
        val tensionCount = tension?.first ?: 0
        val tensionDia = tension?.second ?: 0.0
        val tensionArea =
            if (tensionCount > 0 && tensionDia > 0) tensionCount * PI * tensionDia * tensionDia / 4.0 else 0.0
        val notes = result.codeNotes.split("\n").filter { it.isNotBlank() }
        // The engine's own refusal, when the bar rows and the effective depth do not settle, is a warning and not a
        // footnote: a card that shows a failed check beside a utilization ratio has to say why, in the engine's words.
        // The engine refuses the layout in its own words and keeps the bars it tried: the note is the reason the page
        // prints, and a design that carries one is not printed as a design whatever numbers came with it.
        val refusal = notes.firstOrNull { it.startsWith("The bar rows and the effective depth do not settle") }
            ?: notes.firstOrNull { it.startsWith("Section too small, not a design") }
        val allWarnings = if (refusal != null && refusal !in warnings) warnings + refusal else warnings
        val refusedReason = refusal
        return ReinforcementResult(
            astRequired = result.tensionSteelArea,
            astProvided = tensionArea,
            barDiameter = tensionDia,
            numberOfBars = tensionCount,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            // A design that could not lay its bars out (the section is too small for the moment) returns a refusal
            // sentence instead of a bar string; that is not a safe design and the flag says so.
            isSafe = result.isSafe && tension != null,
            utilizationRatio = result.utilizationRatio,
            warnings = allWarnings,
            codeNotes = codeNotes + notes,
            neutralAxisDepth = result.neutralAxisDepth,
            compressionSteelRequired = result.compressionSteelArea,
            compressionBarDiameter = compression?.second ?: 0.0,
            compressionNumberOfBars = compression?.first ?: 0,
            compressionDevelopmentLengthMm = compressionDevelopmentLengthMm,
            notAssessedReason = refusedReason
        )
    }
}
