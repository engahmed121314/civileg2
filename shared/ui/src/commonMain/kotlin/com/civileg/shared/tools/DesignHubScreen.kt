package com.civileg.shared.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.style.TextOverflow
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

private data class DesignHubItem(
    val screen: AppScreen,
    val titleRes: org.jetbrains.compose.resources.StringResource,
    val subtitleRes: org.jetbrains.compose.resources.StringResource,
    val codes: List<String>,
    val accentColor: Color,
    val icon: ImageVector
)

private val designHubItems = listOf(
    DesignHubItem(AppScreen.BeamDesign,     Res.string.home_beam,     Res.string.home_beam_sub,     listOf("ECP", "ACI", "SBC"), Color(0xFF1976D2), Icons.Default.AccountBalance),
    DesignHubItem(AppScreen.ColumnDesign,    Res.string.home_column,   Res.string.home_column_sub,   listOf("ECP", "ACI", "SBC"), Color(0xFF7B1FA2), Icons.Default.ViewColumn),
    DesignHubItem(AppScreen.SlabDesign,      Res.string.home_slab,     Res.string.home_slab_sub,     listOf("ECP", "ACI", "SBC"), Color(0xFF00838F), Icons.Default.ViewWeek),
    DesignHubItem(AppScreen.FootingDesign,   Res.string.home_footing,  Res.string.home_footing_sub,  listOf("ECP", "ACI", "SBC"), Color(0xFF4E342E), Icons.Default.Layers),
    DesignHubItem(AppScreen.TankDesign,      Res.string.home_tank,     Res.string.hub_design_tank_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF0277BD), Icons.Default.WaterDrop),
    DesignHubItem(AppScreen.RetainingWall,   Res.string.home_retaining_wall, Res.string.home_retaining_wall_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF558B2F), Icons.Default.SensorDoor),
    DesignHubItem(AppScreen.StairDesign,     Res.string.home_stair,    Res.string.home_stair_sub,    listOf("ECP", "ACI", "SBC"), Color(0xFFAD1457), Icons.Default.Stairs),
    DesignHubItem(AppScreen.SeismicAnalysis, Res.string.home_seismic,  Res.string.home_seismic_sub,  listOf("ASCE", "SBC"),       Color(0xFFBF360C), Icons.Default.Warning),
    DesignHubItem(AppScreen.FrameAnalysis,  Res.string.home_frame,    Res.string.hub_design_frame_sub, listOf("ECP", "ACI", "AISC"), Color(0xFF1A237E), Icons.Default.AccountTree),
    DesignHubItem(AppScreen.ColumnDesign,   Res.string.home_column_biaxial, Res.string.home_column_biaxial_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF7B1FA2), Icons.Default.ViewCompact),
    DesignHubItem(AppScreen.PileFoundation, Res.string.home_pile,     Res.string.home_pile_sub,     listOf("ECP", "ACI", "SBC"), Color(0xFF33691E), Icons.Default.Foundation),
    DesignHubItem(AppScreen.StrapFooting,   Res.string.home_strap_footing, Res.string.home_strap_footing_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF5D4037), Icons.Default.VerticalAlignCenter),
    DesignHubItem(AppScreen.FlatSlab,      Res.string.home_flat_slab, Res.string.home_flat_slab_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF004D40), Icons.Default.Dashboard),
    DesignHubItem(AppScreen.WaffleSlab,    Res.string.home_waffle_slab, Res.string.home_waffle_slab_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF1B5E20), Icons.Default.GridView),
    DesignHubItem(AppScreen.HordiSlab,     Res.string.home_hordi_slab, Res.string.home_hordi_slab_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF455A64), Icons.Default.ViewAgenda),
    DesignHubItem(AppScreen.ShearWall,     Res.string.home_shear_wall, Res.string.home_shear_wall_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF880E4F), Icons.Default.SensorDoor),
    DesignHubItem(AppScreen.WallOpening,   Res.string.home_wall_opening, Res.string.home_wall_opening_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF880E4F), Icons.Default.DoorFront),
    DesignHubItem(AppScreen.SteelDesign,   Res.string.home_steel, Res.string.home_steel_sub, listOf("ECP 205", "AISC", "SBC 306"), Color(0xFF455A64), Icons.Default.Build),
    DesignHubItem(AppScreen.QualityEngineer, Res.string.home_quality_engineer, Res.string.home_quality_engineer_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF2E7D32), Icons.Default.Verified),
    DesignHubItem(AppScreen.PostTensioned, Res.string.home_post_tensioned, Res.string.home_post_tensioned_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF00695C), Icons.Default.LinearScale),
    DesignHubItem(AppScreen.AdvancedDesign, Res.string.home_advanced_design, Res.string.home_advanced_design_sub, listOf("ECP", "ACI", "SBC"), Color(0xFF37474F), Icons.Default.Architecture),

)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignHubScreen(
    onNavigateTo: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val dimensions = MaterialTheme.dimens
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(Res.string.home_section_design_title), fontWeight = FontWeight.Bold) },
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
                    stringResource(Res.string.hub_design_choose),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            items(designHubItems) { item ->
                DesignHubCard(item = item, onClick = { onNavigateTo(item.screen.route) })
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun DesignHubCard(item: DesignHubItem, onClick: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.surface.luminance < 0.5f

    Card(
        onClick = onClick,
        modifier = Modifier.heightIn(min = MaterialTheme.dimens.hubCardMinHeight),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF1E1E30) else Color.White
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(item.accentColor.copy(alpha = 0.06f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(item.accentColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(item.icon, null, tint = item.accentColor, modifier = Modifier.size(22.dp))
                }
                Column {
                    AppText(
                        text = stringResource(item.titleRes),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        color = if (isDark) Color.White else Color(0xFF1A1A2E)
                    )
                    AppText(
                        text = stringResource(item.subtitleRes),
                        fontSize = 10.sp,
                        color = if (isDark) Color(0xFF9E9E9E) else Color(0xFF757575),
                        maxLines = 2,
                        lineHeight = 14.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 4.dp)) {
                        item.codes.forEach { code ->
                            Surface(
                                color = item.accentColor.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                AppText(code, fontSize = 8.sp, fontWeight = FontWeight.SemiBold,
                                    color = item.accentColor,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// Helper extension for luminance check
private val Color.luminance: Float
    get() = (red * 299 + green * 587 + blue * 114) / 1000f