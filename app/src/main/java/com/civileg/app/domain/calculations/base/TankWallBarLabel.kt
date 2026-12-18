package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * What the two wall bar groups are called for the shape the engine designed.
 *
 * The tank result carries the wall bars twice - [CalculatorEngine.TankResult.wallReinforcement] is always the engine's
 * main wall bar, and the by-direction pair [CalculatorEngine.TankResult.wallVerticalBar] /
 * [CalculatorEngine.TankResult.wallHorizontalBar] is mapped for the shape. For a circular tank the main bar is the
 * HOOP, so a surface that printed wallReinforcement and wallHorizontalBar printed the hoop twice under two labels -
 * "Wall Reinforcement" and "Wall Horizontal Steel (each face)" - and never printed the vertical bar at all, while the
 * DXF sheet drew it. The page and the report read the by-direction pair and label it from here, so they agree with the
 * sheet instead of disagreeing with it.
 */
object TankWallBarLabel {

    /** The label the report gives the wall's vertical bars. */
    const val VERTICAL: String = "Wall Vertical Reinforcement"

    /** The label the report gives the horizontal distribution bars of a rectangular tank's wall. */
    const val HORIZONTAL: String = "Wall Horizontal Steel (each face)"

    /** The label the report gives the hoop bars of a circular tank's wall. */
    const val HOOP: String = "Wall Hoop Reinforcement (each face)"

    /** True for the shapes whose circumferential bar is the hoop. */
    fun isCircular(type: CalculatorEngine.TankType): Boolean = type.name.contains("CIRCULAR")

    /** The report's label for the second wall bar group: horizontal for a rectangular wall, hoop for a circular one. */
    fun secondGroup(type: CalculatorEngine.TankType): String = if (isCircular(type)) HOOP else HORIZONTAL
}
