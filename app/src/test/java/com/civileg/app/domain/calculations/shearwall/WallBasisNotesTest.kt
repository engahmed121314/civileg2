// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.shearwall

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A wall result says what it rests on: which edition was read, and how the entered strength was read.
 *
 * The field existed and only the ACI engine filled it, so an ECP or SBC wall could pass and say nothing about its
 * provenance. Each engine now states its own, and the Arabic page shows it with the notes, so it has to be worded too.
 */
class WallBasisNotesTest {

    private fun wall() = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 500.0,
        shearForce = 100.0,
        bendingMoment = 500.0,
        fcu = 30.0,
        fy = 420.0,
        fyv = 420.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0
    )

    @Test
    fun `the ECP wall states its edition and how the strength was read`() {
        val basis = ECPShearWall().designWall(wall()).basisNotes
        assertTrue("an ECP wall must state its basis: $basis", basis.isNotEmpty())
        val line = basis.first()
        assertTrue("the code is named: $line", line.contains("ECP 203"))
        assertFalse("no edition year on a note: $line", line.contains("2025"))
        assertTrue("and how the entered strength was read: $line", line.contains("fcu") && line.contains("gamma_c"))
        assertNotEquals("and it is worded for the Arabic page", line, ShearWallNoteArabic.note(line))
    }

    @Test
    fun `the SBC wall states its edition and how the strength was read`() {
        val basis = SBCShearWall().designWall(wall()).basisNotes
        assertTrue("an SBC wall must state its basis: $basis", basis.isNotEmpty())
        val line = basis.first()
        assertTrue("the code is named: $line", line.contains("SBC 304"))
        assertFalse("no edition designation on a note: $line", line.contains("CR-18"))
        assertTrue("and how the entered strength was read: $line", line.contains("f'c") && line.contains("lambda = 1"))
        assertNotEquals("and it is worded for the Arabic page", line, ShearWallNoteArabic.note(line))
    }
}
