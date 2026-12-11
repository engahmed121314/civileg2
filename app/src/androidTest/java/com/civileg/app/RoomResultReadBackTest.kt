package com.civileg.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.Project
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.SettingsManager
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The read-back contract of every result type the Master BBS deserializes.
 *
 * `MasterBbsViewModel` reads a saved row with `Gson().fromJson(design.results, X::class.java)`. Whether that object
 * survives depends on a Kotlin rule and on what the stored payload happens to contain:
 *
 *  - A class whose parameters are ALL defaulted gets a synthetic no-argument constructor, Gson uses it, and a field
 *    the payload does not carry comes back as its declared default.
 *  - A class with any required parameter has no such constructor. Gson then allocates the object uninitialised, so a
 *    field the payload does not carry comes back null (object types) or 0.0/false (primitives). The first `copy()`
 *    on such an object throws `NullPointerException: Parameter specified as non-null is null: method X.copy,
 *    parameter <first null one>`; a primitive does not throw at all, it silently becomes zero.
 *
 * A fresh save round-trips cleanly for every one of these types, so a save-and-reopen test on a new row proves
 * nothing about the hazard. Each test below therefore does two things: it checks the fresh round trip as a
 * regression guard, and it feeds a payload with one required field removed, which is what an older row on disk
 * looks like, then calls `copy()` on the reopened object.
 *
 * The assertion messages say what a throw (or a silent zero) means in the app, because the same NPE reads as a
 * reinforcement problem in a log and the same zero reads as a real quantity on a schedule.
 */
@RunWith(AndroidJUnit4::class)
class RoomResultReadBackTest {

    private lateinit var db: AppDatabase
    private lateinit var dbName: String
    private val gson = Gson()

