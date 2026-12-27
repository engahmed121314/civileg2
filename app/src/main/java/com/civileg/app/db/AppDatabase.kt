// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration

@Database(
    entities = [
        Project::class, 
        Design::class, 
        MaterialItem::class, 
        Footing::class,
        ColumnEntity::class,
        Slab::class,
        Beam::class,
        Stair::class,
        RetainingWall::class,
        Tank::class,
        InventoryItem::class,
        PourLog::class,
        SiteInspection::class,
        FlatSlabDesignEntity::class,
        PileFoundationDesignEntity::class,
        ShearWallDesignEntity::class,
        QualityRecord::class,
        InspectionTestPlan::class,
        NonConformity::class,
        BuildingLayoutEntity::class,
        ExportEntity::class,
        ProjectSite::class,
        Plan2DEntity::class,
        Plan2DElementEntity::class,
        BoqProjectEntity::class,
        BoqLineEntity::class,
        BoqImportEntity::class
    ],
    version = 20,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    
    abstract fun projectDao(): ProjectDao
    abstract fun designDao(): DesignDao
    abstract fun materialDao(): MaterialDao
    abstract fun footingDao(): FootingDao
    abstract fun columnDao(): ColumnDao
    abstract fun slabDao(): SlabDao
    abstract fun beamDao(): BeamDao
    abstract fun stairDao(): StairDao
    abstract fun retainingWallDao(): RetainingWallDao
    abstract fun tankDao(): TankDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun constructionDao(): ConstructionDao
    abstract fun flatSlabDao(): FlatSlabDao
    abstract fun pileFoundationDao(): PileFoundationDao
    abstract fun shearWallDao(): ShearWallDao
    abstract fun qualityDao(): QualityDao
    abstract fun buildingLayoutDao(): BuildingLayoutDao
    abstract fun exportDao(): ExportDao
    abstract fun projectSiteDao(): ProjectSiteDao
    abstract fun plan2DDao(): Plan2DDao
    abstract fun boqDao(): BoqDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * The migration chain, in one place.
         *
         * It used to be written out twice - once here and once in the DI module - which is how the DI builder came to be
         * missing MIGRATION_18_19 while this one carried it. Every builder and every test reads this array, so the list
         * the app ships and the list a test proves cannot drift apart.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(
            Migrations.MIGRATION_6_7,
            Migrations.MIGRATION_7_8,
            Migrations.MIGRATION_8_9,
            Migrations.MIGRATION_9_10,
            Migrations.MIGRATION_10_11,
            Migrations.MIGRATION_11_12,
            Migrations.MIGRATION_12_13,
            Migrations.MIGRATION_13_14,
            Migrations.MIGRATION_14_15,
            Migrations.MIGRATION_15_17,
            Migrations.MIGRATION_17_18,
            Migrations.MIGRATION_18_19,
            Migrations.MIGRATION_19_20
        )
        
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "civil_eg_database"
                )
                .addMigrations(*MIGRATIONS)
                .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4, 5)
                .fallbackToDestructiveMigrationOnDowngrade(true)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
