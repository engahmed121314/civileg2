package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankResult
import kotlin.math.PI
import kotlin.math.floor

/**
 * Steel weight of the bars a circular tank engine designed, taken off the geometry the result itself carries.
 *
 * A circular tank issues no bar schedule: generateTankBbs refuses it by name because hoop and radial layouts are not
 * modelled. This is not a schedule and does not pretend to be one. It is the wall's designed bars - hoop and vertical,
 * both faces, cut at the wall height plus 40 bar diameters of anchorage, laps not counted - using the same
 * kilograms-per-metre constant the schedule uses, so it is arithmetic on designed bars and not an estimate from a
 * concrete volume.
 *
 * The base mat is NOT in it: nothing in the engine models a radial or ring layout for a circular base, and a number
 * invented for it would be an assumed arrangement in a priced BOQ. When that layout is modelled and the schedule gains
 * this path, the BOQ row must read the schedule instead of this function and must not add the two together.
 */
object TankSteelTakeoff {

    fun circularWallKg(result: TankResult): Double {
        require(result.type.name.contains("CIRCULAR")) { "the circular wall take-off is for a circular tank only" }
        require(result.coverMm > 0.0) { "no recorded cover: a take-off would be cut on an invented cover" }
        val diameterMm = result.length * 1000.0
        val perimeterMm = PI * (diameterMm - 2.0 * result.coverMm).coerceAtLeast(1.0)
        val heightMm = result.height * 1000.0
        val wall = result.wallReinforcement

        fun barsKg(dia: Double, spacing: Double): Double {
            require(dia > 0.0 && spacing > 0.0) { "a designed bar set with no diameter or spacing cannot be taken off" }
            val perFace = floor(perimeterMm / spacing).toInt() + 1
            val count = perFace * 2 // inner and outer face, as the rectangular schedule counts the wall vertical
            val lengthMm = heightMm + 40.0 * dia
            return count * lengthMm / 1000.0 * (dia * dia / 162.0)
        }

        val hoopKg = barsKg(wall.barDiameter, wall.spacing)
        val verticalKg = barsKg(wall.tiesDiameter, wall.tiesSpacing)
        return hoopKg + verticalKg
    }
}
