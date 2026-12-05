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
import java.lang.reflect.Modifier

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
        val sqlite = scratchDatabase()
        Migrations.MIGRATION_16_17.migrate(sqlite)

        assertTableMatches(sqlite, "boq_projects", BoqProjectEntity::class.java, listOf("index_boq_projects_projectId"))
        assertTableMatches(
            sqlite, "boq_lines", BoqLineEntity::class.java,
            listOf("index_boq_lines_boqId", "index_boq_lines_boqId_itemId")
        )
        assertTableMatches(sqlite, "boq_imports", BoqImportEntity::class.java, listOf("index_boq_imports_kind_basis"))

        // The foreign key that makes a line belong to an estimate, with the delete cascade the
        // page relies on.
        val lineFk = foreignKeys(sqlite, "boq_lines")
        assertEquals(1, lineFk.size)
        assertEquals("boq_projects", lineFk.single().first)
        assertEquals("CASCADE", lineFk.single().second)
        sqlite.close()
    }

    /**
     * Compares a table the migration created with the entity Room will open it as: every field is
     * a column, a primitive or non-null field is NOT NULL, a nullable one is nullable, id is the
     * primary key, and every index the entity declares exists under the name Room gives it.
     */
    private fun assertTableMatches(
        sqlite: SupportSQLiteDatabase,
        table: String,
        entity: Class<*>,
        expectedIndices: List<String>
    ) {
        val columns = sqlite.query("PRAGMA table_info($table)").use { cursor ->
            val nameAt = cursor.getColumnIndex("name")
            val notNullAt = cursor.getColumnIndex("notnull")
            val pkAt = cursor.getColumnIndex("pk")
            buildMap {
                while (cursor.moveToNext()) {
                    put(cursor.getString(nameAt), (cursor.getInt(notNullAt) == 0) to (cursor.getInt(pkAt) > 0))
                }
            }
        }

        val fields = entity.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .filter { it.name != "Companion" }

        for (field in fields) {
            val entry = columns[field.name]
            assertNotNull("$table is missing the column ${field.name}", entry)
            val nullable = !field.type.isPrimitive && field.type != String::class.java
            assertEquals("$table.${field.name} nullability", nullable, entry!!.first)
            assertEquals("$table.${field.name} primary key", field.name == "id", entry.second)
        }
        assertEquals("$table has a column the entity does not declare", fields.size, columns.size)

        // The names Room generates for the indices these entities declare. The migration must
        // create them under exactly these names, or Room refuses the file when it opens it.
        val indices = sqlite.query("PRAGMA index_list($table)").use { cursor ->
            val nameAt = cursor.getColumnIndex("name")
            buildMap {
                while (cursor.moveToNext()) put(cursor.getString(nameAt), true)
            }
        }
        for (expected in expectedIndices) {
            assertEquals("$table is missing the index $expected", true, indices.containsKey(expected))
        }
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
