// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.data.repository

import androidx.lifecycle.asFlow
import com.civileg.app.data.local.PreferencesManager
import com.civileg.app.db.ProjectDao
import com.civileg.app.db.Project
import com.civileg.app.db.ProjectStatus
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.DomainProject
import com.civileg.app.domain.entities.ProjectRecordSave
import com.civileg.app.domain.entities.StoredDesignCode
import com.civileg.app.domain.entities.ElementType
import com.civileg.app.domain.repository.ProjectRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Date
import javax.inject.Inject

class ProjectRepositoryImpl @Inject constructor(
    private val projectDao: ProjectDao,
    private val preferencesManager: PreferencesManager
) : ProjectRepository {

    private fun Project.toDomain(): DomainProject = DomainProject(
        id = id.toInt(),
        name = name,
        date = createdAt.time,
        // A code this build does not know still opens as ECP, because a page has to design under
        // something; StoredDesignCode names the substitution so the row can say it, and keeps the
        // stored string so a save does not write ECP over it.
        designCode = StoredDesignCode.resolve(code).code,
        elementType = ElementType.BEAM,
        inputs = emptyMap(),
        results = emptyMap(),
        notes = description ?: ""
    )

    override fun getAllProjects(): Flow<List<DomainProject>> =
        projectDao.getAllProjects().asFlow().map { list -> list.map { it.toDomain() } }

    override fun getProjectsByType(elementType: String): Flow<List<DomainProject>> =
        projectDao.getAllProjects().asFlow().map { list -> list.filter { it.name.contains(elementType, ignoreCase = true) }.map { it.toDomain() } }

    override suspend fun getProject(id: Int): DomainProject? =
        projectDao.getProjectById(id.toLong())?.toDomain()

    override suspend fun saveProject(project: DomainProject): Long {
        // A save writes the name, the notes and the code it was given, and keeps what the domain model
        // does not carry: the project's location, its client name, and a stored code this build cannot
        // read. Building a fresh row here used to blank the first two and overwrite the third.
        val stored = if (project.id != 0) projectDao.getProjectById(project.id.toLong()) else null
        val fields = ProjectRecordSave.fields(
            stored?.let {
                ProjectRecordSave.Stored(
                    code = it.code,
                    location = it.location,
                    clientName = it.clientName,
                    status = it.status.name,
                    createdAt = it.createdAt.time
                )
            },
            project.designCode
        )
        val entity = Project(
            id = project.id.toLong(), name = project.name,
            location = fields.location, clientName = fields.clientName,
            description = project.notes, code = fields.code,
            // A save is not a completion and not a creation: the row keeps the status and the creation
            // time it already had, and only a new row gets the defaults.
            status = fields.status?.let { name -> ProjectStatus.entries.firstOrNull { it.name == name } }
                ?: ProjectStatus.ACTIVE,
            createdAt = fields.createdAt?.let { Date(it) } ?: Date()
        )
        return if (project.id == 0) projectDao.insertProject(entity) else { projectDao.updateProject(entity); project.id.toLong() }
    }

    override suspend fun deleteProject(project: DomainProject) {
        projectDao.deleteProject(Project(project.id.toLong(), project.name))
    }

    override suspend fun deleteProjectById(id: Int) {
        val project = projectDao.getProjectById(id.toLong())
        project?.let { projectDao.deleteProject(it) }
    }

    override fun getConcretePrice(): Flow<Double> = preferencesManager.concretePrice
    override fun getSteelPrice(): Flow<Double> = preferencesManager.steelPrice
    override fun getFormworkPrice(): Flow<Double> = preferencesManager.formworkPrice
    override fun getCurrency(): Flow<String> = preferencesManager.currency
    override fun getDefaultDesignCode(): Flow<String> = preferencesManager.defaultDesignCode
    override fun getUnitSystem(): Flow<String> = preferencesManager.unitSystem
    override fun getThemeMode(): Flow<String> = preferencesManager.themeMode
    override fun getReportLanguage(): Flow<String> = preferencesManager.reportLanguage

    override suspend fun updatePrices(concrete: Double?, steel: Double?, formwork: Double?) {
        concrete?.let { preferencesManager.setConcretePrice(it) }
        steel?.let { preferencesManager.setSteelPrice(it) }
        formwork?.let { preferencesManager.setFormworkPrice(it) }
    }

    override suspend fun setCurrency(currency: String) = preferencesManager.setCurrency(currency)
    override suspend fun setDefaultDesignCode(code: String) = preferencesManager.setDefaultDesignCode(code)
    override suspend fun setUnitSystem(system: String) = preferencesManager.setUnitSystem(system)
    override suspend fun setThemeMode(mode: String) = preferencesManager.setThemeMode(mode)
    override suspend fun setReportLanguage(lang: String) = preferencesManager.setReportLanguage(lang)
}