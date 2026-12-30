package com.civileg.app.domain.calculations.base

/**
 * The rib count a hordi plan draws, from the count the design states.
 *
 * No clause is implemented here: how many ribs a panel has is the design's own number, not a code rule.
 *
 * The plan computed it from the drawn width - ((width / spacing).toInt() + 1) - with the width defaulted to 4 m and
 * nobody passing one, and floored the result at three. So a 500 mm rib spacing drew nine ribs across a panel nobody
 * entered, and a two-rib panel was drawn as three at a spacing the design did not set. The exported sheet had already
 * stopped doing this and draws the count the case states; the picture now reads the same number, and where the design
 * states none it draws no rib pattern rather than inventing one.
 */
object HordiPanelRibs {

    /** @param panelRibCount the design's rib count, or null when it states none */
    fun drawn(panelRibCount: Int?): Int? =
        if (panelRibCount != null && panelRibCount > 0) panelRibCount else null
}
