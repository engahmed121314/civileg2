package com.civileg.app.di

import android.content.Context
import androidx.room.Room
import com.civileg.app.data.local.PreferencesManager
import com.civileg.app.db.*
import com.civileg.app.data.repository.ProjectRepositoryImpl
import com.civileg.app.domain.repository.ProjectRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // قاعدة البيانات الرئيسية (الوحيدة)
    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "civil_eg_database"
        )
        .addMigrations(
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
            Migrations.MIGRATION_17_18
        )
        .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4, 5)
        .fallbackToDestructiveMigrationOnDowngrade(true)
        .build()
    }

    @Provides
    fun provideProjectSiteDao(database: AppDatabase): ProjectSiteDao = database.projectSiteDao()

    @Provides
    fun providePlan2DDao(database: AppDatabase): Plan2DDao = database.plan2DDao()

    @Provides
    fun provideBoqDao(database: AppDatabase): BoqDao = database.boqDao()

    @Provides
    fun provideProjectDao(database: AppDatabase): ProjectDao = database.projectDao()

    @Provides
    fun provideDesignDao(database: AppDatabase): DesignDao = database.designDao()

    @Provides
    fun provideFootingDao(database: AppDatabase): FootingDao = database.footingDao()

    @Provides
    fun provideColumnDao(database: AppDatabase): ColumnDao = database.columnDao()

    @Provides
    fun provideSlabDao(database: AppDatabase): SlabDao = database.slabDao()

    @Provides
    fun provideBeamDao(database: AppDatabase): BeamDao = database.beamDao()

    @Provides
    fun provideStairDao(database: AppDatabase): StairDao = database.stairDao()

    @Provides
    fun provideRetainingWallDao(database: AppDatabase): RetainingWallDao = database.retainingWallDao()

    @Provides
    fun provideTankDao(database: AppDatabase): TankDao = database.tankDao()

    @Provides
    fun provideMaterialDao(database: AppDatabase): MaterialDao = database.materialDao()

    @Provides
    fun provideInventoryDao(database: AppDatabase): InventoryDao = database.inventoryDao()

    @Provides
    fun provideConstructionDao(database: AppDatabase): ConstructionDao = database.constructionDao()

    @Provides
    fun provideQualityDao(database: AppDatabase): QualityDao = database.qualityDao()

    @Provides
    @Singleton
    fun providePreferencesManager(@ApplicationContext context: Context): PreferencesManager {
        return PreferencesManager(context)
    }

    @Provides
    @Singleton
    fun provideProjectRepository(
        projectDao: ProjectDao,
        preferencesManager: PreferencesManager
    ): ProjectRepository {
        return ProjectRepositoryImpl(projectDao, preferencesManager)
    }

}
