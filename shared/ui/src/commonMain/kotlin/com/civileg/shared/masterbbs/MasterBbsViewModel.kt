package com.civileg.shared.masterbbs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Pattern for every migrated ViewModel:
 *  - androidx ViewModel (KMP) instead of @HiltViewModel, constructor takes interfaces, no @Inject
 *  - one StateFlow<UiState> instead of several MutableLiveData
 *  - no Dispatchers.Main hops: StateFlow is thread-safe; the source decides its own dispatcher
 */
class MasterBbsViewModel(private val source: MasterBbsSource) : ViewModel() {
    private val _state = MutableStateFlow(MasterBbsUiState())
    val state: StateFlow<MasterBbsUiState> = _state.asStateFlow()

    fun loadProjectBbs(projectId: Long) {
        require(projectId > 0) { "projectId must be positive" }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val r = source.load(projectId)
                _state.update { it.copy(rows = r.rows, optimizationText = r.optimizationText) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(errorMessage = "BBS generation failed: ${e.message ?: "Unknown error"} / فشل إنشاء جدول التسليح")
                }
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }
}
