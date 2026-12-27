// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

private data class ToolItem(
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector,
    val bgColor: Color,
    val accentColor: Color,
    val route: String
)

private val toolsList = listOf(
    ToolItem(R.string.home_calculator,    R.string.tool_calculator_sub,    Icons.Default.Calculate, Color(0xFF1B5E20).copy(alpha = 0.12f), Color(0xFF2E7D32), AppScreen.Calculator.route),
    ToolItem(R.string.home_unit_converter, R.string.tool_converter_sub,   Icons.Default.SwapHoriz, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.UnitConverter.route),
    ToolItem(R.string.tool_spirit_level, R.string.tool_spirit_level_sub, Icons.Default.RadioButtonChecked, Color(0xFF00695C).copy(alpha = 0.12f), Color(0xFF00897B), AppScreen.SpiritLevel.route),
    ToolItem(R.string.tool_ruler, R.string.tool_ruler_sub, Icons.Default.Straighten, Color(0xFF6A1B9A).copy(alpha = 0.12f), Color(0xFF7B1FA2), AppScreen.Ruler.route),
    ToolItem(R.string.home_water_level, R.string.home_water_level_sub, Icons.Default.WaterDrop, Color(0xFF0277BD).copy(alpha = 0.12f), Color(0xFF0277BD), AppScreen.WaterLevel.route),
    ToolItem(R.string.plan2d_title, R.string.plan2d_sub, Icons.Default.GridOn, Color(0xFF283593).copy(alpha = 0.12f), Color(0xFF3949AB), AppScreen.Plan2D.route),
    ToolItem(R.string.home_steel_tables,  R.string.tool_steel_tables_sub, Icons.Default.TableChart, Color(0xFF4E342E).copy(alpha = 0.12f), Color(0xFF5D4037), AppScreen.SteelTables.route),
    ToolItem(R.string.home_boq,           R.string.tool_boq_sub,          Icons.AutoMirrored.Filled.Assignment, Color(0xFFE65100).copy(alpha = 0.12f), Color(0xFFEF6C00), AppScreen.BOQ.route),
    ToolItem(R.string.home_inventory,     R.string.tool_inventory_sub,    Icons.Default.Inventory2, Color(0xFFB71C1C).copy(alpha = 0.12f), Color(0xFFD32F2F), AppScreen.Inventory.route),
    ToolItem(R.string.home_site_layout_title, R.string.home_site_layout_sub, Icons.Default.Map, Color(0xFF00796B).copy(alpha = 0.12f), Color(0xFF00796B), AppScreen.SiteLayout.route),
    ToolItem(R.string.nav_inventory, R.string.tool_execution_logs_sub, Icons.Default.History, Color(0xFF7B1FA2).copy(alpha = 0.12f), Color(0xFF7B1FA2), AppScreen.ExecutionLog.route),
    ToolItem(R.string.home_rebar_tool,   R.string.home_rebar_sub,        Icons.Default.LinearScale, Color(0xFF33691E).copy(alpha = 0.12f), Color(0xFF558B2F), AppScreen.RebarTool.route),
    ToolItem(R.string.home_concrete_mix, R.string.home_concrete_mix_sub,  Icons.Default.Science, Color(0xFF004D40).copy(alpha = 0.12f), Color(0xFF00695C), AppScreen.ConcreteMix.route),
    ToolItem(R.string.home_quality_engineer, R.string.home_quality_engineer_sub, Icons.Default.Landscape, Color(0xFF4E342E).copy(alpha = 0.12f), Color(0xFF6D4C41), AppScreen.QualityEngineer.route),
    ToolItem(R.string.home_wind_load,    R.string.home_wind_load_sub,     Icons.Default.Air, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.WindLoad.route),
    ToolItem(R.string.home_ecp_wind,     R.string.home_ecp_wind_sub,      Icons.Default.Air, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.EcpWind.route),
    ToolItem(R.string.bd_title, R.string.bd_sub, Icons.Default.Architecture, Color(0xFFC2185B).copy(alpha = 0.12f), Color(0xFFC2185B), AppScreen.BuildingDesigner.route)
)

private val designQuickTools = listOf(
    ToolItem(R.string.qt_tool_rebar_substitution_title, R.string.qt_tool_rebar_substitution_sub, Icons.Default.Repeat, Color(0xFF33691E).copy(alpha = 0.12f), Color(0xFF558B2F), AppScreen.RebarSubstitution.route),
    ToolItem(R.string.qt_tool_concrete_batch_title, R.string.qt_tool_concrete_batch_sub, Icons.Default.Layers, Color(0xFF33691E).copy(alpha = 0.12f), Color(0xFF558B2F), AppScreen.ConcreteBatch.route),
    ToolItem(R.string.qt_tool_pre_dimension_title, R.string.qt_tool_pre_dimension_sub, Icons.Default.AspectRatio, Color(0xFF33691E).copy(alpha = 0.12f), Color(0xFF558B2F), AppScreen.PreDimension.route)
)

private val siteQuickTools = listOf(
    ToolItem(R.string.qt_tool_slope_level_title, R.string.qt_tool_slope_level_sub, Icons.Default.Height, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.SlopeLevel.route),
    ToolItem(R.string.qt_tool_earthwork_title, R.string.qt_tool_earthwork_sub, Icons.Default.Terrain, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.Earthwork.route),
    ToolItem(R.string.qt_tool_formwork_title, R.string.qt_tool_formwork_sub, Icons.Default.Widgets, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.Formwork.route),
    ToolItem(R.string.qt_tool_masonry_title, R.string.qt_tool_masonry_sub, Icons.Default.ViewModule, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.Masonry.route),
    ToolItem(R.string.qt_tool_plaster_paint_title, R.string.qt_tool_plaster_paint_sub, Icons.Default.FormatPaint, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.PlasterPaint.route)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsHubScreen(
    onNavigateTo: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val dimensions = MaterialTheme.dimens
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.toolbox_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = dimensions.gridMinItemWidth),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(dimensions.screenHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(dimensions.cardSpacing),
            verticalArrangement = Arrangement.spacedBy(dimensions.cardSpacing)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                AppText(
                    stringResource(R.string.hub_tools_quick_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            items(toolsList) { tool ->
                ToolHubCard(tool = tool, onClick = { onNavigateTo(tool.route) })
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                AppText(
                    stringResource(R.string.qt_group_design_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
            }
            items(designQuickTools) { tool ->
                ToolHubCard(tool = tool, onClick = { onNavigateTo(tool.route) })
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                AppText(
                    stringResource(R.string.qt_group_site_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
            }
            items(siteQuickTools) { tool ->
                ToolHubCard(tool = tool, onClick = { onNavigateTo(tool.route) })
            }

            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ToolHubCard(tool: ToolItem, onClick: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.surface.luminance < 0.5f
    val cardBg = if (isDark) Color(0xFF1E1E30) else Color.White

    Card(
        onClick = onClick,
        modifier = Modifier.heightIn(min = MaterialTheme.dimens.hubCardMinHeight),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tool.bgColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    tool.icon, null,
                    tint = tool.accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            AppText(
                text = stringResource(tool.titleRes),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = if (isDark) Color.White else Color(0xFF1A1A2E),
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            AppText(
                text = stringResource(tool.subtitleRes),
                fontSize = 10.sp,
                color = if (isDark) Color(0xFF9E9E9E) else Color(0xFF757575),
                maxLines = 2
            )
        }
    }
}

private val Color.luminance: Float
    get() = (red * 299 + green * 587 + blue * 114) / 1000f