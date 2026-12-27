// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a stored project code reads as, and what a save writes back.
 *
 * The fixture strings are synthetic: no shipped build is known to have written a project under a code
 * name this one does not know, which is exactly why the case has to be tested with one rather than
 * waited for in the field.
 */
class StoredDesignCodeTest {

    @Test
    fun everyKnownCodeReadsAsItself() {
        for (code in DesignCode.entries) {
            val resolution = StoredDesignCode.resolve(code.name)
            assertEquals(code, resolution.code)
            assertFalse("$code must not be reported as substituted", resolution.substituted)
            assertEquals(code.name, resolution.savedRaw)
        }
    }

    @Test
    fun aStoredCodeIsReadWhateverItsCase() {
        val resolution = StoredDesignCode.resolve("aci")
        assertEquals(DesignCode.ACI, resolution.code)
        assertFalse(resolution.substituted)
    }

    @Test
    fun anUnknownStoredCodeReadsAsEcpAndSaysSo() {
        // Synthetic: a string no version of this app writes today.
        val resolution = StoredDesignCode.resolve("ACI_2019_DRAFT")
        assertEquals(DesignCode.ECP, resolution.code)
        assertTrue("an unknown code must be reported as substituted", resolution.substituted)
        assertEquals("ACI_2019_DRAFT", resolution.savedRaw)
    }

    @Test
    fun aBlankStoredCodeReadsAsEcpAndSaysSo() {
        for (raw in listOf(null, "", "   ")) {
            val resolution = StoredDesignCode.resolve(raw)
            assertEquals(DesignCode.ECP, resolution.code)
            assertTrue("a blank code must be reported as substituted", resolution.substituted)
            assertEquals("", resolution.savedRaw)
        }
    }

    @Test
    fun aSaveKeepsACodeThisBuildCannotRead() {
        // The record is recoverable while the string survives; writing ECP over it is what makes it wrong.
        assertEquals("ACI_2019_DRAFT", StoredDesignCode.onSave("ACI_2019_DRAFT", DesignCode.SBC))
    }

    @Test
    fun aSaveWritesTheChosenCodeOverOneItCanRead() {
        assertEquals(DesignCode.SBC.name, StoredDesignCode.onSave("ACI", DesignCode.SBC))
        assertEquals(DesignCode.ACI.name, StoredDesignCode.onSave("  ecp ", DesignCode.ACI))
    }

    @Test
    fun aSaveOnArowWithNoStoredCodeWritesTheChosenOne() {
        assertEquals(DesignCode.SBC.name, StoredDesignCode.onSave(null, DesignCode.SBC))
        assertEquals(DesignCode.SBC.name, StoredDesignCode.onSave("", DesignCode.SBC))
    }

    @Test
    fun aSaveKeepsTheProjectsLocationAndClientName() {
        val stored = ProjectRecordSave.Stored(code = "ECP", location = "New Cairo", clientName = "Delta Contracting")
        val fields = ProjectRecordSave.fields(stored, DesignCode.ECP)
        assertEquals("New Cairo", fields.location)
        assertEquals("Delta Contracting", fields.clientName)
        assertEquals("ECP", fields.code)
    }

    @Test
    fun aSaveOnANewProjectWritesNoLocationOrClientName() {
        val fields = ProjectRecordSave.fields(null, DesignCode.ACI)
        assertEquals("", fields.location)
        assertEquals("", fields.clientName)
        assertEquals("ACI", fields.code)
    }

    @Test
    fun aSaveKeepsTheRowsStatusAndCreationTime() {
        // 2026-01-05T09:30:00Z, a project marked completed: a save must not make it active again.
        val createdAt = 1767605400000L
        val stored = ProjectRecordSave.Stored(
            code = "ECP", location = "Cairo", clientName = "Delta", status = "COMPLETED", createdAt = createdAt
        )
        val fields = ProjectRecordSave.fields(stored, DesignCode.ECP)
        assertEquals("COMPLETED", fields.status)
        assertEquals(createdAt, fields.createdAt)
    }

    @Test
    fun aNewRowHasNoStatusOrCreationTimeToKeep() {
        val fields = ProjectRecordSave.fields(null, DesignCode.ECP)
        assertEquals(null, fields.status)
        assertEquals(null, fields.createdAt)
    }

    @Test
    fun aSaveKeepsAnUnreadableCodeAlongsideTheStoredEntries() {
        val stored = ProjectRecordSave.Stored(code = "SBC_2024_X", location = "Alexandria", clientName = "Hassan")
        val fields = ProjectRecordSave.fields(stored, DesignCode.ECP)
        assertEquals("SBC_2024_X", fields.code)
        assertEquals("Alexandria", fields.location)
        assertEquals("Hassan", fields.clientName)
    }
}
