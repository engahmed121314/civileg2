package com.civileg.app.domain

import com.civileg.app.domain.entities.SafetyCheckItem as BeamResultSafetyCheckItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * Two unrelated types are both called SafetyCheckItem and both reach a report's check table:
 *
 *  - com.civileg.app.domain.SafetyCheckItem (FlatSlabEntities.kt), the flat slab rows built by ECPFlatSlab;
 *  - com.civileg.app.domain.entities.SafetyCheckItem (core module, BeamDesignResult.kt), the beam and column rows
 *    built by BeamDesignEngine and ColumnDesignEngine.
 *
 * They are not twins and this test does not pretend they are: the flat slab row carries `passed` and `informational`,
 * the beam and column row carries `isSafe` and `codeRef`. What is pinned is each type's own field list, so a field
 * that lands on one of them cannot go unnoticed. The failure that motivated it: a limit-direction field was added to
 * the beam and column type, and the two flat slab view models that read it did not compile. Had those call sites been
 * written against the other type, the same edit would have compiled and printed bare limits on those pages.
 *
 * What it cannot say: which type a call site meant, or whether a field is read at all.
 */
class SafetyCheckItemParityTest {

    private fun instanceFieldNames(type: Class<*>): Set<String> =
        type.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .map { it.name }
            .toSet()

    private fun why(typeName: String, otherTypeName: String): String =
        "The declared fields of " + typeName + " are pinned here on purpose, so if this failed a field was added or " +
            "removed. Decide whether " + otherTypeName + " needs the same field: if it does, add it there in the same " +
            "change; if it does not, add the field to the expected set below with a comment saying why the two types " +
            "differ. Do not widen the expected set without that decision. A field that lands on one type and is read " +
            "on the other is the failure this test exists for."

    @Test
    fun `the flat slab SafetyCheckItem carries the fields the flat slab pages read`() {
        assertEquals(
            why("com.civileg.app.domain.SafetyCheckItem", "com.civileg.app.domain.entities.SafetyCheckItem"),
            setOf("name", "calculated", "limit", "unit", "passed", "informational"),
            instanceFieldNames(SafetyCheckItem::class.java)
        )
    }

    @Test
    fun `the beam and column SafetyCheckItem carries the fields the beam and column pages read`() {
        assertEquals(
            why("com.civileg.app.domain.entities.SafetyCheckItem", "com.civileg.app.domain.SafetyCheckItem"),
            setOf("name", "calculated", "limit", "unit", "isSafe", "codeRef"),
            instanceFieldNames(BeamResultSafetyCheckItem::class.java)
        )
    }
}
