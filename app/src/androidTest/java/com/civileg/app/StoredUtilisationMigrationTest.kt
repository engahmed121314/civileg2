package com.civileg.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A design saved before the utilisation column existed survives the migration and reads as legacy.
 *
 * The proof is on a real file, opened by the production migration list: the database is built by this version, put back
 * to its version-18 shape, given a row, and then opened again so Room runs 18 → 19 → 20 over it. What is asserted is
 * what a reader of the row would see: the row is still there, its `codeUsed` and `createdAt` are intact, and the new
 * column is NULL rather than a default that calls the stored number measured.
 *
 * The version-18 shape is not typed out here. `designs` at 18 is the current table without `utilisationMeasured` -
 * 18 → 19 added a column to `boq_lines` and never touched `designs` - so the DDL is read from the built database and
 * the one column is removed from it. That keeps this test from becoming a second copy of the schema that drifts the
 * first time an entity changes.
 *
 * The table is rebuilt rather than altered: `ALTER TABLE ... DROP COLUMN` needs SQLite 3.35 and therefore Android 12,
 * and a migration test that skips on an older image is not proof. Create-copy-drop-rename is what SQLite does under
 * the hood and works on every API level this app ships to.
 *
 * Two ways this test would flake, both handled: it owns its database file (a private name, deleted before and after),
 * and it never touches the `AppDatabase` singleton, so it cannot inherit a warm instance from another test.
 */
class StoredUtilisationMigrationTest {

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** A private file, so this test never opens the app's own database. */
    private val dbName = "civil_eg_database_legacy_test"

    private fun builder() = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
        .addMigrations(*AppDatabase.MIGRATIONS)

    @Before
    fun fresh() {
        ctx.deleteDatabase(dbName)
    }

    @After
    fun done() {
        ctx.deleteDatabase(dbName)
    }

    @Test
    fun aRowSavedBeforeTheColumnSurvivesAndReadsAsLegacy() {
        // 1. This version builds the file at its current schema.
        builder().build().also { it.openHelper.writableDatabase }.close()

        val path = ctx.getDatabasePath(dbName).path
        val raw = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            val createSql = raw.rawQuery(
                "SELECT sql FROM sqlite_master WHERE type='table' AND name='designs'", null
            ).use { c ->
                assertTrue("designs must exist in the built database", c.moveToFirst())
                c.getString(0)
            }
            val v18Sql = createSql.replace(", `utilisationMeasured` INTEGER", "")
            assertNotEquals(
                "the current table must carry the column this test removes",
                createSql, v18Sql
            )
            val indexSql = raw.rawQuery(
                "SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name='designs' AND sql IS NOT NULL", null
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null }

            // 2. Rebuild designs as it was at version 18.
            raw.execSQL("PRAGMA foreign_keys=OFF")
            raw.execSQL(v18Sql.replaceFirst("`designs`", "`designs_v18`"))
            // The column list is read from the table that is there, not typed out here. A typed list is what made
            // this fixture name thirteen columns and supply twelve values - it failed its first run on a malformed
            // INSERT rather than on the migration - and a typed list would go wrong again the next time a column is
            // added to the table this test is about.
            val v18Columns = raw.rawQuery("PRAGMA table_info(designs_v18)", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(1) to (c.getString(2) ?: "")) }
            }
            assertTrue("designs_v18 must have columns", v18Columns.isNotEmpty())
            assertTrue(
                "the version-18 table must not carry the column this test is about",
                v18Columns.none { it.first == "utilisationMeasured" }
            )
            val columnList = v18Columns.joinToString(", ") { "`" + it.first + "`" }
            raw.execSQL("INSERT INTO designs_v18 ($columnList) SELECT $columnList FROM designs")
            raw.execSQL("DROP TABLE designs")
            raw.execSQL("ALTER TABLE designs_v18 RENAME TO designs")
            indexSql?.let { raw.execSQL(it) }

            // 3. One design as a version-18 build would have left it, and the version stamp that says so. Every
            // column the table has gets a value: the ones this test asserts are named, the rest take a default that
            // matches their declared type, so a column added later cannot shift the row or leave a value out.
            val legacy = mapOf(
                "id" to "1",
                "projectId" to "1",
                "type" to "'SLAB'",
                "name" to "'legacy slab'",
                "inputData" to "'{}'",
                "results" to "'{}'",
                "isSafe" to "1",
                "utilizationRatio" to "0.62",
                "codeUsed" to "'ECP'",
                "concreteVolume" to "0",
                "steelWeight" to "0",
                "totalCost" to "0",
                "createdAt" to "1700000000000"
            )
            val valueList = v18Columns.joinToString(", ") { (name, type) ->
                legacy[name] ?: when {
                    type.contains("INT", ignoreCase = true) -> "0"
                    type.contains("REAL", ignoreCase = true) ||
                        type.contains("DOUB", ignoreCase = true) ||
                        type.contains("NUM", ignoreCase = true) -> "0.0"
                    else -> "''"
                }
            }
            raw.execSQL("INSERT INTO designs ($columnList) VALUES ($valueList)")
            raw.execSQL("PRAGMA user_version = 18")
        } finally {
            raw.close()
        }

        // 4. Open it again: the production migration list runs 18 → 19 → 20 over the file.
        val db = builder().build()
        try {
            val row = runBlocking { db.designDao().getDesignsForProjectList(1) }
                .firstOrNull { it.name == "legacy slab" }
            assertTrue("the design saved at version 18 must still be there after the migration", row != null)
            assertEquals("ECP", row!!.codeUsed)
            assertEquals("the row's own date must survive", 1700000000000L, row.createdAt.time)
            assertEquals("the stored number must survive", 0.62, row.utilizationRatio, 1e-9)
            assertNull(
                "a row saved before the column existed must read as legacy, not as measured",
                row.utilisationMeasured
            )
        } finally {
            db.close()
        }
    }
}
