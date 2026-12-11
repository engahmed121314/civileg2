package com.civileg.app.domain.calculations.shearwall

import com.civileg.app.domain.WallType
import com.civileg.app.domain.wallTypeFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The class the page designs as comes from the two questions the code distinguishes (ECP 203-2025 6-8-3-1), and a
 * question nobody answered gives no class at all: an unanswered role is not "outside the system", and an unanswered
 * coupling question is not "not coupled".
 */
class ShearWallClassFromRoleTest {

    @Test
    fun `an unanswered role gives no class`() {
        assertNull(wallTypeFor(null, null))
        // a coupling answer on its own is not a class: the question does not apply outside a ductile wall
        assertNull(wallTypeFor(null, true))
        assertNull(wallTypeFor(null, false))
    }

    @Test
    fun `a wall outside the lateral system is ordinary`() {
        assertEquals(WallType.ORDINARY, wallTypeFor(false, null))
        assertEquals(WallType.ORDINARY, wallTypeFor(false, true))
        assertEquals(WallType.ORDINARY, wallTypeFor(false, false))
    }

    @Test
    fun `a ductile wall needs the coupling answer before it has a class`() {
        assertNull(wallTypeFor(true, null))
        assertEquals(WallType.SPECIAL, wallTypeFor(true, false))
        assertEquals(WallType.COUPLED, wallTypeFor(true, true))
    }

    @Test
    fun `the sheet basis names the clause that fixes each class`() {
        assertTrue(WallType.ORDINARY.sheetBasis, WallType.ORDINARY.sheetBasis.contains("6-5"))
        assertTrue(WallType.ORDINARY.sheetBasis, WallType.ORDINARY.sheetBasis.contains("6-8-3-1"))
        assertTrue(WallType.SPECIAL.sheetBasis, WallType.SPECIAL.sheetBasis.contains("6-8-3"))
        assertTrue(WallType.COUPLED.sheetBasis, WallType.COUPLED.sheetBasis.contains("6-8-3-7"))
        assertTrue(WallType.SPECIAL.sheetBasis, WallType.SPECIAL.sheetBasis.contains("lateral earthquake-resisting system"))
        assertTrue(WallType.COUPLED.sheetBasis, WallType.COUPLED.sheetBasis.contains("coupling beams"))
    }

    @Test
    fun `the sheet basis never stands on the app's own name for the class`() {
        listOf(WallType.ORDINARY, WallType.SPECIAL, WallType.COUPLED).forEach { type ->
            assertFalse(type.name, type.sheetBasis.contains(type.displayName))
            assertFalse(type.name, type.sheetBasis.contains("Special Shear"))
            assertFalse(type.name, type.sheetBasis.contains("Coupled Shear"))
            assertFalse(type.name, type.sheetBasis.isBlank())
            assertFalse(type.name, type.sheetLabel.isBlank())
        }
    }
}
