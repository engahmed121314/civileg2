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

private data class MoreItem(
    val titleRes: org.jetbrains.compose.resources.StringResource,
    val subtitleRes: org.jetbrains.compose.resources.StringResource,
    val icon: ImageVector,
    val accentColor: Color,
    val route: String
)

private val moreItems = listOf(
    MoreItem(Res.string.nav_projects,    Res.string.more_projects_sub,    Icons.Default.Folder,     Color(0xFF1565C0), AppScreen.Projects.route),
    MoreItem(Res.string.nav_settings,    Res.string.more_settings_sub,    Icons.Default.Settings,   Color(0xFF37474F), AppScreen.Settings.route),
    MoreItem(Res.string.nav_inventory,   Res.string.more_inventory_sub,   Icons.Default.Inventory2, Color(0xFF2E7D32), AppScreen.Inventory.route),
    MoreItem(Res.string.home_frame,      Res.string.more_frame_sub,       Icons.Default.AccountTree,Color(0xFF1A237E), AppScreen.FrameAnalysis.route),
    MoreItem(Res.string.home_seismic,    Res.string.more_seismic_sub,     Icons.Default.Warning,    Color(0xFFBF360C), AppScreen.SeismicAnalysis.route)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreHubScreen(
    onNavigateTo: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val dimensions = MaterialTheme.dimens
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(Res.string.hub_more_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
                    }
                }
            )
        }
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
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
                    stringResource(Res.string.hub_more_management),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            items(moreItems) { item ->
                val isDark = MaterialTheme.colorScheme.surface.luminance < 0.5f
                val cardBg = if (isDark) Color(0xFF1E1E30) else Color.White

                Card(
                    onClick = { onNavigateTo(item.route) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(item.accentColor.copy(alpha = 0.04f))
                            .padding(dimensions.cardPadding),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(item.accentColor.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(item.icon, null, tint = item.accentColor, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            AppText(
                                text = stringResource(item.titleRes),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = if (isDark) Color.White else Color(0xFF1A1A2E)
                            )
                            AppText(
                                text = stringResource(item.subtitleRes),
                                fontSize = 11.sp,
                                color = if (isDark) Color(0xFF9E9E9E) else Color(0xFF757575)
                            )
                        }
                        Icon(
                            Icons.Default.ChevronRight,
                            null,
                            tint = if (isDark) Color(0xFF4A4A6A) else Color(0xFFBDBDBD),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

private val Color.luminance: Float
    get() = (red * 299 + green * 587 + blue * 114) / 1000f