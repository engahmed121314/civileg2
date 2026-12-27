// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.ConstructionDao
import com.civileg.app.db.PourLog
import com.civileg.app.db.SiteInspection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.utils.LocaleHelper

@HiltViewModel
class ExecutionViewModel @Inject constructor(
    private val constructionDao: ConstructionDao
) : ViewModel() {

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    fun getPourLogs(projectId: Long): LiveData<List<PourLog>> {
        return constructionDao.getPourLogsForProject(projectId)
    }

    fun addPourLog(log: PourLog) {

        viewModelScope.launch {
            try {
                InputGuard.notNull("log", log)
                InputGuard.notBlank("log.elementId", log.elementId)
                constructionDao.insertPourLog(log)
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل إضافة سجل الصب: ", "Failed to add pour log: ", e.message)
            }
        }
    }

    fun getInspections(projectId: Long): LiveData<List<SiteInspection>> {
        return constructionDao.getInspectionsForProject(projectId)
    }

    fun addInspection(inspection: SiteInspection) {

        viewModelScope.launch {
            try {
                InputGuard.notNull("inspection", inspection)
                constructionDao.insertSiteInspection(inspection)
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل إضافة التفتيش: ", "Failed to add inspection: ", e.message)
            }
        }
    }
}
