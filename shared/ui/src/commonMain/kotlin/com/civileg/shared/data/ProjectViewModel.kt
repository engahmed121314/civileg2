package com.civileg.shared.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Platform seam for the PDF export (Android: ExportManager/iText + open file; iOS: CoreGraphics + share sheet). */
interface ProjectReportExporter {
    suspend fun exportProjectSummary(projectName: String, rows: ProjectSummaries.ReportRows, designCount: Int)
}

/**
 * Multiplatform ProjectViewModel. Same public surface as the Android one, with these visible differences:
 *  - LiveData -> StateFlow. Initial values are emptyList()/0 (LiveData had no value until Room answered, observeAsState(null) callers saw null first).
 *  - Flows are WhileSubscribed(5s), like asLiveData's timeout.
 *  - errorMessage is a StateFlow<String?>; the Android one is sticky the same way (never cleared), kept as is.
 *  - exportProjectSummaryToPdf(context, ...) became exportProjectSummaryToPdf(projectId, projectName): context is inside the exporter.
 *  - NOT ported yet: saveSeismic (depends on the engine's SeismicResult + Gson/JSONObject), getDesignsForProject returns Flow.
 */
class ProjectViewModel(
    private val store: ProjectStore,
    private val exporter: ProjectReportExporter,
) : ViewModel() {
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private fun <T> Flow<T>.share(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val allProjects: StateFlow<List<Project>> = store.projects().share(emptyList())
    val allArchiveProjects: StateFlow<List<Project>> = allProjects
    val activeProjectCount: StateFlow<Int> = store.activeProjectCount().share(0)
    val allDesigns: StateFlow<List<Design>> = store.allDesigns().share(emptyList())

    fun insert(project: Project) { viewModelScope.launch { store.insertProject(project) } }
    fun delete(project: Project) { viewModelScope.launch { store.deleteProject(project) } }
    fun deleteArchiveProject(project: Project) = delete(project)
    fun saveDesign(design: Design) { viewModelScope.launch { store.insertDesign(design) } }
    fun insertDesign(design: Design) = saveDesign(design)
    fun saveMaterial(material: MaterialItem) { viewModelScope.launch { store.insertMaterial(material) } }

    fun getDesignsForProject(projectId: Long): Flow<List<Design>> = store.designsForProject(projectId)
    fun getMaterialsForProject(projectId: Long): Flow<List<MaterialItem>> = store.materialsForProject(projectId)
    fun getProjectSummary(projectId: Long): Flow<ProjectSummaryData> = store.designsForProject(projectId).map(ProjectSummaries::summarize)

    fun exportProjectSummaryToPdf(projectId: Long, projectName: String) {
        viewModelScope.launch {
            try {
                val designs = store.designsForProjectList(projectId)
                if (designs.isEmpty()) return@launch
                exporter.exportProjectSummary(projectName, ProjectSummaries.reportRows(designs), designs.size)
            } catch (e: Exception) {
                _errorMessage.value = "PDF export failed: ${e.message ?: "Unknown error"} / فشل تصدير PDF"
            }
        }
    }
}
