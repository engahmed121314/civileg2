// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.Plan2DRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.plan2d.Plan2DSection
import com.civileg.app.domain.plan2d.Plan2DSectionSettingsStore
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.domain.plan2d.SectionSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Holds the facade section of one project.
 *
 * The plan is read, never written: this page shows what the plan and its design results already are. The section is
 * rebuilt whenever the plan loads or a setting changes, off the main thread, because every rebuild runs the engine
 * once per member kind.
 */
@HiltViewModel
class Plan2DSectionViewModel @Inject constructor(
    engine: CalculatorEngine,
    private val repository: Plan2DRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val section = Plan2DSection(engine)

    private val _drawing = MutableStateFlow<Plan2DSection.Drawing?>(null)
    val drawing: StateFlow<Plan2DSection.Drawing?> = _drawing.asStateFlow()

    private val _settings = MutableStateFlow(SectionSettings())
    val settings: StateFlow<SectionSettings> = _settings.asStateFlow()

    /** Set when the stored plan of this project could not be read; the page then draws nothing and says why. */
    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private var projectId: Long? = null
    private var plan: PlanState = PlanState()

    fun load(projectId: Long) {
        if (this.projectId == projectId) return
        this.projectId = projectId
        val stored = Plan2DSectionSettingsStore.load(context, projectId)
        _settings.value = stored
        viewModelScope.launch {
            when (val result = repository.load(projectId)) {
                is Plan2DRepository.Load.Loaded -> {
                    _loadError.value = null
                    plan = result.state
                }
                Plan2DRepository.Load.Absent -> {
                    _loadError.value = null
                    plan = PlanState()
                }
                is Plan2DRepository.Load.Unreadable -> {
                    _loadError.value = result.reason
                    plan = PlanState()
                }
            }
            rebuild()
        }
    }

    /** Replaces the settings and stores them for this project, so the numbers the page used come back with it. */
    fun updateSettings(settings: SectionSettings) {
        _settings.value = settings
        projectId?.let { Plan2DSectionSettingsStore.save(context, it, settings) }
        rebuild()
    }

    fun resetSettings() = updateSettings(SectionSettings())

    private fun rebuild() {
        val current = plan
        val settings = _settings.value
        viewModelScope.launch(Dispatchers.Default) {
            _drawing.value = section.build(current, settings)
        }
    }
}
