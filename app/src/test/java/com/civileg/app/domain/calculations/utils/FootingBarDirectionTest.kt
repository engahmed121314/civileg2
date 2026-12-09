package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The footing sheet prints two bar marks: 1, "X-bottom", whose plan length is the footing's length, and 2, "Y-bottom",
 * whose plan length is its width. The result's fields are named for the direction the bars run, so these tests pin the
 * pairing: the count named for the length is the count on mark 1 and it is cut off the length dimension.
 *
 * A change that puts the width count into the along-length field would print the wrong number against mark 1 on the
 * sheet; it fails here instead.
 */
class FootingBarDirectionTest {

    private fun footing(length: Double, width: Double, along: Int, across: Int): FootingResult = FootingResult(
        type = FootingType.ISOLATED,
        width = width,
        length = length,
        thickness = 500.0,
        soilPressure = 150.0,
        allowablePressure = 200.0,
        reinforcementBottom = ReinforcementBar(
            numBars = along,
            diameter = 16,
            spacing = 200.0,
            type = "Bottom",
            weightKg = 20.0
        ),
        isSafe = true,
        code = DesignCode.ECP,
        concreteVolume = 2.0,
        steelWeight = 40.0,
        cost = 0.0,
        barsAlongLength = along,
        barsAcrossWidth = across,
        barDiameter = 16
    )

    @Test
    fun `mark 1 carries the along-length count and a cut length off the length dimension`() {
        // Plan dimensions differ, so the two directions cannot be mistaken for one another.
        val entries = BbsGenerator.generateFootingBbs("F1", footing(length = 3000.0, width = 1600.0, along = 9, across = 17))
        val mark1 = entries.first { it.barMark == "01" }
        val mark2 = entries.first { it.barMark == "02" }

        assertEquals("mark 1 is the along-length bars", 9, mark1.count)
        assertEquals("mark 2 is the across-width bars", 17, mark2.count)
        // Both are cut cover to cover, so the difference between them is the difference between the plan dimensions
        // whatever the cover is. This is the assertion that binds each mark to a dimension.
        assertEquals(3000.0 - 1600.0, mark1.lengthA - mark2.lengthA, 1e-9)
        assertTrue("the length-direction bar is the longer one here", mark1.lengthA > mark2.lengthA)
    }

    @Test
    fun `exchanging the two counts moves the counts and leaves the cut lengths on their dimensions`() {
        val straight = footing(length = 3000.0, width = 1600.0, along = 9, across = 17)
        val exchanged = straight.copy(barsAlongLength = 17, barsAcrossWidth = 9)

        val a1 = BbsGenerator.generateFootingBbs("F1", straight).first { it.barMark == "01" }
        val b1 = BbsGenerator.generateFootingBbs("F1", exchanged).first { it.barMark == "01" }

        assertEquals("mark 1 follows the along-length field", 9, a1.count)
        assertEquals("mark 1 follows the along-length field", 17, b1.count)
        assertEquals(
            "the cut length belongs to the mark's dimension, not to the count",
            a1.lengthA, b1.lengthA, 1e-9
        )
    }
}
