package com.civileg.shared.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Data seam replacing ProjectDao + DesignDao + MaterialDao as used by ProjectViewModel. Flow instead of LiveData.
 * Android: adapter over the Room DAOs (DAO LiveData -> Flow). iOS: Room KMP DAO adapter later; until then [InMemoryProjectStore].
 * Ordering contract (same as the DAO queries): projects and designs newest first by createdAt.
 */
interface ProjectStore {
    fun projects(): Flow<List<Project>>
    fun activeProjectCount(): Flow<Int>
    fun allDesigns(): Flow<List<Design>>
    fun designsForProject(projectId: Long): Flow<List<Design>>
    fun materialsForProject(projectId: Long): Flow<List<MaterialItem>>
    suspend fun designsForProjectList(projectId: Long): List<Design>
    suspend fun insertProject(project: Project): Long
    suspend fun deleteProject(project: Project)
    suspend fun insertDesign(design: Design): Long
    suspend fun insertMaterial(material: MaterialItem)
}

/** Reference implementation with the Room semantics that matter: autoincrement ids, REPLACE on design insert, FK cascade on project delete. */
class InMemoryProjectStore : ProjectStore {
    private data class Db(
        val projects: List<Project> = emptyList(),
        val designs: List<Design> = emptyList(),
        val materials: List<MaterialItem> = emptyList(),
        val nextProject: Long = 1, val nextDesign: Long = 1, val nextMaterial: Long = 1,
    )
    private val db = MutableStateFlow(Db())

    override fun projects() = db.map { s -> s.projects.sortedByDescending { it.createdAt } }
    override fun activeProjectCount() = db.map { s -> s.projects.count { it.status == ProjectStatus.ACTIVE } }
    override fun allDesigns() = db.map { s -> s.designs.sortedByDescending { it.createdAt } }
    override fun designsForProject(projectId: Long) = db.map { s -> s.designs.filter { it.projectId == projectId }.sortedByDescending { it.createdAt } }
    override fun materialsForProject(projectId: Long) = db.map { s -> s.materials.filter { it.projectId == projectId } }
    override suspend fun designsForProjectList(projectId: Long) =
        db.value.designs.filter { it.projectId == projectId }.sortedByDescending { it.createdAt }

    override suspend fun insertProject(project: Project): Long {
        var id = project.id
        db.update { s ->
            if (id == 0L) id = s.nextProject
            s.copy(projects = s.projects + project.copy(id = id), nextProject = maxOf(s.nextProject, id + 1))
        }
        return id
    }

    override suspend fun deleteProject(project: Project) {
        db.update { s -> s.copy(
            projects = s.projects.filter { it.id != project.id },
            designs = s.designs.filter { it.projectId != project.id },
            materials = s.materials.filter { it.projectId != project.id },
        ) }
    }

    override suspend fun insertDesign(design: Design): Long {
        var id = design.id
        db.update { s ->
            require(s.projects.any { it.id == design.projectId }) { "FOREIGN KEY constraint failed: project ${design.projectId}" }
            if (id == 0L) id = s.nextDesign
            s.copy(designs = s.designs.filter { it.id != id } + design.copy(id = id), nextDesign = maxOf(s.nextDesign, id + 1))
        }
        return id
    }

    override suspend fun insertMaterial(material: MaterialItem) {
        db.update { s ->
            require(s.projects.any { it.id == material.projectId }) { "FOREIGN KEY constraint failed: project ${material.projectId}" }
            val id = if (material.id == 0L) s.nextMaterial else material.id
            s.copy(materials = s.materials + material.copy(id = id), nextMaterial = maxOf(s.nextMaterial, id + 1))
        }
    }
}
