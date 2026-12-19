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

    /** The tank itself: the clear span the capacity and the water volume are computed on, m2. */
    fun clearAreaM2(isCircular: Boolean, lengthM: Double, widthM: Double): Double =
        if (isCircular) PI * min(lengthM, widthM) * min(lengthM, widthM) / 4.0 else lengthM * widthM

    /**
     * The wall's plan area in m2: the ring between the clear span and the outer faces. Its volume is this times the
     * wall height, and it counts the four corner blocks once each - the old 2(L+B) x t left them out.
     */
    fun wallRingAreaM2(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): Double =
        baseAreaM2(isCircular, lengthM, widthM, wallThicknessM) - clearAreaM2(isCircular, lengthM, widthM)

    /**
     * The line a wall bar is placed on, in metres: the middle of the wall, which is where the bar sits. The schedule
     * used to cut the bars on the inner face, so the concrete stood on the outer faces and the steel on the inner one.
     */
    fun wallMeanPerimeterM(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): Double =
        if (isCircular) PI * (min(lengthM, widthM) + wallThicknessM)
        else 2.0 * (lengthM + widthM + 2.0 * wallThicknessM)

    /** The note the page carries, so a reader knows which footprint the concrete figure was measured on. */
    fun note(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): String {
        val area = baseAreaM2(isCircular, lengthM, widthM, wallThicknessM)
        val shape = if (isCircular) "قطر خارجي ${"%.0f".format((min(lengthM, widthM) + 2.0 * wallThicknessM) * 1000)} مم" else
            "${"%.0f".format((lengthM + 2.0 * wallThicknessM) * 1000)} × ${"%.0f".format((widthM + 2.0 * wallThicknessM) * 1000)} مم"
        return "قاعدة الخزان: كمية الخرسانة مقيسة على الوجه الخارجي للحوائط ($shape = ${"%.2f".format(area)} م²) لأن الحوائط تقف خارج البحر الصافي وتُصب على البلاطة. السعة وحجم الماء على البحر الصافي."
    }

    /** The note the page carries for the wall: its concrete is the ring, and its bars are cut on the mean line. */
    fun wallNote(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): String {
        val ring = wallRingAreaM2(isCircular, lengthM, widthM, wallThicknessM)
        val line = wallMeanPerimeterM(isCircular, lengthM, widthM, wallThicknessM)
        return "حوائط الخزان: خرسانة الحوائط هي الحلقة بين البحر الصافي والوجه الخارجي (${"%.2f".format(ring)} م² × الارتفاع)، وأسياخ الحوائط تُقطع على خط المنتصف (${"%.2f".format(line)} م) لا على الوجه الداخلي، لأن الحوائط تقف خارج البحر الصافي. السعة وحجم الماء على البحر الصافي."
    }

    fun wallNoteEnglish(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): String {
        val ring = wallRingAreaM2(isCircular, lengthM, widthM, wallThicknessM)
        val line = wallMeanPerimeterM(isCircular, lengthM, widthM, wallThicknessM)
        return "Tank walls: the wall concrete is the ring between the clear span and the outer faces (${"%.2f".format(ring)} m2 x height), and the wall bars are cut on the wall's mean line (${"%.2f".format(line)} m), not on the inner face, because the walls stand outside the clear span. Capacity and water volume stay the clear span."
    }

    fun noteEnglish(isCircular: Boolean, lengthM: Double, widthM: Double, wallThicknessM: Double): String {
        val area = baseAreaM2(isCircular, lengthM, widthM, wallThicknessM)
        val shape = if (isCircular) "outer diameter ${"%.0f".format((min(lengthM, widthM) + 2.0 * wallThicknessM) * 1000)} mm" else
            "${"%.0f".format((lengthM + 2.0 * wallThicknessM) * 1000)} x ${"%.0f".format((widthM + 2.0 * wallThicknessM) * 1000)} mm"
        return "Tank base quantity: measured on the wall outer faces ($shape = ${"%.2f".format(area)} m2), because the walls stand outside the clear span and are cast on the slab. Capacity and water volume stay the clear span."
    }
}
