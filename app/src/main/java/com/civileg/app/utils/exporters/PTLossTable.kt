package com.civileg.app.utils.exporters

import com.civileg.app.domain.calculations.base.posttensioned.PTLosses

/**
 * The prestress-loss components, in one place.
 *
 * Why this exists: the post-tensioned screen printed the six components and the total, and the exported PDF printed
 * only the total. A reader of the report could not see which component carried the loss, and nothing kept the two
 * surfaces in step. Both now read this list, so a component renamed or added here reaches the page and the report
 * together instead of drifting apart.
 *
 * The values are the ones PTDesignEngine.calculateLosses computed for the member. Nothing here computes, rounds to a
 * different precision, or defaults a number.
 */
object PTLossTable {

    /** One loss component: the label both surfaces print, and the value the engine computed for it, in MPa. */
    data class Component(val label: String, val valueMPa: Double)

    /** The six components, in the order the screen lists them. */
    fun components(losses: PTLosses): List<Component> = listOf(
        Component("Elastic shortening", losses.elasticShortening),
        Component("Creep", losses.creep),
        Component("Shrinkage", losses.shrinkage),
        Component("Relaxation", losses.steelRelaxation),
        Component("Friction", losses.friction),
        Component("Anchorage slip", losses.anchorageSlip)
    )

    /**
     * The rows the exported report prints for those components, labelled so they read as one group under the total
     * the report already carried. [format] is the report's own number formatter, so the report keeps one style.
     */
    fun reportRows(losses: PTLosses, format: (Double) -> String): Map<String, String> {
        val rows = LinkedHashMap<String, String>()
        components(losses).forEach { rows["Losses - ${it.label}"] = "${format(it.valueMPa)} MPa" }
        return rows
    }
}
