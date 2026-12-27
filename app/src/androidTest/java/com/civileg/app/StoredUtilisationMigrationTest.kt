// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
 * The version-18 shape is not typed out here. It is the built database with the two columns the migrations add removed
 * - 18 → 19 adds `oldRateStamp` to `boq_lines`, 19 → 20 adds `utilisationMeasured` to `designs`, and no other table
 * changed between 18 and 20 - so the DDL is read from the built database and those columns are taken out of it. That
 * keeps this test from becoming a second copy of the schema that drifts the first time an entity changes.
 *
 * **Every table either migration touches is put back, not just `designs`.** The first version of this test rolled back
 * `designs` alone and stamped the file 18, so `boq_lines` stayed at today's shape wearing an 18 label and the first
 * migration failed on `duplicate column name: oldRateStamp`. A file is at version 18 when its tables are, and the test
 * now says so out loud: after the rebuild it checks that no table in the file carries either added column, because an
 * ALTER with nothing to do would make a green run prove nothing.
 *
 * Tables are rebuilt rather than altered: `ALTER TABLE ... DROP COLUMN` needs SQLite 3.35 and therefore Android 12,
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

    /** A table's columns, name and declared type, in the order the table declares them. */
    private fun columnsOf(raw: SQLiteDatabase, table: String): List<Pair<String, String>> =
        raw.rawQuery("PRAGMA table_info(`$table`)", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(1) to (c.getString(2) ?: "")) }
        }

    /** The names of every table in the file that is not SQLite's or Room's own. */
    private fun userTables(raw: SQLiteDatabase): List<String> =
        raw.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT LIKE 'android_%' AND name NOT LIKE 'room_%'",
            null
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /**
     * Rebuilds [table] without [column], the way SQLite has to before 3.35: create the older shape under a temporary
     * name, copy the rows across, drop the table, rename the temporary one into its place, and recreate its indexes.
     *
     * The older shape is the table's own `CREATE` statement with the column's definition cut out of it, so it cannot
     * disagree with the schema Room built - the only thing this test decides is which column a migration added.
     */
    private fun dropColumnFrom(raw: SQLiteDatabase, table: String, column: String) {
        val createSql = raw.rawQuery(
            "SELECT sql FROM sqlite_master WHERE type='table' AND name='$table'", null
        ).use { c ->
            assertTrue("$table must exist in the built database", c.moveToFirst())
            c.getString(0)
        }
        val definition = Regex(",\\s*`" + Regex.escape(column) + "`\\s+[^,)]*")
        assertTrue(
            "$table does not carry $column, so this fixture cannot be older than the migration that adds it",
            definition.containsMatchIn(createSql)
        )
        val indexSqls = raw.rawQuery(
            "SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name='$table' AND sql IS NOT NULL", null
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

        val temp = "${table}_v18"
        raw.execSQL(createSql.replace(definition, "").replaceFirst("`$table`", "`$temp`"))
        val copyList = columnsOf(raw, temp).joinToString(", ") { "`" + it.first + "`" }
        assertTrue("$temp has no columns", copyList.isNotEmpty())
        raw.execSQL("INSERT INTO `$temp` ($copyList) SELECT $copyList FROM `$table`")
        raw.execSQL("DROP TABLE `$table`")
        raw.execSQL("ALTER TABLE `$temp` RENAME TO `$table`")
        indexSqls.forEach { raw.execSQL(it) }
    }

    @Test
    fun aRowSavedBeforeTheColumnSurvivesAndReadsAsLegacy() {
        // 1. This version builds the file at its current schema.
        builder().build().also { it.openHelper.writableDatabase }.close()

        val path = ctx.getDatabasePath(dbName).path
        val raw = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            // 2. Put every table the two migrations touch back to its version-18 shape.
            raw.execSQL("PRAGMA foreign_keys=OFF")
            dropColumnFrom(raw, "boq_lines", "oldRateStamp")
            dropColumnFrom(raw, "designs", "utilisationMeasured")

            // The file is at version 18 only if its tables are, so that is checked rather than assumed. If a column
            // the migrations add is still here, the ALTER that adds it has nothing to do, and a pass would prove
            // nothing about the migration this test is named after.
            val tables = userTables(raw)
            assertTrue("the built database has no tables", tables.isNotEmpty())
            assertTrue("boq_lines must exist: it is the table 18 -> 19 changes", "boq_lines" in tables)
            for (table in tables) {
                val columns = columnsOf(raw, table).map { it.first }
                assertTrue(
                    "$table still carries oldRateStamp: the file is not at version 18 and 18 -> 19 has no work to do",
                    "oldRateStamp" !in columns
                )
                assertTrue(
                    "$table still carries utilisationMeasured: the file is not at version 18 and 19 -> 20 has no " +
                        "work to do",
                    "utilisationMeasured" !in columns
                )
            }

            // 3. One design as a version-18 build would have left it, and the version stamp that says so. The column
            // list and the value list are derived from the same source: a typed pair is what let an earlier version of
            // this fixture name thirteen columns and supply twelve values.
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
            val designColumns = columnsOf(raw, "designs")
            val columnList = designColumns.joinToString(", ") { "`" + it.first + "`" }
            val valueList = designColumns.joinToString(", ") { (name, type) ->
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
