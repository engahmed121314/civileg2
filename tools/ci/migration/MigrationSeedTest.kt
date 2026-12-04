package com.civileg.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.Project
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.SettingsManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on the BASE build only (database version 14). Creates the app's real database file, saves one project and one
 * stair design through the app's own repository, and closes the database. The upgrade case then installs the new build
 * over this one and checks that the data survives the 14 to 15 migration.
 */
@RunWith(AndroidJUnit4::class)
class MigrationSeedTest {
    @Test fun seedVersion14() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, "civil_eg_database").build()
        try {
            assertEquals(14, db.openHelper.writableDatabase.version)
            val projectId = db.projectDao().insertProject(Project(name = "Upgrade seed project"))
            val result = CalculatorEngine(SettingsManager(context)).designStaircase(
                CalculatorEngine.StairType.SINGLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, 12,
                DesignCode.ECP, 1400.0, StairSupportCondition.SIMPLY_SUPPORTED)
            DesignRepository(db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
                db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao())
                .saveStairDesign(projectId, "ST-upgrade-seed", result)
        } finally { db.close() }
    }
}
