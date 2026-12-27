// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a preset may fill.
 *
 * The page was fixed so that a wind speed, an exposure, a topography factor, an opening state and a first mode are
 * entered rather than assumed. A preset is the other door into the same fields: one that carries a site fact hands a
 * check a number the user never chose, and the chip is easy to press. These cases keep that door shut by name, so a
 * later preset cannot re-add a wind speed or a first mode without this file failing.
 *
 * They also pin that a preset fills something: the chip used to write the ViewModel and be overwritten by the screen's
 * own fields, so it changed nothing an engineer could see except the exposure.
 */
class WindPresetsTest {

    @Test
    fun `a preset cannot carry a value the user did not choose`() {
        val carried = WindPresetFields::class.java.declaredFields.map { it.name }.toSet()
        val siteAndStructureFacts = listOf(
            "basicWindSpeed",     // a Figure 26-2 map value this app does not carry
            "terrainCategory",    // decides which Kz column the result comes from
            "topographyFactor",   // 1.0 means assumed flat ground
            "openingsInWindward", // a factor of three in the internal pressure term
            "naturalFrequency",   // decides rigid G = 0.85 versus the flexible gust factor
            "dampingRatio"
        )
        for (fact in siteAndStructureFacts) {
            assertFalse(
                "a preset may not carry $fact: the page refuses to default it, and a preset is the same assumption",
                fact in carried
            )
        }
    }

    @Test
    fun `every preset fills the building it names`() {
        for (preset in WindPreset.entries) {
            val fields = windPresetFields(preset)
            assertTrue("$preset has no height", fields.buildingHeight.toDouble() > 0.0)
            assertTrue("$preset has no width", fields.buildingWidth.toDouble() > 0.0)
            assertTrue("$preset has no depth", fields.buildingDepth.toDouble() > 0.0)
            assertTrue("$preset has no storeys", fields.numberOfFloors.toInt() >= 1)
            assertTrue("$preset has no roof slope", fields.roofSlope.toDouble() >= 0.0)
        }
    }

    @Test
    fun `the two tall presets turn the flexible switch on and still leave the first mode to the user`() {
        // A 60 m office and a 100 m tower are flexible buildings, so the switch belongs on; with no first mode entered
        // the page then refuses to calculate rather than falling back to the rigid G = 0.85.
        assertTrue(windPresetFields(WindPreset.HIGH_RISE_OFFICE).isFlexibleStructure)
        assertTrue(windPresetFields(WindPreset.COASTAL_TOWER).isFlexibleStructure)
        // The low-rise house and the warehouse are rigid, and the switch stays off for them.
        assertFalse(windPresetFields(WindPreset.LOW_RISE_RESIDENTIAL).isFlexibleStructure)
        assertFalse(windPresetFields(WindPreset.WAREHOUSE).isFlexibleStructure)
    }
}

