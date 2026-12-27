// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The quantities page's tables, proved against Room itself rather than against a copy of what I
 * think Room generates.
 *
 * The migration is the part that fails quietly: a CREATE TABLE that does not match the entity
 * throws when the database is opened on a phone, not when the app is built. So the migration's own
 * SQL is run here, and its result is compared with the annotations on the entities - columns,
 * nullability, primary key, indices and foreign keys. If the two ever drift apart this test fails
 * instead of the page breaking on a device.
 */
@Config(sdk = [34]) // CI runs Robolectric offline against the SDK 34 and 35 jars; the app targets 36
@RunWith(RobolectricTestRunner::class)
class BoqRoomTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    // ── what the page stores ────────────────────────────────────────────────────────────────

    @Test
    fun aLineWithNoQuantityComesBackNullAndNeverAsZero() = runBlocking {
        val boqId = db.boqDao().insertProject(
            BoqProjectEntity(
                name = "estimate", country = "EGYPT", currency = "EGP",
                priceBasis = "نوفمبر 2026", createdAt = 1L, updatedAt = 1L
            )
        )
        db.boqDao().upsertLine(BoqLineEntity(boqId = boqId, itemId = "b002", quantity = null, updatedAt = 1L))

        val unmeasured = db.boqDao().line(boqId, "b002")
        assertNotNull(unmeasured)
        assertNull(unmeasured!!.quantity)

        // Zero is a different fact from "not measured", and the column keeps them apart.
        db.boqDao().upsertLine(BoqLineEntity(boqId = boqId, itemId = "b003", quantity = 0.0, updatedAt = 1L))
        assertEquals(0.0, db.boqDao().line(boqId, "b003")!!.quantity!!, 0.0)
    }

    @Test
    fun oneLinePerItemIsEnforcedByTheUniqueIndex() = runBlocking {
        val boqId = db.boqDao().insertProject(
            BoqProjectEntity(
                name = "estimate", country = "EGYPT", currency = "EGP",
                priceBasis = "نوفمبر 2026", createdAt = 1L, updatedAt = 1L
            )
        )
        db.boqDao().upsertLine(BoqLineEntity(boqId = boqId, itemId = "b002", quantity = 5.0, updatedAt = 1L))
        db.boqDao().upsertLine(BoqLineEntity(boqId = boqId, itemId = "b002", quantity = 7.0, updatedAt = 2L))

        val lines = db.boqDao().lines(boqId)
        assertEquals(1, lines.size)
        assertEquals(7.0, lines.single().quantity!!, 0.0)
    }

    @Test
    fun deletingAnEstimateTakesItsLinesWithIt() = runBlocking {
        val boqId = db.boqDao().insertProject(
            BoqProjectEntity(
                name = "estimate", country = "EGYPT", currency = "EGP",
                priceBasis = "نوفمبر 2026", createdAt = 1L, updatedAt = 1L
            )
        )
        db.boqDao().upsertLine(BoqLineEntity(boqId = boqId, itemId = "b002", quantity = 1.0, updatedAt = 1L))
        db.boqDao().deleteProject(boqId)
        assertEquals(0, db.boqDao().lines(boqId).size)
    }

    // ── the migration, against the entities ─────────────────────────────────────────────────

    @Test
    fun theMigrationCreatesExactlyWhatTheEntitiesDeclare() {
        val migrated = scratchDatabase()
        // The route the app walks to these tables. 15 to 17 creates them; 17 to 18 only alters
        // quality_records, a table this database does not carry; 18 to 19 adds the column the old
        // rate's four values live in. Every step that touches a BOQ table is run here, because a
        // migration that compiles and is never executed proves nothing.
        Migrations.MIGRATION_15_17.migrate(migrated)
        Migrations.MIGRATION_18_19.migrate(migrated)

        // The comparison is against the schema Room itself builds from the entities, not against a
        // reading of the annotations: column for column, type, nullability, primary key, default,
        // index and foreign key. Reading the annotations had to guess whether a String field was
        // nullable, and a guess there is how a missing column got past a green build.
        val room = db.openHelper.readableDatabase
        for (table in listOf("boq_projects", "boq_lines", "boq_imports")) {
            assertEquals(
                "$table: the migration does not create what the entities declare",
                describe(room, table),
                describe(migrated, table)
            )
        }
        migrated.close()
    }

    /** A table as SQLite holds it: its columns by name, its indices and its foreign keys. */
    private fun describe(sqlite: SupportSQLiteDatabase, table: String): String {
        val columns = sqlite.query("PRAGMA table_info($table)").use { cursor ->
            val nameAt = cursor.getColumnIndex("name")
            val typeAt = cursor.getColumnIndex("type")
            val notNullAt = cursor.getColumnIndex("notnull")
            val defaultAt = cursor.getColumnIndex("dflt_value")
            val pkAt = cursor.getColumnIndex("pk")
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        cursor.getString(nameAt) + " " + cursor.getString(typeAt) +
                            " notnull=" + cursor.getInt(notNullAt) +
                            " default=" + (if (cursor.isNull(defaultAt)) "-" else cursor.getString(defaultAt)) +
                            " pk=" + cursor.getInt(pkAt)
                    )
                }
            }.sorted()
        }
        // SQLite's own bookkeeping indices are not Room's, so only the named ones are compared.
        val indices = sqlite.query("PRAGMA index_list($table)").use { cursor ->
            val nameAt = cursor.getColumnIndex("name")
            val uniqueAt = cursor.getColumnIndex("unique")
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameAt)
                    if (name.startsWith("index_")) add(name + " unique=" + cursor.getInt(uniqueAt))
                }
            }.sorted()
        }
        val keys = foreignKeys(sqlite, table).map { it.first + "." + it.second }.sorted()
        return "columns=[" + columns.joinToString("; ") + "] indices=[" + indices.joinToString("; ") +
            "] keys=[" + keys.joinToString("; ") + "]"
    }

    private fun foreignKeys(sqlite: SupportSQLiteDatabase, table: String): List<Pair<String, String>> =
        sqlite.query("PRAGMA foreign_key_list($table)").use { cursor ->
            val tableAt = cursor.getColumnIndex("table")
            val onDeleteAt = cursor.getColumnIndex("on_delete")
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.getString(tableAt) to cursor.getString(onDeleteAt))
                }
            }
        }

    private fun scratchDatabase(): SupportSQLiteDatabase {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name("boq-migration-16-17.db")
            .callback(object : SupportSQLiteOpenHelper.Callback(16) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }
}
