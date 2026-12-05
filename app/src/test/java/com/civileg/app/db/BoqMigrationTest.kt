package com.civileg.app.db

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The migration proved by Room itself: a database at version 15 is opened at 17 with nothing but
 * [Migrations.MIGRATION_15_17] to carry it, and Room's own schema validation is the assertion. If
 * the SQL and the entities ever disagree, this fails here instead of throwing on a phone.
 *
 * It starts at 15 because that is where master sits: this branch adds the three BOQ tables and
 * nothing else, so the only route it owes is 15 to 17. Version 15's schema is committed beside
 * this test; 17's is written by this branch's own build, which is the build that runs the test.
 * A missing export fails the test and names the file, because a skip that reads as coverage is
 * worse than a failure.
 */
@Config(sdk = [34]) // CI runs Robolectric offline against the SDK 34 and 35 jars; the app targets 36
@RunWith(RobolectricTestRunner::class)
class BoqMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** The exported schema of one version, from the test assets or from the module's schema dir. */
    private fun schemaFile(version: Int): String =
        "${AppDatabase::class.java.canonicalName}/$version.json"

    private fun schemaIsExported(version: Int): Boolean {
        val fromAssets = runCatching { context.assets.open(schemaFile(version)).close() }.isSuccess
        if (fromAssets) return true
        return File("schemas", schemaFile(version)).exists()
    }

    @Test
    fun aVersion15DatabaseMigratesTo17AndRoomAcceptsIt() {
        assertTrue(
            "No exported schema for version 15. Expected " + schemaFile(15) +
                " in the test assets or in app/schemas. It is committed beside this test, exported " +
                "by a build that sat at version 15.",
            schemaIsExported(15)
        )
        val name = "boq-migration-15-17.db"
        helper.createDatabase(name, 15).close()

        val migrated = helper.runMigrationsAndValidate(name, 17, true, Migrations.MIGRATION_15_17)
        val tables = migrated.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name LIKE 'boq_%' ORDER BY name"
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        assertEquals(listOf("boq_imports", "boq_lines", "boq_projects"), tables)
        migrated.close()
    }
}
