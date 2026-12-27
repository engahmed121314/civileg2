// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * Quick-load presets: the geometry of a building type, and nothing about the site.
 *
 * A preset used to carry a basic wind speed, an exposure, and - for the two tall ones - a first mode and a damping
 * ratio. Every one of those is a fact the page refuses to default: the speed is a Figure 26-2 map value this app
 * does not carry, the exposure decides which Kz column the result came from, and the first mode decides whether the
 * gust factor is the rigid 0.85 or the flexible value. A preset that filled them handed a check numbers the user
 * never chose, which is the defect the page was fixed for - and the chip did not even reach the fields it was
 * setting, so what it did reach was an exposure nobody picked.
 *
 * So a preset fills the building and leaves the four site facts to the user, who then reads them off the map, the
 * terrain and the openings the building actually has.
 */
enum class WindPreset(val label: String) {
    LOW_RISE_RESIDENTIAL("Low-Rise Residential"),
    HIGH_RISE_OFFICE("High-Rise Office"),
    WAREHOUSE("Warehouse / Industrial"),
    COASTAL_TOWER("Coastal Tower")
}

/**
 * The fields a preset fills, as the strings the screen shows.
 *
 * Deliberately narrow: there is no field here for a wind speed, a terrain category, a topography factor, an opening
 * state, a first mode or a damping ratio, so a preset cannot carry one however it is written later. A test pins that
 * by name. [isFlexibleStructure] is the one switch it does set, because a 60 m office and a 100 m tower are flexible
 * buildings - and with the switch on and no first mode entered, the page refuses to calculate rather than assuming a
 * rigid one.
 */
data class WindPresetFields(
    val buildingHeight: String,
    val buildingWidth: String,
    val buildingDepth: String,
    val roofType: RoofType,
    val roofSlope: String,
    val numberOfFloors: String,
    val isFlexibleStructure: Boolean
)

fun windPresetFields(preset: WindPreset): WindPresetFields = when (preset) {
    WindPreset.LOW_RISE_RESIDENTIAL ->
        WindPresetFields("10.0", "12.0", "10.0", RoofType.GABLED, "15.0", "3", false)
    WindPreset.HIGH_RISE_OFFICE ->
        WindPresetFields("60.0", "25.0", "20.0", RoofType.FLAT, "0.0", "15", true)
    WindPreset.WAREHOUSE ->
        WindPresetFields("8.0", "30.0", "50.0", RoofType.GABLED, "10.0", "1", false)
    WindPreset.COASTAL_TOWER ->
        WindPresetFields("100.0", "20.0", "15.0", RoofType.FLAT, "0.0", "25", true)
}
