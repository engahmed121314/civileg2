package com.civileg.app.domain.plan2d

/**
 * Which layers the plan shows, and what each one is hatched with.
 *
 * A layer belongs to an element kind. Visibility and hatch are a property of the plan, stored with it, so a
 * plan reopened tomorrow looks the way it was left; they are not a view setting that resets. The hatch is the
 * pattern the exporter writes for that kind and the pattern the canvas fills with, so the screen and the sheet
 * agree by construction.
 *
 * Nothing here decides a colour: the canvas takes its colours from the theme and the sheet from its layer table.
 */
data class PlanLayer(
    val kind: PlanElementKind,
    val visible: Boolean = true,
    /** Hatch pattern name for this kind on the sheet; "SOLID" means a filled area, "" means no hatch. */
    val hatch: String = "SOLID"
)

object PlanLayers {

    /** One layer per element kind, all visible, with the default hatch for each. */
    fun defaults(): List<PlanLayer> = PlanElementKind.values().map { PlanLayer(it, visible = true, hatch = defaultHatch(it)) }

    fun defaultHatch(kind: PlanElementKind): String = when (kind) {
        PlanElementKind.COLUMN -> "SOLID"
        PlanElementKind.FOOTING -> ""
    }

    /** The layers as a map, so a caller can ask for one kind without scanning. */
    fun byKind(layers: List<PlanLayer>): Map<PlanElementKind, PlanLayer> {
        val given = layers.associateBy { it.kind }
        // A kind missing from the stored list takes its default rather than disappearing from the drawing.
        return defaults().associate { d -> d.kind to (given[d.kind] ?: d) }
    }

    fun isVisible(layers: List<PlanLayer>, kind: PlanElementKind): Boolean = byKind(layers)[kind]?.visible ?: true

    /**
     * The elements the drawing shows: the placed elements whose kind is on a visible layer, in plan order.
     *
     * The page and the exported sheet both take their elements from here, so a hidden layer cannot be missing
     * from one and present in the other. Marks are numbered over the whole plan, not over this list, so hiding
     * a layer does not renumber the elements that are still shown.
     */
    fun visibleElements(elements: List<PlacedElement>, layers: List<PlanLayer>): List<PlacedElement> {
        val visible = byKind(layers)
        return elements.filter { visible[it.kind]?.visible ?: true }
    }

    /** The kinds hidden on the plan, in the enum's order, for a sheet that has to say what it left out. */
    fun hiddenKinds(layers: List<PlanLayer>): List<PlanElementKind> =
        byKind(layers).values.filter { !it.visible }.map { it.kind }.sortedBy { it.ordinal }

    /** Sets one kind's visibility, leaving every other layer as it was. */
    fun withVisibility(layers: List<PlanLayer>, kind: PlanElementKind, visible: Boolean): List<PlanLayer> =
        byKind(layers).values.map { if (it.kind == kind) it.copy(visible = visible) else it }
}
