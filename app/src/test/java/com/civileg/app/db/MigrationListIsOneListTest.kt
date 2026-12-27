// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The list the app opens the database with is the list the tests prove, and it has no gap in it.
 *
 * This exists because both halves of it were false at once on master. `AppDatabase` declared version 19 and its
 * `getDatabase()` carried `MIGRATION_18_19`, while the Hilt module that actually builds the app's database stopped at
 * `MIGRATION_17_18`. Nothing failed: every test opened the database through `getDatabase()`, which is called from no
 * production code at all, so the broken list was the one users would have opened and the good list was the one CI
 * exercised. The first release built from that master would have thrown "A migration from 18 to 19 was required but
 * not found" on first database access for every install with saved data.
 *
 * It has since happened again, one level out: `BoqMigrationTest` built its own database and named three migrations of
 * its own, so it went red when the schema moved past the version its list stopped at. A guard that only reads the two
 * production builders would have passed that tree, and did. So the rule is now about every builder in the repository.
 *
 * Four checks, each of which would have caught one of them:
 *
 * - the DI builder passes `AppDatabase.MIGRATIONS` and holds no migration list of its own;
 * - `getDatabase()` passes the same array, so the path the tests take and the path the app takes are one path;
 * - the array has no gap: walking it from its first version reaches the version `@Database` declares;
 * - no `addMigrations(` call anywhere in the Kotlin tree names a `Migrations.MIGRATION_` symbol, so a fourth list
 *   cannot be written - not by a screen, not by a test, not by a migration test that wants three of them.
 *
 * A source check rather than a Room check on purpose: the defect was that a *list of literals* disagreed with another
 * list of literals, and no amount of opening a database through either one shows that the other exists.
 */
class MigrationListIsOneListTest {

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    private val database: String by lazy { source("db/AppDatabase.kt") }
    private val module: String by lazy { source("di/AppModule.kt") }

    /** The schema version the database declares. */
    private fun declaredVersion(): Int =
        Regex("""version\s*=\s*(\d+)""").find(database)?.groupValues?.get(1)?.toInt()
            ?: throw AssertionError("AppDatabase declares no schema version")

    /** The steps inside `val MIGRATIONS`, in the order the array lists them. */
    private fun migrationSteps(): List<Pair<Int, Int>> {
        val start = database.indexOf("val MIGRATIONS")
        assertTrue("AppDatabase has no MIGRATIONS array", start >= 0)
        val fromArray = database.substring(start)
        val end = fromArray.indexOf("fun getDatabase")
        val block = if (end > 0) fromArray.substring(0, end) else fromArray.take(2000)
        val steps = Regex("""MIGRATION_(\d+)_(\d+)""").findAll(block)
            .map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
            .toList()
        assertTrue("MIGRATIONS lists no migrations", steps.isNotEmpty())
        return steps
    }

    @Test
    fun `the app's database builder passes the one list and holds no list of its own`() {
        assertTrue(
            "AppModule no longer passes AppDatabase.MIGRATIONS: the app and the tests can drift apart again",
            module.contains(".addMigrations(*com.civileg.app.db.AppDatabase.MIGRATIONS)")
        )
        assertTrue(
            "AppModule lists migrations of its own: a second list is where the drift starts",
            !module.contains("Migrations.MIGRATION_")
        )
    }

    @Test
    fun `the other builder passes the same array`() {
        assertTrue(
            "getDatabase() no longer reads the shared array",
            database.contains(".addMigrations(*MIGRATIONS)")
        )
        assertTrue(
            "getDatabase() lists migrations of its own",
            !database.substring(database.indexOf("fun getDatabase")).contains("Migrations.MIGRATION_")
        )
    }

    @Test
    fun `the list has no gap between its first step and the declared version`() {
        val version = declaredVersion()
        val steps = migrationSteps()
        val byFrom = steps.toMap()
        var at = steps.minOf { it.first }
        val walked = mutableListOf<Int>()
        while (at < version) {
            val next = byFrom[at]
            assertTrue(
                "no migration covers $at -> ${at + 1}: a database at version $at cannot reach $version, and the app " +
                    "throws on open instead of upgrading",
                next != null
            )
            walked += at
            at = next!!
        }
        assertEquals(
            "the walk reached a version other than the one AppDatabase declares",
            version, at
        )
        assertEquals(
            "the list holds a step the chain never reaches: either it is a typo or the chain is broken above it",
            steps.map { it.first }.sorted(), walked.sorted()
        )
    }

    /**
     * The arguments of the `addMigrations(` call that starts at [callIndex], read to its matching bracket.
     *
     * A plain substring search for the literal is not enough: `AppDatabase.kt` legitimately names every migration in
     * its array and then passes the array by reference, so the check has to be per call site rather than per file.
     */
    private fun argumentsOf(text: String, callIndex: Int): String {
        val open = text.indexOf('(', callIndex)
        if (open < 0) return ""
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return text.substring(open + 1, i)
                }
            }
            i++
        }
        return text.substring(open + 1)
    }

    @Test
    fun `no builder anywhere names a migration literal`() {
        val roots = listOf(File("src"), File("app/src")).filter { it.isDirectory }
        assertTrue("no source root found from " + File(".").absolutePath, roots.isNotEmpty())
        val offenders = mutableListOf<String>()
        var callSites = 0
        roots.forEach { root ->
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    val text = file.readText()
                    var at = text.indexOf(".addMigrations(")
                    while (at >= 0) {
                        callSites++
                        val args = argumentsOf(text, at)
                        if (args.contains("Migrations.MIGRATION_")) {
                            offenders += file.path + ": " + args.replace(Regex("\\s+"), " ").trim()
                        }
                        at = text.indexOf(".addMigrations(", at + 1)
                    }
                }
        }
        assertTrue(
            "the scan found almost no addMigrations( calls, so it is not checking anything",
            callSites >= 2
        )
        assertTrue(
            "a builder names its own migrations instead of reading AppDatabase.MIGRATIONS: a second list is how the " +
                "app and the tests came to open the database through different routes, and how a migration test came " +
                "to fail on a version number instead of on the migration it tests. Offenders: " + offenders.joinToString(" | "),
            offenders.isEmpty()
        )
    }

    @Test
    fun `every migration the schema needs is named in the list`() {
        // The declared version is the end of the chain, and the array must end there too: a version bump without a
        // migration is the same crash one release later.
        assertEquals(
            "AppDatabase declares version ${declaredVersion()} but the list ends at ${migrationSteps().maxOf { it.second }}",
            declaredVersion(), migrationSteps().maxOf { it.second }
        )
    }
}
