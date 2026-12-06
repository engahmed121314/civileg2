package com.civileg.app.domain

import com.civileg.app.domain.entities.SafetyCheckItem as BeamResultSafetyCheckItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * Two types are named SafetyCheckItem: this package's (passed, informational) and the beam-result one in the core
 * module (isSafe, codeRef). Engines build both and both reach the report's check table, so a field added to one and
 * not the other is a field that does nothing on half the pages.
 *
 * That happened: the limit-direction field went onto this package's type only, the four engine call sites that build
 * the beam-result type did not compile, and the two view models that read the field off it had nothing to read. The
 * compile caught it; without the compile the same edit would have printed bare limits on two pages.
 *
 * What this cannot say: which type a call site meant, or whether the field is read on the right one. It says the two
 * declarations stay in step, which is the failure that happened.
 */
class SafetyCheckItemParityTest {

    @Test
    fun `the two SafetyCheckItem declarations carry the same fields`() {
        val here = instanceFields(SafetyCheckItem::class.java)
        val beam = instanceFields(BeamResultSafetyCheckItem::class.java)
        assertEquals("fields only on this package's SafetyCheckItem", emptySet<String>(), here - beam)
        assertEquals("fields only on the beam-result SafetyCheckItem", emptySet<String>(), beam - here)
    }

    /** The data-class properties. Static members are excluded so a generated Parcelable CREATOR does not count. */
    private fun instanceFields(type: Class<out Any>): Set<String> =
        type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
}
