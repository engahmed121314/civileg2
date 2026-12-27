// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The migration proved by Room itself: a database at version 15 is opened at the build's current
 * version with the migrations that carry it, and Room's own schema validation is the assertion. If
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

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** The exported schema of one version, read from the module's own schema directory. */
    private fun schema(version: Int): JSONObject {
        val file = File("schemas/" + AppDatabase::class.java.canonicalName + "/" + version + ".json")
        assertTrue(
            "No exported schema for version " + version + " at " + file.absolutePath +
                ". It is committed beside this test, exported by a build that sat at that version.",
            file.exists()
        )
        return JSONObject(file.readText())
    }

    /**
     * A database exactly as version 15 left it: every table, then Room's own bookkeeping rows, both
     * taken from the exported schema. It is built here rather than by MigrationTestHelper because
     * that helper reads the schema from the instrumentation's assets, which under Robolectric are
     * the app's assets and not the unit test's, so a schema committed for the test is invisible to it.
     */
    private fun createVersion15(name: String) {
        context.getDatabasePath(name).also { it.parentFile?.mkdirs(); it.delete() }
        val database = schema(15).getJSONObject("database")
        val db = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        try {
            val entities = database.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                // The exported createSql carries ${TABLE_NAME} where Room would put the table's own name,
                // so the placeholder is filled in here. Without it every statement creates the same
                // literal table and the database ends up with none of the real ones.
                val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName"))
                db.execSQL(createSql)
                // Room creates an entity's indices with their own statements, not inside createSql, so the
                // exported schema carries them only in the indices array. Without them the version 15 database
                // has no index on designs.projectId and Room's validation of the migrated result fails on it.
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        val index = indices.getJSONObject(j)
                        val names = index.getJSONArray("columnNames")
                        val columns = (0 until names.length()).joinToString(", ") { names.getString(it) }
                        val unique = if (index.optBoolean("unique", false)) "UNIQUE " else ""
                        db.execSQL(
                            "CREATE " + unique + "INDEX IF NOT EXISTS " + index.getString("name") +
                                " ON " + entity.getString("tableName") + " (" + columns + ")"
                        )
                    }
                }
            }
            val setup = database.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.version = 15
        } finally {
            db.close()
        }
    }

    @Test
    fun aVersion15DatabaseMigratesToTheCurrentVersionAndRoomAcceptsIt() {
        val name = "boq-migration-15-current.db"
        createVersion15(name)
        // Two rows as the version 15 build wrote them. The table could then say only passed or failed,
        // so the migration has to read the old column to fill the new one.
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            for (passed in listOf(1, 0)) {
                db.execSQL(
                    "INSERT INTO quality_records (projectId, category, elementId, designCode, passed, " +
                        "utilizationRatio, summary, dataJson, notes, createdAt, inspectorName, location, " +
                        "weatherConditions, complianceStandard, inspectionType, photoPathsJson) " +
                        "VALUES (0, 'concrete', '', 'ECP', " + passed + ", 0.0, '', '{}', '', 0, '', '', '', '', 'routine', '[]')"
                )
            }
        }
        // The app's own list, not a copy of it. This builder used to name three migrations and a version to match,
        // which meant it walked a route the app no longer walked and went red the day the schema moved past it -
        // a third list, held by a test, failing on a version number instead of on the migration it was testing.
        // A route Room cannot find is an exception here rather than a wipe on a phone.
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val tables = room.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name LIKE 'boq_%' ORDER BY name"
            ).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            assertEquals(listOf("boq_imports", "boq_lines", "boq_projects"), tables)
            // The line table gained the column the four values live in, and Room's own validation of
            // the migrated result is what says the SQL and the entity agree.
            val lineColumns = room.openHelper.readableDatabase.query("PRAGMA table_info(boq_lines)")
                .use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
                }
            assertTrue("boq_lines has no oldRateStamp column", lineColumns.contains("oldRateStamp"))
            // The migration's own promise: a row that passed comes back passed, a row that failed comes
            // back failed, and neither is left in the state the new column defaults to.
            val statuses = room.openHelper.readableDatabase.query(
                "SELECT passed, status FROM quality_records ORDER BY passed DESC"
            ).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getInt(0) to cursor.getString(1)) }
            }
            assertEquals(listOf(1 to "passed", 0 to "failed"), statuses)
        } finally {
            room.close()
        }
    }
}
