package com.civileg.shared.tools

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.shared.design.responsive.dimens
import com.civileg.shared.design.components.AppButton
import com.civileg.shared.design.components.AppButtonStyle
import com.civileg.shared.design.components.AppText
import com.civileg.shared.design.responsive.rememberWindowSize
import com.civileg.shared.design.theme.onColorFor
import civileg_shared_ui.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.painterResource
import com.civileg.shared.design.components.AppTextRole

private data class ToolItem(
    val titleRes: org.jetbrains.compose.resources.StringResource,
    val subtitleRes: org.jetbrains.compose.resources.StringResource,
    val icon: ImageVector,
    val bgColor: Color,
    val accentColor: Color,
    val route: String
)

private val toolsList = listOf(
    ToolItem(Res.string.home_calculator,    Res.string.tool_calculator_sub,    Icons.Default.Calculate, Color(0xFF1B5E20).copy(alpha = 0.12f), Color(0xFF2E7D32), AppScreen.Calculator.route),
    ToolItem(Res.string.home_unit_converter, Res.string.tool_converter_sub,   Icons.Default.SwapHoriz, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.UnitConverter.route),
    ToolItem(Res.string.tool_spirit_level, Res.string.tool_spirit_level_sub, Icons.Default.RadioButtonChecked, Color(0xFF00695C).copy(alpha = 0.12f), Color(0xFF00897B), AppScreen.SpiritLevel.route),
    ToolItem(Res.string.tool_ruler, Res.string.tool_ruler_sub, Icons.Default.Straighten, Color(0xFF6A1B9A).copy(alpha = 0.12f), Color(0xFF7B1FA2), AppScreen.Ruler.route),
    ToolItem(Res.string.home_steel_tables,  Res.string.tool_steel_tables_sub, Icons.Default.TableChart, Color(0xFF4E342E).copy(alpha = 0.12f), Color(0xFF5D4037), AppScreen.SteelTables.route),
    ToolItem(Res.string.home_boq,           Res.string.tool_boq_sub,          Icons.AutoMirrored.Filled.Assignment, Color(0xFFE65100).copy(alpha = 0.12f), Color(0xFFEF6C00), AppScreen.BOQ.route),
    ToolItem(Res.string.home_inventory,     Res.string.tool_inventory_sub,    Icons.Default.Inventory2, Color(0xFFB71C1C).copy(alpha = 0.12f), Color(0xFFD32F2F), AppScreen.Inventory.route),
    ToolItem(Res.string.home_site_layout_title, Res.string.home_site_layout_sub, Icons.Default.Map, Color(0xFF00796B).copy(alpha = 0.12f), Color(0xFF00796B), AppScreen.SiteLayout.route),
    ToolItem(Res.string.nav_inventory, Res.string.tool_execution_logs_sub, Icons.Default.History, Color(0xFF7B1FA2).copy(alpha = 0.12f), Color(0xFF7B1FA2), AppScreen.ExecutionLog.route),
    ToolItem(Res.string.home_rebar_tool,   Res.string.home_rebar_sub,        Icons.Default.LinearScale, Color(0xFF33691E).copy(alpha = 0.12f), Color(0xFF558B2F), AppScreen.RebarTool.route),
    ToolItem(Res.string.home_concrete_mix, Res.string.home_concrete_mix_sub,  Icons.Default.Science, Color(0xFF004D40).copy(alpha = 0.12f), Color(0xFF00695C), AppScreen.ConcreteMix.route),
    ToolItem(Res.string.home_quality_engineer, Res.string.home_quality_engineer_sub, Icons.Default.Landscape, Color(0xFF4E342E).copy(alpha = 0.12f), Color(0xFF6D4C41), AppScreen.QualityEngineer.route),
    ToolItem(Res.string.home_wind_load,    Res.string.home_wind_load_sub,     Icons.Default.Air, Color(0xFF0D47A1).copy(alpha = 0.12f), Color(0xFF1565C0), AppScreen.WindLoad.route),
    ToolItem(Res.string.building_plan_title, Res.string.home_site_layout_sub, Icons.Default.Architecture, Color(0xFFC2185B).copy(alpha = 0.12f), Color(0xFFC2185B), AppScreen.BuildingDesigner.route)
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
                title = { AppText(stringResource(Res.string.toolbox_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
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
                    stringResource(Res.string.hub_tools_quick_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            items(toolsList) { tool ->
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