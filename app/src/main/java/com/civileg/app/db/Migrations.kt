// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.civileg.app.domain.entities.DesignCode

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room Database Migrations
 * Every schema change MUST have a corresponding migration to preserve user data.
 * To add a new migration: increment version in AppDatabase, add Migration_X_Y here,
 * and add .addMigrations(MIGRATION_X_Y) in both AppDatabase companion and AppModule.
 */
object Migrations {

    /**
     * Placeholder migration from version 6 to 7.
     * This establishes the migration pattern. When the schema actually changes,
     * replace this with real ALTER TABLE statements.
     * 
     * Example for adding a column:
     *   database.execSQL("ALTER TABLE Beam ADD COLUMN newColumn REAL NOT NULL DEFAULT 0.0")
     * 
     * Example for creating a new table:
     *   database.execSQL("""
     *       CREATE TABLE IF NOT EXISTS NewEntity (
     *           id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
     *           name TEXT
     *       )
     *   """)
     */
    val MIGRATION_6_7: Migration = object : Migration(6, 7) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // No schema changes between v6 and v7 — no-op migration
        }
    }

    /**
     * Migration from version 7 to 8.
     * Adds projectId indexes to all child entity tables for O(log n) lookups.
     * Also adds designId index on site_inspections.
     */
    val MIGRATION_7_8: Migration = object : Migration(7, 8) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Add projectId indexes for all child tables
            val tablesWithProjectId = listOf(
                "designs", "footings", "columns_table", "slabs", "beams",
                "stairs", "retaining_walls", "tanks", "materials", "pour_logs", "site_inspections"
            )
            for (table in tablesWithProjectId) {
                database.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_projectId ON $table(projectId)")
            }
            // Add designId index on site_inspections
            database.execSQL("CREATE INDEX IF NOT EXISTS index_site_inspections_designId ON site_inspections(designId)")
        }
    }

    /**
     * Migration from version 8 to 9.
     * Adds ForeignKey constraints (CASCADE delete from Project, SET NULL on Design).
     * Since SQLite ALTER TABLE doesn't support adding FK constraints to existing tables,
     * we must recreate each table with FK, copy data, then swap.
     * Also makes site_inspections.designId nullable to support SET NULL.
     */
    val MIGRATION_8_9: Migration = object : Migration(8, 9) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Enable foreign key enforcement
            database.execSQL("PRAGMA foreign_keys = OFF")

            // ── designs ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS designs_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    type TEXT NOT NULL,
                    name TEXT NOT NULL,
                    inputData TEXT NOT NULL,
                    results TEXT NOT NULL,
                    isSafe INTEGER NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    codeUsed TEXT NOT NULL,
                    concreteVolume REAL NOT NULL DEFAULT 0.0,
                    steelWeight REAL NOT NULL DEFAULT 0.0,
                    totalCost REAL NOT NULL DEFAULT 0.0,
                    createdAt INTEGER,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO designs_new SELECT * FROM designs")
            database.execSQL("DROP TABLE designs")
            database.execSQL("ALTER TABLE designs_new RENAME TO designs")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_designs_projectId ON designs(projectId)")

            // ── footings ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS footings_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    type TEXT NOT NULL, load REAL NOT NULL, soilPressure REAL NOT NULL,
                    fcu REAL NOT NULL, fy REAL NOT NULL, colWidth REAL NOT NULL, colDepth REAL NOT NULL,
                    width REAL NOT NULL, length REAL NOT NULL, thickness REAL NOT NULL,
                    reinforcementBottom TEXT NOT NULL, reinforcementTop TEXT,
                    concreteVolume REAL NOT NULL, steelWeight REAL NOT NULL, cost REAL NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO footings_new SELECT * FROM footings")
            database.execSQL("DROP TABLE footings")
            database.execSQL("ALTER TABLE footings_new RENAME TO footings")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_footings_projectId ON footings(projectId)")

            // ── columns_table ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS columns_table_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    load REAL NOT NULL, fcu REAL NOT NULL, fy REAL NOT NULL,
                    width REAL NOT NULL, depth REAL NOT NULL,
                    reinforcement TEXT NOT NULL, ties TEXT NOT NULL,
                    concreteVolume REAL NOT NULL, steelWeight REAL NOT NULL, cost REAL NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO columns_table_new SELECT * FROM columns_table")
            database.execSQL("DROP TABLE columns_table")
            database.execSQL("ALTER TABLE columns_table_new RENAME TO columns_table")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_columns_table_projectId ON columns_table(projectId)")

            // ── slabs ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS slabs_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    type TEXT NOT NULL, spanX REAL NOT NULL, spanY REAL NOT NULL,
                    thickness REAL NOT NULL, load REAL NOT NULL, fcu REAL NOT NULL, fy REAL NOT NULL,
                    reinforcement TEXT NOT NULL,
                    concreteVolume REAL NOT NULL, steelWeight REAL NOT NULL, cost REAL NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO slabs_new SELECT * FROM slabs")
            database.execSQL("DROP TABLE slabs")
            database.execSQL("ALTER TABLE slabs_new RENAME TO slabs")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_slabs_projectId ON slabs(projectId)")

            // ── beams ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS beams_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    span REAL NOT NULL, load REAL NOT NULL, fcu REAL NOT NULL, fy REAL NOT NULL,
                    width REAL NOT NULL, depth REAL NOT NULL,
                    reinforcement TEXT NOT NULL, stirrups TEXT NOT NULL,
                    concreteVolume REAL NOT NULL, steelWeight REAL NOT NULL, cost REAL NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO beams_new SELECT * FROM beams")
            database.execSQL("DROP TABLE beams")
            database.execSQL("ALTER TABLE beams_new RENAME TO beams")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_beams_projectId ON beams(projectId)")

            // ── stairs ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS stairs_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    thickness REAL NOT NULL, load REAL NOT NULL, fcu REAL NOT NULL, fy REAL NOT NULL,
                    reinforcement TEXT NOT NULL,
                    concreteVolume REAL NOT NULL, steelWeight REAL NOT NULL, cost REAL NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO stairs_new SELECT * FROM stairs")
            database.execSQL("DROP TABLE stairs")
            database.execSQL("ALTER TABLE stairs_new RENAME TO stairs")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_stairs_projectId ON stairs(projectId)")

            // ── retaining_walls ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS retaining_walls_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    height REAL NOT NULL, stemThickness REAL NOT NULL, baseWidth REAL NOT NULL,
                    baseThickness REAL NOT NULL, reinforcement TEXT NOT NULL,
                    concreteVolume REAL NOT NULL, steelWeight REAL NOT NULL, cost REAL NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO retaining_walls_new SELECT * FROM retaining_walls")
            database.execSQL("DROP TABLE retaining_walls")
            database.execSQL("ALTER TABLE retaining_walls_new RENAME TO retaining_walls")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_retaining_walls_projectId ON retaining_walls(projectId)")

            // ── tanks ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS tanks_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    length REAL NOT NULL, width REAL NOT NULL, height REAL NOT NULL,
                    wallThickness REAL NOT NULL, baseThickness REAL NOT NULL,
                    reinforcement TEXT NOT NULL,
                    concreteVolume REAL NOT NULL, steelWeight REAL NOT NULL, cost REAL NOT NULL,
                    utilizationRatio REAL NOT NULL DEFAULT 0.0,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO tanks_new SELECT * FROM tanks")
            database.execSQL("DROP TABLE tanks")
            database.execSQL("ALTER TABLE tanks_new RENAME TO tanks")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_tanks_projectId ON tanks(projectId)")

            // ── materials ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS materials_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    name TEXT NOT NULL, unit TEXT NOT NULL, quantity REAL NOT NULL,
                    unitPrice REAL NOT NULL, totalPrice REAL NOT NULL,
                    category TEXT NOT NULL, createdAt INTEGER,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO materials_new SELECT * FROM materials")
            database.execSQL("DROP TABLE materials")
            database.execSQL("ALTER TABLE materials_new RENAME TO materials")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_materials_projectId ON materials(projectId)")

            // ── pour_logs ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS pour_logs_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    elementId TEXT NOT NULL, date INTEGER, volumeM3 REAL NOT NULL,
                    slumpMm REAL NOT NULL, truckId TEXT NOT NULL, sampleId TEXT NOT NULL,
                    strength7Days REAL NOT NULL DEFAULT 0.0, strength28Days REAL NOT NULL DEFAULT 0.0,
                    status TEXT NOT NULL,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE
                )
            """)
            database.execSQL("INSERT INTO pour_logs_new SELECT * FROM pour_logs")
            database.execSQL("DROP TABLE pour_logs")
            database.execSQL("ALTER TABLE pour_logs_new RENAME TO pour_logs")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_pour_logs_projectId ON pour_logs(projectId)")

            // ── site_inspections (designId now nullable for SET NULL FK) ──
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS site_inspections_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    designId INTEGER,
                    inspectorName TEXT NOT NULL, date INTEGER,
                    formworkSafe INTEGER NOT NULL DEFAULT 0, rebarMatchesDesign INTEGER NOT NULL DEFAULT 0,
                    coverAdequate INTEGER NOT NULL DEFAULT 0, cleanlinessPassed INTEGER NOT NULL DEFAULT 0,
                    comments TEXT NOT NULL,
                    FOREIGN KEY (projectId) REFERENCES projects(id) ON DELETE CASCADE,
                    FOREIGN KEY (designId) REFERENCES designs(id) ON DELETE SET NULL
                )
            """)
            database.execSQL("INSERT INTO site_inspections_new SELECT * FROM site_inspections")
            database.execSQL("DROP TABLE site_inspections")
            database.execSQL("ALTER TABLE site_inspections_new RENAME TO site_inspections")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_site_inspections_projectId ON site_inspections(projectId)")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_site_inspections_designId ON site_inspections(designId)")

            // Re-enable foreign key enforcement
            database.execSQL("PRAGMA foreign_keys = ON")
        }
    }

    /**
     * Migration from version 9 to 10.
     * Adds the `quality_records` table used by the Quality Engineer module.
     */
    val MIGRATION_9_10: Migration = object : Migration(9, 10) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS quality_records (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId INTEGER NOT NULL,
                    category TEXT NOT NULL,
                    elementId TEXT NOT NULL,
                    designCode TEXT NOT NULL,
                    passed INTEGER NOT NULL,
                    utilizationRatio REAL NOT NULL,
                    summary TEXT NOT NULL,
                    dataJson TEXT NOT NULL,
                    notes TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
            """)
            database.execSQL("CREATE INDEX IF NOT EXISTS index_quality_records_category ON quality_records(category)")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_quality_records_createdAt ON quality_records(createdAt)")
        }
    }

    /**
     * Migration from version 10 to 11.
     * Adds extended fields to quality_records for professional use.
     */
    val MIGRATION_10_11: Migration = object : Migration(10, 11) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE quality_records ADD COLUMN inspectorName TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE quality_records ADD COLUMN location TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE quality_records ADD COLUMN weatherConditions TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE quality_records ADD COLUMN complianceStandard TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE quality_records ADD COLUMN inspectionType TEXT NOT NULL DEFAULT 'routine'")
            database.execSQL("ALTER TABLE quality_records ADD COLUMN photoPathsJson TEXT NOT NULL DEFAULT '[]'")
        }
    }

    /**
     * Migration from version 11 to 12.
     * Adds the ITP (inspection_test_plans) and NCR (non_conformities) tables.
     */
    val MIGRATION_11_12: Migration = object : Migration(11, 12) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS inspection_test_plans (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "projectId INTEGER NOT NULL, " +
                    "discipline TEXT NOT NULL, " +
                    "activity TEXT NOT NULL, " +
                    "inspectionItem TEXT NOT NULL, " +
                    "referenceCode TEXT NOT NULL, " +
                    "acceptanceCriteria TEXT NOT NULL, " +
                    "frequency TEXT NOT NULL, " +
                    "responsibleParty TEXT NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "resultValue TEXT NOT NULL, " +
                    "checkedBy TEXT NOT NULL, " +
                    "witness TEXT NOT NULL, " +
                    "inspectionDate INTEGER NOT NULL, " +
                    "remarks TEXT NOT NULL, " +
                    "createdAt INTEGER NOT NULL" +
                    ")"
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS index_inspection_test_plans_discipline ON inspection_test_plans(discipline)")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_inspection_test_plans_status ON inspection_test_plans(status)")

            database.execSQL(
                "CREATE TABLE IF NOT EXISTS non_conformities (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "projectId INTEGER NOT NULL, " +
                    "ncrNumber TEXT NOT NULL, " +
                    "discipline TEXT NOT NULL, " +
                    "elementId TEXT NOT NULL, " +
                    "description TEXT NOT NULL, " +
                    "referenceCode TEXT NOT NULL, " +
                    "severity TEXT NOT NULL, " +
                    "rootCause TEXT NOT NULL, " +
                    "correctiveAction TEXT NOT NULL, " +
                    "preventiveAction TEXT NOT NULL, " +
                    "responsibleParty TEXT NOT NULL, " +
                    "targetDate INTEGER NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "closedBy TEXT NOT NULL, " +
                    "closedDate INTEGER NOT NULL, " +
                    "createdAt INTEGER NOT NULL" +
                    ")"
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS index_non_conformities_severity ON non_conformities(severity)")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_non_conformities_status ON non_conformities(status)")
            database.execSQL("CREATE INDEX IF NOT EXISTS index_non_conformities_discipline ON non_conformities(discipline)")
        }
    }

    /**
     * Migration from version 12 to 13.
     * Adds saved building layouts without replacing existing project data.
     */
    val MIGRATION_12_13: Migration = object : Migration(12, 13) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS building_layouts (" +
                    "id TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "structureType TEXT NOT NULL, " +
                    "plotWidth REAL NOT NULL, " +
                    "plotLength REAL NOT NULL, " +
                    "gridSpacing REAL NOT NULL, " +
                    "jsonModelData TEXT NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, " +
                    "PRIMARY KEY(id)" +
                    ")"
            )
        }
    }

    /**
     * Migration from version 13 to 14.
     * Adds the exports table for saved export logs.
     */
    val MIGRATION_13_14: Migration = object : Migration(13, 14) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS exports (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "projectId INTEGER NOT NULL, " +
                    "elementType TEXT NOT NULL, " +
                    "designCode TEXT NOT NULL, " +
                    "exportType TEXT NOT NULL, " +
                    "filePath TEXT NOT NULL, " +
                    "fileSizeBytes INTEGER NOT NULL DEFAULT 0, " +
                    "createdAt INTEGER NOT NULL, " +
                    "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                    ")"
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS index_exports_projectId ON exports(projectId)")
        }
    }

    /**
     * Migration from version 14 to 15.
     * Adds the project_sites table (land model and earthworks per project) and the 2D plan tables
     * (plan_2d and plan_2d_elements). One version step for all three: two patches must not each declare
     * their own 14 to 15.
     */
    val MIGRATION_14_15: Migration = object : Migration(14, 15) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS project_sites (" +
                    "projectId INTEGER NOT NULL, " +
                    "landSource TEXT NOT NULL, " +
                    "landJson TEXT NOT NULL, " +
                    "earthworksInputJson TEXT NOT NULL, " +
                    "earthworksResultJson TEXT NOT NULL, " +
                    "projectType TEXT NOT NULL, " +
                    "geometryJson TEXT NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, " +
                    "PRIMARY KEY(projectId), " +
                    "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                    ")"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS plan_2d (" +
                    "projectId INTEGER NOT NULL, " +
                    "gridXSpansJson TEXT NOT NULL, " +
                    "gridYSpansJson TEXT NOT NULL, " +
                    "typesJson TEXT NOT NULL, " +
                    "nextElementId INTEGER NOT NULL, " +
                    "columnMarkHighWater INTEGER NOT NULL, " +
                    "footingMarkHighWater INTEGER NOT NULL, " +
                    "schemaVersion INTEGER NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, " +
                    "PRIMARY KEY(projectId), " +
                    "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                    ")"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS plan_2d_elements (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "projectId INTEGER NOT NULL, " +
                    "elementId INTEGER NOT NULL, " +
                    "kind TEXT NOT NULL, " +
                    "typeId TEXT NOT NULL, " +
                    "gridI INTEGER NOT NULL, " +
                    "gridJ INTEGER NOT NULL, " +
                    "markNumber INTEGER NOT NULL, " +
                    "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                    ")"
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS index_plan_2d_elements_projectId ON plan_2d_elements(projectId)")
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_plan_2d_elements_projectId_kind_markNumber ON plan_2d_elements(projectId, kind, markNumber)")
        }
    }

    /**
     * The quantities page's own tables. Nothing here carries a rate: the price table is imported,
     * the catalogue ships in code, and a line stores only what the user measured and picked.
     *
     * One step from 15 to 17, not two. Master sits at 15 and this branch adds these three tables and
     * nothing else, so there is no 15-to-16 change to describe: a 16-to-17 migration on its own left
     * a database at 15 with no route to 17 at all, which is what the migration test caught.
     */
    val MIGRATION_15_17: Migration = object : Migration(15, 17) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS boq_projects (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "projectId INTEGER, " +
                    "name TEXT NOT NULL, " +
                    "country TEXT NOT NULL, " +
                    "currency TEXT NOT NULL, " +
                    "priceBasis TEXT NOT NULL, " +
                    "createdAt INTEGER NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, " +
                    "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                    ")"
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS index_boq_projects_projectId ON boq_projects(projectId)")

            database.execSQL(
                "CREATE TABLE IF NOT EXISTS boq_lines (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "boqId INTEGER NOT NULL, " +
                    "itemId TEXT NOT NULL, " +
                    "quantity REAL, " +
                    "choice TEXT NOT NULL, " +
                    "directRowNo INTEGER, " +
                    "oldRate REAL, " +
                    "parametersJson TEXT NOT NULL, " +
                    "note TEXT NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, " +
                    "FOREIGN KEY(boqId) REFERENCES boq_projects(id) ON DELETE CASCADE" +
                    ")"
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS index_boq_lines_boqId ON boq_lines(boqId)")
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_boq_lines_boqId_itemId ON boq_lines(boqId, itemId)")

            database.execSQL(
                "CREATE TABLE IF NOT EXISTS boq_imports (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "kind TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "basis TEXT NOT NULL, " +
                    "importedAt INTEGER NOT NULL, " +
                    "payload TEXT NOT NULL" +
                    ")"
            )
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_boq_imports_kind_basis ON boq_imports(kind, basis)")
        }
    }

    /**
     * 17 -> 18: `quality_records` gains a `status` column.
     *
     * Before this, the table could only say passed or failed, so a record imported without a
     * result was stored as a failure. Existing rows keep the meaning they already have:
     * `passed = 1` becomes 'passed' and `passed = 0` becomes 'failed'. No existing row is
     * turned into 'no_result', because every one of them was written by a check that ran.
     */
    val MIGRATION_17_18: Migration = object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE quality_records ADD COLUMN status TEXT NOT NULL DEFAULT 'no_result'")
            db.execSQL("UPDATE quality_records SET status = CASE WHEN passed = 1 THEN 'passed' ELSE 'failed' END")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_quality_records_status ON quality_records(status)")
        }
    }

    /**
     * 18 -> 19: the old BOQ rate on a line gains its currency, region and date.
     *
     * The four values are stored as one JSON column so a rate can never be half saved: a line either
     * carries a complete rate or carries none. The old `oldRate` column stays in the table (SQLite
     * cannot drop a column without rebuilding it) and is never written again. Any line that still
     * holds a bare old rate therefore reads back as "no rate", which is what a number with no
     * currency, region or date is.
     */
    /**
     * The stored utilisation gains the fact it never carried: whether the engine measured it.
     *
     * Added as NULL for every existing row, so a legacy design reads as legacy rather than being labelled measured or
     * stand-in by a default. No row is rewritten and no other column is touched.
     */
    val MIGRATION_19_20: Migration = object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE designs ADD COLUMN utilisationMeasured INTEGER")
        }
    }

    val MIGRATION_18_19: Migration = object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE boq_lines ADD COLUMN oldRateStamp TEXT")
        }
    }

    /**
     * Helper to create a no-op migration between consecutive versions.
     * Use only when no schema changes occurred between versions.
     */
    @Suppress("unused")
    fun noOpMigration(from: Int, to: Int): Migration = object : Migration(from, to) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // No-op: schema unchanged between these versions
        }
    }
}