    @Before
    fun open() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        dbName = "readback-${System.nanoTime()}.db"
        ctx.deleteDatabase(dbName)
        db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName).build()
    }

    @After
    fun close() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        db.close()
        ctx.deleteDatabase(dbName)
    }

    private fun repository(): DesignRepository = DesignRepository(
        db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
        db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao()
    )

    private fun engine() = CalculatorEngine(SettingsManager(InstrumentationRegistry.getInstrumentation().targetContext))

    /** The stored payload with one field removed: what a row written before that field existed looks like. */
    private fun payloadWithout(json: String, field: String): String =
        JsonParser.parseString(json).asJsonObject.apply { remove(field) }.toString()

    /**
     * Close and reopen the database file, then hand back the single saved row for [projectId].
     *
     * Suspended because `DesignDao.getDesignsForProjectList` is: every call site of this helper is inside a
     * `runBlocking` test body, so the suspend boundary stops here.
     */
    private suspend fun reopenAndRead(projectId: Long): String {
        db.close()
        db = Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java, dbName
        ).build()
        return db.designDao().getDesignsForProjectList(projectId).single().results
    }

    // ── FootingResult: no no-arg constructor, and both failure shapes live on it ──────────────────────────────

    @Test
    fun footing_roundTripIsClean_andALegacyRowWithoutTheBottomSteelCannotBeCopied() = runBlocking {
        val projectId = db.projectDao().insertProject(Project(name = "footing read-back"))
        val result = engine().calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 800.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 400.0, colT = 400.0, code = DesignCode.ECP, ps = 600.0
        )
        repository().saveFootingDesign(projectId, "F1", result, 25.0, 360.0)

        // 1. Fresh row: the regression guard. This passes today and would pass for every persisted type.
        val fresh = gson.fromJson(reopenAndRead(projectId), CalculatorEngine.FootingResult::class.java)
        assertEquals(result.width, fresh.width, 1e-9)
        assertEquals(result.length, fresh.length, 1e-9)
        assertEquals(result.reinforcementBottom.barString, fresh.reinforcementBottom.barString)
        fresh.copy()

        // 2. A row from before the bottom-steel group existed: the object field comes back null and copy() throws.
        val legacyJson = payloadWithout(gson.toJson(result), "reinforcementBottom")
        val legacy = gson.fromJson(legacyJson, CalculatorEngine.FootingResult::class.java)
        assertNull("the removed field must come back null, or this is not reproducing a legacy row", legacy.reinforcementBottom)
        val copyFailure = runCatching { legacy.copy() }.exceptionOrNull()
        assertNotNull(
            "copy() on a footing row without reinforcementBottom must throw. If it succeeds, the type gained a " +
                "no-arg constructor or the payload still carried the field, and the hazard has moved rather than " +
                "gone. In the app this throw lands inside MasterBbsViewModel's per-design catch, so the member's " +
                "bars disappear from the schedule with no message.",
            copyFailure
        )
        assertTrue(
            "the throw must name the missing field, because that name is the only clue an engineer gets: " +
                "${copyFailure?.message}",
            copyFailure is NullPointerException && copyFailure.message.orEmpty().contains("reinforcementBottom")
        )

        // 3. A row from before a required PRIMITIVE existed: no throw, and the number becomes a real-looking zero.
        val legacyWidth = gson.fromJson(
            payloadWithout(gson.toJson(result), "width"), CalculatorEngine.FootingResult::class.java
        )
        assertEquals(
            "a required primitive missing from the row comes back 0.0, not an error. Nothing throws, so a schedule " +
                "built from this object would print a footing 0 mm wide unless a caller checks it.",
            0.0, legacyWidth.width, 0.0
        )
        legacyWidth.copy()
    }

    // ── ColumnResult: every parameter defaulted, so the no-arg constructor exists ─────────────────────────────

    @Test
    fun column_legacyRowWithoutAFieldKeepsItsDeclaredDefault() = runBlocking {
        val projectId = db.projectDao().insertProject(Project(name = "column read-back"))
        val result = engine().designColumn(
            width = 400.0, depth = 400.0, pu = 1500.0, fcu = 30.0, fy = 400.0, code = DesignCode.ECP
        )
        repository().saveColumnDesign(projectId, "C1", result, 30.0, 400.0)

        val fresh = gson.fromJson(reopenAndRead(projectId), CalculatorEngine.ColumnResult::class.java)
        assertEquals(result.pu, fresh.pu, 1e-9)
        assertEquals(result.width, fresh.width, 1e-9)
        fresh.copy()

        // The field is an enum whose declared default is ECP: a class with the synthetic constructor restores that
        // default, and a class without one would leave null here. A numeric field would not tell the two apart,
        // because its default and an uninitialised value are both 0.0.
        val legacy = gson.fromJson(
            payloadWithout(gson.toJson(result), "code"), CalculatorEngine.ColumnResult::class.java
        )
        assertEquals(
            "this type has the synthetic no-arg constructor, so a field the row does not carry must come back as its " +
                "declared default (ECP). A null here means the constructor is gone and the type has joined the class " +
                "that allocates uninitialised, where the same row would reach the BBS with a null code.",
            DesignCode.ECP, legacy.code
        )
        legacy.copy()
    }

    // ── BeamResult: same shape as the column ─────────────────────────────────────────────────────────────────

    @Test
    fun beam_legacyRowWithoutAFieldKeepsItsDeclaredDefault() = runBlocking {
        val projectId = db.projectDao().insertProject(Project(name = "beam read-back"))
        val result = engine().designBeam(
            width = 250.0, height = 500.0, span = 5.0, fcu = 25.0, fy = 360.0,
            deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        repository().saveBeamDesign(projectId, "B1", result, 5.0, 25.0, 360.0)

        val fresh = gson.fromJson(reopenAndRead(projectId), CalculatorEngine.BeamResult::class.java)
        assertEquals(result.width, fresh.width, 1e-9)
        assertEquals(result.depth, fresh.depth, 1e-9)
        assertEquals(result.reinforcementBottom.barString, fresh.reinforcementBottom.barString)
        fresh.copy()

        // Same discriminator as the column: an enum default (ECP) distinguishes "restored" from "uninitialised null".
        val legacy = gson.fromJson(
            payloadWithout(gson.toJson(result), "code"), CalculatorEngine.BeamResult::class.java
        )
        assertEquals(
            "a beam row without the field must fall back to the declared default (ECP). A null here means this type " +
                "lost its no-arg constructor, and every older beam row would then reach the BBS with a null code.",
            DesignCode.ECP, legacy.code
        )
        legacy.copy()
    }

    // ── StairResult: no no-arg constructor, required object fields ───────────────────────────────────────────

    @Test
    fun stair_roundTripIsClean_andALegacyRowWithoutTheMainSteelCannotBeCopied() = runBlocking {
        val projectId = db.projectDao().insertProject(Project(name = "stair read-back"))
        val result = engine().designStaircase(
            CalculatorEngine.StairType.SINGLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, 12,
            DesignCode.ECP, 1400.0, com.civileg.app.domain.calculations.base.StairSupportCondition.SIMPLY_SUPPORTED
        )
        repository().saveStairDesign(projectId, "ST1", result)

        val fresh = gson.fromJson(reopenAndRead(projectId), CalculatorEngine.StairResult::class.java)
        assertEquals(result.stairWidthMm, fresh.stairWidthMm, 0.0)
        assertEquals(result.thickness, fresh.thickness, 1e-9)
        assertEquals(result.reinforcement.barString, fresh.reinforcement.barString)
        fresh.copy()

        val legacy = gson.fromJson(
            payloadWithout(gson.toJson(result), "reinforcement"), CalculatorEngine.StairResult::class.java
        )
        assertNull("the removed field must come back null on a type with required parameters", legacy.reinforcement)
        val copyFailure = runCatching { legacy.copy() }.exceptionOrNull()
        assertNotNull(
            "copy() on a stair row without its main reinforcement must throw: this type has required parameters, so " +
                "there is no no-arg constructor for Gson to use. If this passes, that changed.",
            copyFailure
        )
        assertTrue(
            "the throw must name the missing field: ${copyFailure?.message}",
            copyFailure is NullPointerException && copyFailure.message.orEmpty().contains("reinforcement")
        )
    }
}
