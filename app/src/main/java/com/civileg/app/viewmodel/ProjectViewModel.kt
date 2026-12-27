package com.civileg.app.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.*
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ProjectSummary
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Date
import javax.inject.Inject

import androidx.lifecycle.MutableLiveData
import com.civileg.app.utils.ExportUtils
import com.civileg.app.domain.entities.GenericSafetyCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.utils.LocaleHelper

@HiltViewModel
class ProjectViewModel @Inject constructor(
    private val projectDao: ProjectDao,
    private val designDao: DesignDao,
    private val materialDao: MaterialDao
) : ViewModel() {

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    // Archive Projects — reuse main projects list sorted by date
    val allArchiveProjects: LiveData<List<Project>> = projectDao.getAllProjects()

    // Main Project Containers
    val allProjects: LiveData<List<Project>> = projectDao.getAllProjects()
    val activeProjectCount: LiveData<Int> = projectDao.getActiveProjectCount()

    // Designs
    val allDesigns: LiveData<List<Design>> = designDao.getAllDesigns()

    // --- Main Project Methods ---
    fun insert(project: Project) {
        viewModelScope.launch {
            try {
                // The guard belongs inside the coroutine's try: outside it, a null project threw on the caller's
                // thread and nothing in this class caught it.
                InputGuard.notNull("project", project)
                projectDao.insertProject(project)
            } catch (e: Exception) {
                _errorMessage.value = e.message
            }
        }
    }

    fun delete(project: Project) {
        viewModelScope.launch {
            projectDao.deleteProject(project)
        }
    }

    // --- Archive Methods (delegate to main project dao) ---
    fun deleteArchiveProject(project: Project) {
        viewModelScope.launch {
            projectDao.deleteProject(project)
        }
    }

    // --- Design Methods ---
    fun saveDesign(design: Design) {
        viewModelScope.launch {
            designDao.insertDesign(design)
        }
    }

    fun insertDesign(design: Design) = saveDesign(design)

    fun getDesignsForProject(projectId: Long): LiveData<List<Design>> {
        return designDao.getDesignsForProject(projectId)
    }

    fun getProjectSummary(projectId: Long): Flow<ProjectSummary> {
        return designDao.getDesignsForProjectFlow(projectId).map { designs ->
            val totalConcrete = designs.sumOf { it.concreteVolume }
            // Excluded from steel: warehouse (PARTIAL), flat slab (withheld, legacy rows may carry the engine upper bound) and designs whose quantities are provisional.
            val totalSteel = designs.filter { it.type != com.civileg.app.db.DesignType.STEEL_WAREHOUSE }.filterNot { it.quantitiesProvisional() }.sumOf { it.steelWeight }
            val flatSlabWithheld = designs.any { it.type == com.civileg.app.db.DesignType.FLAT_SLAB }
            val totalCost = designs.sumOf { it.pricedCost() }
            val breakdown = designs.groupBy { it.type.name }
                .mapValues { entry -> entry.value.sumOf { it.pricedCost() } }
            
            ProjectSummary(
                totalConcrete = totalConcrete,
                totalSteel = totalSteel,
                totalCost = totalCost,
                designCount = designs.size,
                pricedDesignCount = designs.count { it.isPriced() },
                provisionalDesignCount = designs.count { it.quantitiesProvisional() },
                costEfficiencyIndex = 1.0,
                costBreakdown = breakdown,
                partialCostNote = if (flatSlabWithheld) "Flat slab steel and cost NOT ISSUED (bar schedule incomplete): totals are a partial known subtotal" else null
            )
        }
    }

    fun exportProjectSummaryToPdf(context: Context, projectId: Long, projectName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val designsList = designDao.getDesignsForProjectList(projectId)
                if (designsList.isEmpty()) return@launch
                
                // Mix, soil-bearing and wind calculators are saved with isSafe=true but have no code pass/fail check.
                val noVerdictTypes = setOf("CONCRETE_MIX", "SOIL_BEARING", "WIND_LOAD")
                val verdictDesigns = designsList.filter { it.type.name !in noVerdictTypes }
                val totalConcrete = designsList.sumOf { it.concreteVolume }
                val totalSteel = designsList.filter { it.type != com.civileg.app.db.DesignType.STEEL_WAREHOUSE }.filterNot { it.quantitiesProvisional() }.sumOf { it.steelWeight } // warehouse PARTIAL, provisional quantities excluded
                val flatSlabWithheld = designsList.any { it.type == com.civileg.app.db.DesignType.FLAT_SLAB }
                val provisionalCount = designsList.count { it.quantitiesProvisional() }
                val failedCount = verdictDesigns.count {
                    !it.isSafe &&
                        it.assessment() != com.civileg.app.db.DesignAssessment.INCOMPLETE &&
                        // A design nobody attempted has no failing check; counting it here is how it would read as a
                        // failure in the project totals without any surface saying so.
                        it.assessment() != com.civileg.app.db.DesignAssessment.NOT_ATTEMPTED
                }
                val incompleteCount = verdictDesigns.count { it.assessment() == com.civileg.app.db.DesignAssessment.INCOMPLETE }
                val totalCost = designsList.sumOf { it.pricedCost() }
                val breakdown = designsList.groupBy { it.type.name }
                    .mapValues { entry -> entry.value.sumOf { d -> d.pricedCost() } }
                
                val summary = ProjectSummary(
                    totalConcrete = totalConcrete,
                    totalSteel = totalSteel,
                    totalCost = totalCost,
                    designCount = designsList.size,
                    pricedDesignCount = designsList.count { it.isPriced() },
                    provisionalDesignCount = provisionalCount,
                    costEfficiencyIndex = 1.0,
                    costBreakdown = breakdown,
                    partialCostNote = if (flatSlabWithheld) "Flat slab steel and cost NOT ISSUED (bar schedule incomplete): totals are a partial known subtotal" else null
                )
                
                val fileName = "ProjectSummary_${System.currentTimeMillis()}.pdf"
                val file = File(context.cacheDir, fileName)
                
                val inputsMap = designsList.mapIndexed { idx, d ->
                    "Design ${idx + 1}" to "${d.type.name}: ${d.name}"
                }.toMap()
                val resultsMap = mapOf(
                    "Total Concrete" to String.format("%.2f", totalConcrete) + " m³",
                    "Total Steel" to String.format("%.1f", totalSteel) + " kg" + (if (provisionalCount > 0) " (excludes $provisionalCount design(s) with provisional quantities)" else "") + (if (flatSlabWithheld) " (excludes flat-slab steel: NOT ISSUED)" else ""),
                    "Total Cost (priced designs only)" to String.format("%.2f", totalCost) + (if (flatSlabWithheld) " PARTIAL: flat-slab steel and cost NOT ISSUED" else ""),
                    "Designs With Cost Estimate" to "${summary.pricedDesignCount} of ${designsList.size}",
                    "Design Count" to "${designsList.size}",
                    "Safe Designs" to "${verdictDesigns.count { it.isSafe }} of ${verdictDesigns.size} with a pass/fail verdict",
                    "Failed Designs" to "$failedCount",
                    "Incomplete Designs (not failed, not confirmed)" to "$incompleteCount",
                    "Calculators Without Verdict (not counted)" to "${designsList.size - verdictDesigns.size}"
                )
                val safetyChecks = emptyList<GenericSafetyCheck>()
                val exported = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير ملخص المشروع",
                    titleEn = "Project Summary Report",
                    subtitle = "Project: $projectName",
                    designType = "Project Summary",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = verdictDesigns.isNotEmpty() && verdictDesigns.all { it.isSafe },
                    // A failed design stays a failure; pending only when nothing failed.
                    assessmentPending = failedCount == 0 && incompleteCount > 0,
                    drawingBitmap = null,
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: a project summary computes no calculation steps.
                    defaultCalculationSteps = false,
                ).pdfFile

                withContext(Dispatchers.Main) {
                    exported?.let { ExportUtils.openPdf(context, it) }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    _errorMessage.value = LocaleHelper.text("فشل تصدير PDF", "PDF export failed: ${e.message ?: "Unknown error"}")
                }
            }
        }
    }

    // --- Material Methods ---
    fun saveMaterial(material: MaterialItem) {
        viewModelScope.launch {
            materialDao.insertMaterial(material)
        }
    }

    fun getMaterialsForProject(projectId: Long): LiveData<List<MaterialItem>> {
        return materialDao.getMaterialsForProject(projectId)
    }

    fun saveSeismic(projectId: Long, name: String, result: CalculatorEngine.SeismicResult) {
        viewModelScope.launch {
            val gson = Gson()
            val inputData = JSONObject().apply {
                put("zone", result.zone)
                put("importance", result.importance)
                put("reductionFactor", result.reductionFactor)
                put("totalWeight", result.totalWeight)
                put("height", result.height)
                put("baseShear", result.baseShear)
                put("storyDrift", result.storyDrift)
                put("timePeriod", result.timePeriod)
                put("spectralAcceleration", result.spectralAcceleration)
                put("status", result.status)
            }.toString()
            val design = Design(
                projectId = projectId,
                type = DesignType.SEISMIC,
                name = name,
                inputData = inputData,
                results = gson.toJson(result),
                isSafe = result.isSafe,
                utilizationRatio = 0.0,
                // FALSE, and the name is to be taken at its word: this stored ratio is not a measured number. A seismic
                // result has no utilisation at all, so the 0.0 beside it is certainly not a measurement - writing TRUE
                // here would make the field mean its opposite on this one path, which is the defect this row exists to
                // remove, one layer down. NULL stays reserved for rows written before the column existed.
                utilisationMeasured = false,
                codeUsed = result.code.displayName,
                createdAt = Date()
            )
            designDao.insertDesign(design)
        }
    }
}
