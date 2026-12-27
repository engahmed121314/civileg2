// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.asFlow
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.Project
import com.civileg.app.db.ProjectDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import javax.inject.Inject

/**
 * Lists the projects a 2D plan can be opened against, and creates one when there is none to pick.
 *
 * Nothing here chooses a project on its own: the caller gets the projects, the user picks one, and
 * [createProject] hands back the id of the project it just inserted so the screen can open it.
 */
@HiltViewModel
class Plan2DProjectPickerViewModel @Inject constructor(
    private val projectDao: ProjectDao
) : ViewModel() {

    val projects: StateFlow<List<Project>> = projectDao.getAllProjects()
        .asFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Inserts a project under [name] and returns its id. */
    suspend fun createProject(name: String): Long = withContext(Dispatchers.IO) {
        projectDao.insertProject(Project(name = name.trim()))
    }
}
