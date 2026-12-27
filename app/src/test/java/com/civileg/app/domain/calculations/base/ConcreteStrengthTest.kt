// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Test

/** One 0.8, used both ways, so the two strengths cannot drift apart. */
class ConcreteStrengthTest {

    @Test
    fun `the cylinder strength is 0_8 of the cube strength`() {
        assertEquals(20.0, ConcreteStrength.cylinderFromCube(25.0), 1e-9)
        assertEquals(24.0, ConcreteStrength.cylinderFromCube(30.0), 1e-9)
    }

    @Test
    fun `the cube strength is the same 0_8 inverted, not a second factor`() {
        assertEquals(25.0, ConcreteStrength.cubeFromCylinder(20.0), 1e-9)
        assertEquals(31.25, ConcreteStrength.cubeFromCylinder(25.0), 1e-9)
    }

    @Test
    fun `the two directions are inverses of each other`() {
        for (v in listOf(20.0, 25.0, 30.0, 35.0, 40.0, 50.0)) {
            assertEquals(v, ConcreteStrength.cubeFromCylinder(ConcreteStrength.cylinderFromCube(v)), 1e-9)
        }
    }
}
