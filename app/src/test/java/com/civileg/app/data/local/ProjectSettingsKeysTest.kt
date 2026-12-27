// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The migration and the store must name the same three keys.
 *
 * The engineer's name used to be written to the "project_settings" SharedPreferences file. When that file
 * stops being written, a one-time migration carries its three values into the DataStore. If a later rename
 * changed a DataStore key without changing the migration's key set, the migration would carry nothing and
 * somebody's typed name would vanish on update, silently and only for them. This test is the guard: the
 * migration's set is the set the store writes, and both are the names the old file used.
 *
 * It needs no Android runtime and no ordering: it compares names, not behaviour.
 */
class ProjectSettingsKeysTest {

    @Test
    fun theMigrationMigratesTheKeysTheStoreWrites() {
        assertEquals(
            setOf(PreferencesManager.PROJECT_NAME.name, PreferencesManager.ENGINEER_NAME.name, PreferencesManager.COMPANY_NAME.name),
            PreferencesManager.PROJECT_SETTINGS_KEYS
        )
    }

    @Test
    fun theKeysAreStillTheNamesTheOldSharedPreferencesFileUsed() {
        assertEquals(setOf("project_name", "engineer_name", "company_name"), PreferencesManager.PROJECT_SETTINGS_KEYS)
        assertEquals("project_settings", PreferencesManager.LEGACY_PROJECT_SETTINGS_FILE)
    }
}
