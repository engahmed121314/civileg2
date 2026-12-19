package com.civileg.app.domain.calculations.base

import kotlin.math.PI
import kotlin.math.min

/**
 * The footprint a tank's base slab is measured on, in one place for the three engines and the drawing.
 *
 * The base runs to the wall outer faces: the walls stand outside the clear span and are cast on the slab, which is what
 * the section drawing shows and what the dimension line on the sheet states (clear span, and clear span + 2t overall).
 * So the slab's area is the clear span plus one wall thickness on each side.
 *
 * The clear span is still the tank: [baseAreaM2] is a quantity, not a capacity. The water volume the capacity is
 * computed on stays length x width x depth inside the walls, and so does the water weight in the uplift check. A page
 * that used this area for capacity would overstate the tank.
 *
 * A circular tank's slab is a disc of the outer diameter. It used to be measured as length x width, which for a circular
 * tank is the square the circle sits in - 27 per cent more concrete than the disc.
 */
object TankFootprint {

    /**
     * The base slab's plan area in m2, from the clear span in metres and the wall thickness in metres.
     *
     * The same rule for every tank type: ground, underground and the retired elevated case all stand their walls outside
     * the clear span on a slab that runs to their outer faces, so the type does not enter here. What the type changes is
     * what the base is designed for, which the page states separately, not the footprint it occupies.
     */
    fun baseAreaM2(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): Double =
        if (isCircular) {
            val outerDiameter = min(lengthM, widthM) + 2.0 * wallThicknessM
            PI * outerDiameter * outerDiameter / 4.0
        } else {
            (lengthM + 2.0 * wallThicknessM) * (widthM + 2.0 * wallThicknessM)
        }

    /** The note the page carries, so a reader knows which footprint the concrete figure was measured on. */
    fun note(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): String {
        val area = baseAreaM2(isCircular, lengthM, widthM, wallThicknessM)
        val shape = if (isCircular) "قطر خارجي ${"%.0f".format((min(lengthM, widthM) + 2.0 * wallThicknessM) * 1000)} مم" else
            "${"%.0f".format((lengthM + 2.0 * wallThicknessM) * 1000)} × ${"%.0f".format((widthM + 2.0 * wallThicknessM) * 1000)} مم"
        return "قاعدة الخزان: كمية الخرسانة مقيسة على الوجه الخارجي للحوائط ($shape = ${"%.2f".format(area)} م²) لأن الحوائط تقف خارج البحر الصافي وتُصب على البلاطة. السعة وحجم الماء على البحر الصافي."
    }

    fun noteEnglish(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): String {
        val area = baseAreaM2(isCircular, lengthM, widthM, wallThicknessM)
        val shape = if (isCircular) "outer diameter ${"%.0f".format((min(lengthM, widthM) + 2.0 * wallThicknessM) * 1000)} mm" else
            "${"%.0f".format((lengthM + 2.0 * wallThicknessM) * 1000)} x ${"%.0f".format((widthM + 2.0 * wallThicknessM) * 1000)} mm"
        return "Tank base quantity: measured on the wall outer faces ($shape = ${"%.2f".format(area)} m2), because the walls stand outside the clear span and are cast on the slab. Capacity and water volume stay the clear span."
    }
}
