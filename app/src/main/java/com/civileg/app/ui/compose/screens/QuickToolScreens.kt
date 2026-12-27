// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.civileg.app.R
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.responsive.dimens

/**
 * One page per site calculator that used to live only as a tab of the unreachable QuickToolsScreen.
 * Each page wraps the existing tab composable (same QuickToolsEngine calls) in a top bar whose back arrow
 * returns to the Toolbox hub.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickToolPage(titleRes: Int, onNavigateBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(titleRes), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding)
        ) { content() }
    }
}

@Composable
fun RebarSubstitutionScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_rebar_substitution_title, onNavigateBack) { RebarSubstitutionTab() }

@Composable
fun ConcreteBatchScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_concrete_batch_title, onNavigateBack) { ConcreteBatchTab() }

@Composable
fun PreDimensionScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_pre_dimension_title, onNavigateBack) { PreDimensioningTab() }

@Composable
fun SlopeLevelScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_slope_level_title, onNavigateBack) { SlopeTab() }

@Composable
fun EarthworkScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_earthwork_title, onNavigateBack) { EarthworkVolumeTab() }

@Composable
fun FormworkScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_formwork_title, onNavigateBack) { FormworkTab() }

@Composable
fun MasonryScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_masonry_title, onNavigateBack) { MasonryTab() }

@Composable
fun PlasterPaintScreen(onNavigateBack: () -> Unit = {}) =
    QuickToolPage(R.string.qt_tool_plaster_paint_title, onNavigateBack) { PlasterPaintTab() }
