// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

/**
 * ECP 201 Table 7-1: the basic wind speed V by location, as the table prints it.
 *
 * The page used to ask for V as a bare number under a caption saying that a location the table does not name takes the
 * nearest listed location's value (7-4-2). The page never did that. It took whatever was typed, so the caption
 * described a rule the arithmetic did not apply, and the number a reader saw had no route back to the table. This
 * object holds the table's own rows, so the primary route can be the table itself.
 *
 * Three things this data does not do, on purpose:
 *  - No default. Every one of these rows is a real place and the page cannot know which one the site is, so nothing
 *    here is preselected.
 *  - No interpolation. These are the printed values. A site between two rows is not a value this table holds, and a
 *    number averaged between Marsa Matruh and Sallum would be a number the code does not print.
 *  - No nearest-location rule. 7-4-2 sends a location the table does not name to the nearest listed one, and
 *    "nearest" needs a distance rule the app has not adopted as a decision. The page offers the typed override for
 *    that case and says plainly that the number is the engineer's, not the table's.
 *
 * The Arabic names are the table's own place names, not translations of the English column.
 */
object EcpWindTable71 {

    /** One printed row: the location as the table names it, the same place in Arabic, and the speed printed for it. */
    data class Location(val nameEn: String, val nameAr: String, val speedMs: Double)

    /**
     * The twenty-one named locations, in the table's own order, grouped by the value the table prints.
     *
     * The groups are the printed column: 42, 39, 36, 33 and 30 m/s. Alexandria's row reads "Alexandria and the coastal
     * areas", which is one row in the table and stays one row here rather than being split into invented neighbours.
     */
    val entries: List<Location> = listOf(
        // 42 m/s
        Location("Marsa Matruh", "مرسى مطروح", 42.0),
        Location("El Dabaa", "الضبعة", 42.0),
        Location("Zaafarana", "الزعفرانة", 42.0),
        // 39 m/s
        Location("Sallum", "السلوم", 39.0),
        Location("Ras Sedr", "رأس سدر", 39.0),
        Location("Ain Sokhna", "العين السخنة", 39.0),
        // 36 m/s
        Location("Aswan", "أسوان", 36.0),
        Location("Asyut", "أسيوط", 36.0),
        Location("Hurghada", "الغردقة", 36.0),
        Location("Abu Sweir", "أبو سوير", 36.0),
        Location("Alexandria and the coastal areas", "الإسكندرية والمناطق الساحلية", 36.0),
        // 33 m/s
        Location("Cairo", "القاهرة", 33.0),
        Location("Dakhla", "الداخلة", 33.0),
        Location("Siwa", "سيوة", 33.0),
        Location("Luxor", "الأقصر", 33.0),
        // 30 m/s
        Location("Minya", "المنيا", 30.0),
        Location("Fayoum", "الفيوم", 30.0),
        Location("Tanta", "طنطا", 30.0),
        Location("Tahreer Directorate", "مديرية التحرير", 30.0),
        Location("Damanhour", "دمنهور", 30.0),
        Location("Mansoura", "المنصورة", 30.0)
    )

    /** The row for [nameEn], or null when the table does not name it. */
    fun byName(nameEn: String): Location? = entries.firstOrNull { it.nameEn == nameEn }

    /** Every speed the table prints, once each, in the order the groups appear. */
    fun printedSpeeds(): List<Double> = entries.map { it.speedMs }.distinct()
}
