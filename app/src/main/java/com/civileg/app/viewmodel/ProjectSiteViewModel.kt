// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import androidx.lifecycle.ViewModel
import com.civileg.app.db.ProjectSite
import com.civileg.app.db.ProjectSiteDao
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ProjectSiteViewModel @Inject constructor(
    private val dao: ProjectSiteDao
) : ViewModel() {
    suspend fun load(projectId: Long): ProjectSite? = dao.getSite(projectId)
    suspend fun save(site: ProjectSite) = dao.upsert(site)
}
