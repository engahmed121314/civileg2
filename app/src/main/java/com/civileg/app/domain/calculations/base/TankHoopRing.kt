package com.civileg.app.domain.calculations.base

import kotlin.math.floor

/**
 * The hoop rings of a circular tank's wall: one place for their count and their cutting length, so the bar schedule and
 * the sheet's shape panel cannot state two different rings.
 *
 * The hoop bar sits in the middle of the wall, so its ring is the mean circumference pi(D + t) - the same line
 * [TankFootprint.wallMeanPerimeterM] cuts every other wall bar on. The ring is closed with one lap; the lap is the one the
 * engine recorded for the horizontal direction, and with none recorded the cut is the ring itself.
 */
object TankHoopRing {

    /** The hoop area is split equally between the two faces, so the rings come in two layers. */
    const val LAYERS: Int = 2

    /**
     * The rings in one layer: the first at one cover above the base, then one every [pitchMm] up the wall. The top cover
     * is not counted, which is why the clear height is measured between the two covers.
     */
    fun perLayer(heightMm: Double, coverMm: Double, pitchMm: Double): Int {
        if (pitchMm <= 0.0) return 0
        val clear = heightMm - 2.0 * coverMm
        if (clear <= 0.0) return 0
        return floor(clear / pitchMm).toInt() + 1
    }

    /** The rings in the tank: both layers. */
    fun count(heightMm: Double, coverMm: Double, pitchMm: Double): Int =
        perLayer(heightMm, coverMm, pitchMm) * LAYERS

    /** The closed ring's developed length on the wall's mean line, in mm. */
    fun developedMm(lengthM: Double, widthM: Double, wallThicknessM: Double): Double =
        TankFootprint.wallMeanPerimeterM(true, lengthM, widthM, wallThicknessM) * 1000.0

    /** The lap the engine recorded for the horizontal direction, or null when it recorded none. */
    fun lapMm(bondLengths: TankBondLengths): Double? =
        bondLengths.wallHorizontalLapMm.takeIf { bondLengths.isRecorded && it > 0.0 }

    /** The cutting length: the ring plus its one lap. */
    fun cutMm(lengthM: Double, widthM: Double, wallThicknessM: Double, bondLengths: TankBondLengths): Double =
        developedMm(lengthM, widthM, wallThicknessM) + (lapMm(bondLengths) ?: 0.0)
}
