package com.civileg.app.domain.entities

/**
 * Take-off geometry for the advanced slab page: a quantity is the member's own dimensions, and where the page does
 * not collect a dimension the row says so rather than carrying a factor that stands in for it.
 */
object SlabTakeOff {

    /**
     * The drop panels' share of a flat slab's depth, as an equivalent thickness in mm over the whole panel.
     *
     * A regular column grid gives one drop per panel: the panel carries four corner drops and each drop is shared by
     * the four panels meeting at its column, so the four shares add up to one whole drop. What the drops add to the
     * panel's volume is therefore the drop's plan area times its thickness, spread over the panel's plan area. That
     * is entered geometry only, and it is the same in every code, because the concrete a drop contains does not
     * depend on which code designed the slab.
     *
     * This replaces two different guesses at the same geometry: 0.2 of the drop thickness in the ECP engine and 0.15
     * in the ACI engine, both reading neither the drop's plan size nor the panel's.
     *
     * Returns 0.0 when the panel has no plan area, because there is then no panel to spread a drop over and the
     * panel's own volume is zero as well.
     */
    fun dropShareThicknessMm(slab: SlabType.FlatSlab): Double {
        val panelArea = slab.panelLength * slab.panelWidth
        if (panelArea <= 0.0) return 0.0
        return slab.dropPanelSize * slab.dropPanelSize * slab.dropPanelThickness / panelArea
    }
}
