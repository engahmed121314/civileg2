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
    /**
     * The concrete a waffle slab contains, in m3, from its own entered geometry: the topping over the whole plan,
     * plus the ribs in both directions below it, less the intersections the two directions would otherwise count
     * twice.
     *
     * This replaces two factors that stood in for the same geometry and disagreed by 9 per cent on identical
     * input: 0.6 of the overall depth in the ECP engine and 0.55 in the ACI engine. Neither read the rib width,
     * the rib spacing or the topping, so neither number was the member, and the two codes designed the same slab
     * to the same dimensions and printed different concrete.
     *
     * The geometry is the supported equal-spacing case the page collects: ribs at [SlabType.Waffle.ribSpacing] in
     * both directions, one on each edge of the plan, so a span that is an exact multiple of the spacing carries
     * span/spacing + 1 ribs. A plan whose span is not a multiple of the spacing carries the same count truncated,
     * which is what a layout that starts and ends on a rib gives.
     *
     * Units: the plan is entered in metres and the section in mm, so the topping is area x mm / 1000 and a rib is
     * its length in metres times its section in m2.
     *
     * Zero is returned when the section cannot be laid out at all - a non-positive spacing, rib width, rib depth or
     * plan dimension - because a quantity with no geometry is zero and visible, not a plausible number.
     */
    fun waffleVolumeM3(slab: SlabType.Waffle): Double {
        val lx = slab.shortSpan
        val ly = slab.longSpan
        val spacing = slab.ribSpacing
        val ribWidth = slab.ribWidth
        val ribDepth = slab.ribDepth
        if (lx <= 0.0 || ly <= 0.0 || spacing <= 0.0 || ribWidth <= 0.0 || ribDepth <= 0.0) return 0.0
        val topping = (slab.totalThickness - ribDepth).coerceAtLeast(0.0)
        // Ribs running along the short span are spaced across the long one, and the other way about. The counts come
        // from the one layout the plan also reads.
        val acrossLong = ribCount(ly, spacing)
        val acrossShort = ribCount(lx, spacing)
        val ribSectionM2 = ribWidth * ribDepth / 1_000_000.0
        val toppingM3 = topping * lx * ly / 1000.0
        val shortRibsM3 = acrossLong * lx * ribSectionM2
        val longRibsM3 = acrossShort * ly * ribSectionM2
        // The crossings are inside both families and were counted twice: remove one of the two counts.
        val crossingsM3 = acrossLong * acrossShort * (ribWidth * ribWidth * ribDepth / 1_000_000_000.0)
        return toppingM3 + shortRibsM3 + longRibsM3 - crossingsM3
    }

    /**
     * The rib layout of a waffle panel at one spacing, for the supported equal-spacing case the page collects.
     *
     * Ribs run in both directions at [SlabType.Waffle.ribSpacing], one on each edge of the plan, so a span that is a
     * whole number of spacings carries span/spacing + 1 ribs and span/spacing pans between them. A span that is not a
     * whole number carries the truncated count, which is what a layout starting and ending on a rib gives: the last
     * pan is wider than the rest and no rib is placed on an edge it does not reach.
     *
     * This lives here so the quantity and the plan count the same ribs. They did not: the take-off truncated and the
     * plan rounded, so a 5.3 m span at 600 mm showed nine pans on the drawing and eight in the concrete.
     */
    fun ribCount(spanM: Double, spacingMm: Double): Int {
        if (spanM <= 0.0 || spacingMm <= 0.0) return 0
        return (spanM * 1000.0 / spacingMm).toInt() + 1
    }

    /** Pans between the ribs at one spacing: one fewer than the ribs, and zero when no rib fits. */
    fun panCount(spanM: Double, spacingMm: Double): Int {
        val ribs = ribCount(spanM, spacingMm)
        return if (ribs > 1) ribs - 1 else 0
    }
}
