package com.civileg.app.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the precedence between [QualityRecord.status] and [QualityRecord.passed].
 *
 * `status` defaults from `passed`, which is what keeps every construction site that predates the
 * status column meaning exactly what it always meant. A caller that writes a verdict explicitly
 * wins over that default.
 *
 * The combination `passed = true` with `status = no_result` is therefore not something the type
 * can prevent: the explicit status wins and `passed` is left saying true. That is documented on
 * the entity, and this test exists so the next person who adds a construction site reads the rule
 * in a failing test rather than in a comment. Only the two backup-import paths in
 * QualityEngineerViewModel write a status explicitly, and both decide it from what the backup said.
 */
class QualityRecordStatusTest {

    @Test
    fun explicitStatusWinsOverTheDefaultDerivedFromPassed() {
        val record = QualityRecord(
            category = "CONCRETE",
            passed = true,
            status = QualityRecord.STATUS_NO_RESULT
        )
        assertEquals(
            "an explicitly written status must win over the default derived from passed",
            QualityRecord.STATUS_NO_RESULT,
            record.status
        )
        assertEquals(
            "writing a status must not silently rewrite passed: the two are kept in agreement by " +
                "the caller, not by the type",
            true,
            record.passed
        )
    }

    @Test
    fun constructionSitesThatPredateTheStatusColumnKeepTheirMeaning() {
        assertEquals(
            QualityRecord.STATUS_PASSED,
            QualityRecord(category = "CONCRETE", passed = true).status
        )
        assertEquals(
            QualityRecord.STATUS_FAILED,
            QualityRecord(category = "CONCRETE", passed = false).status
        )
    }

    @Test
    fun aRecordWithNoResultIsNeitherAPassNorAFailure() {
        val imported = QualityRecord(
            category = "CONCRETE",
            passed = false,
            status = QualityRecord.STATUS_NO_RESULT
        )
        assertEquals(QualityRecord.STATUS_NO_RESULT, imported.status)
        assertNotEquals(
            "an imported record with no verdict must not read as a failed check",
            QualityRecord.STATUS_FAILED,
            imported.status
        )
        assertEquals("three states, no more", 3, QualityRecord.ALL_STATUSES.size)
        assertTrue(QualityRecord.STATUS_NO_RESULT in QualityRecord.ALL_STATUSES)
        assertTrue(QualityRecord.STATUS_PASSED in QualityRecord.ALL_STATUSES)
        assertTrue(QualityRecord.STATUS_FAILED in QualityRecord.ALL_STATUSES)
    }
}
