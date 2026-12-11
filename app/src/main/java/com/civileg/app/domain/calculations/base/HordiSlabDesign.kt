package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.*
import com.civileg.app.domain.entities.BarBondClass

/**
 * Interface for Hordi/Ribbed/Joist Slab design.
 */
interface HordiSlabDesign {
    companion object {
        const val DEFAULT_COVER_MM = 25.0
        const val DEFAULT_LINK_DIA_MM = 8.0
        const val DEFAULT_MAIN_BAR_DIA_MM = 12.0
    }

    fun designHordiSlab(
        fcu: Double,
        fy: Double,
        ribWidth: Double,           // mm
        ribSpacing: Double,         // mm (Center to center)
        totalThickness: Double,     // mm
        toppingThickness: Double,   // mm
        span: Double,               // mm
        designMoment: Double,       // kN.m/rib
        designShear: Double,        // kN/rib
        loadCombination: LoadCombination,
        coverMm: Double = DEFAULT_COVER_MM,     // concrete cover to link outside, mm
        linkDiaMm: Double = DEFAULT_LINK_DIA_MM,    // link/stirrup diameter, mm
        mainBarDiaMm: Double = DEFAULT_MAIN_BAR_DIA_MM, // main bar diameter, mm
        barBondClass: BarBondClass = BarBondClass.UNKNOWN,
        // End support/continuity for the deemed-to-satisfy deflection check
        // (ECP Table 4-10 / SBC Table 9.3.1.1). UNSPECIFIED = the check does
        // NOT run; no support system is presumed (simply-supported would be
        // UNconservative against a cantilever).
        supportCondition: SlabSupportCondition = SlabSupportCondition.UNSPECIFIED,
        // User declaration that loading is ordinary and no deflection-sensitive
        // elements are supported. UNDECLARED = the check does NOT run.
        loadingApplicability: DeflectionLoadingApplicability = DeflectionLoadingApplicability.UNDECLARED
    ): SlabDesignResult
}

/**
 * The hordi slab steel quantities this app issues, and what each one covers. Every one of them is a strip or partial
 * figure, never a panel or member total: the concrete row beside them is a 1 m periodic strip over the net ribs and
 * topping, a different basis, so a steel row and the concrete row are not addends of one another. A reader who prices
 * a building from a per-metre figure is wrong by the number of ribs, so each sentence says which bars and which strip.
 */
object HordiSlabSteelBasis {
    /** Partial panel bottom bars, taken from that partial panel's own schedule. */
    val PARTIAL_PANEL_NOTE: String = "bottom straight bars of ONE PARTIAL PANEL at their developed lengths, from that " +
        "partial panel schedule; no other steel is included, and the concrete row is a 1 m periodic strip on a " +
        "different basis"
    /** Main bar bodies of a single rib. */
    val ONE_RIB_NOTE: String = "main straight bar bodies of ONE RIB ONLY (no distribution, topping or other steel): " +
        "an incomplete steel take-off, not a panel or member quantity, and the concrete row is a 1 m periodic strip " +
        "on a different basis"
    /** No schedule for this design: no steel figure is issued. */
    val NONE_NOTE: String = "no steel quantity is issued (no bar schedule for this design); the concrete row is a " +
        "1 m periodic strip on a different basis"
    /** A per-metre strip figure supplied by the caller. */
    val STRIP_NOTE: String = "steel per 1 m width of the strip, not a panel or member total (the concrete row is the " +
        "same strip)"
    /** The panel the user dimensioned, from the one-rib schedule repeated at the rib pitch. */
    val PANEL_NOTE: String = "main straight bar bodies of the scheduled rib, repeated at the rib pitch across the " +
        "panel width and once per span along its length; distribution, topping, stirrup, anchorage and cross-rib " +
        "steel are NOT included, so this is a lower bound, not a complete member take-off"
    /** The sentence that matches the figure that is actually printed. */
    fun note(partialPanelKg: Double?, oneRibKg: Double?): String = when {
        partialPanelKg != null -> PARTIAL_PANEL_NOTE
        oneRibKg != null -> ONE_RIB_NOTE
        else -> NONE_NOTE
    }
}
