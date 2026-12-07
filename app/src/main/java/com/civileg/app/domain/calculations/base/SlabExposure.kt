package com.civileg.app.domain.calculations.base

/**
 * Exposure of a slab or joist, in the three cases Table 20.6.1.3.1 of the print
 * distinguishes for bars Dia36 and smaller: not exposed to weather, exposed to
 * weather, cast against and permanently in contact with ground.
 *
 * The table is the source of the cover, not this file: the numbers here are the
 * table's, printed on its own page, and a change to the table changes them.
 */
enum class SlabExposure(val cover: Double, val labelEn: String, val labelAr: String) {
    NOT_EXPOSED(20.0, "Not exposed (interior)", "غير معرّضة للجو"),
    EXPOSED_TO_WEATHER(40.0, "Exposed to weather", "معرّضة للجو"),
    CAST_ON_GROUND(75.0, "Cast on ground", "مصبوبة على الأرض")
}
