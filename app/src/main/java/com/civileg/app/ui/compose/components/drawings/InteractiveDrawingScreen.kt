package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.R
import com.civileg.app.ui.components.AppText

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import com.civileg.app.ui.components.AppChoiceRow
import com.civileg.app.ui.theme.AppShape
import com.civileg.app.ui.theme.AppSurfaces
import com.civileg.app.utils.ComposeDrawingCaptureUtil

/**
 * Drawing wrapper that adds:
 * - View mode tabs (Elevation / Section / Plan / All)
 * - Info overlay with drawing title
 * - Dark card background
 * - Responsive height & layout for phone / tablet
 * - Device indicator badge (Phone/Tablet) for clarity
 * - Drawing scale factor display
 *
 * Used to wrap ProfessionalBeamDrawing, ProfessionalColumnDrawing, etc.
 */
@Composable
fun InteractiveDrawingScreen(
    title: String = stringResource(R.string.drawing_default_title),
    subtitle: String = stringResource(R.string.drawing_default_subtitle),
    viewModes: List<String> = emptyList(),
    selectedViewMode: Int = 0,
    onViewModeChanged: (Int) -> Unit = {},
    /**
     * False hides the view-mode row. For a page whose drawing is the exported sheet: the sheet already
     * carries every view the chips used to switch to, so a chip there would change nothing on the screen.
     */
    showViewModes: Boolean = true,
    drawingHeightDp: Int = 0, // 0 = auto from device
    onExportPdf: (() -> Unit)? = null,
    onExportDxf: (() -> Unit)? = null,
    designCode: DesignCode = DesignCode.ECP,
    modifier: Modifier = Modifier,
    /**
     * True draws the card the pages carry today: a scrollable tab row, a radius that grows with the device and a
     * shadow. False draws the approved card: the chip row, the one 12 radius and no shadow.
     *
     * It defaults to true so this file landing changes no screen; a page passes false in its own patch, with its
     * own screenshot, and when the last page has passed false this parameter and the legacy branch are deleted.
     */
    legacyChrome: Boolean = true,
    /**
     * The layer the PDF export records into. When this and [captureContent] are both set, the card renders the
     * invisible capture area itself, so a page stops carrying its own copy of it.
     */
    captureLayer: GraphicsLayer? = null,
    captureWidthPx: Int = 0,
    captureHeightPx: Int = 0,
    /**
     * What the export records. This is not [drawingContent]: the export is the sheet with every view on it, while
     * the screen shows the view the chips are on.
     */
    captureContent: (@Composable () -> Unit)? = null,
    drawingContent: @Composable () -> Unit
) {
    // ── InputGuard: validate title/subtitle are not blank ────────────────
    InputGuard.notBlank("title", title)
    InputGuard.notBlank("subtitle", subtitle)

    // ── Responsive config ───────────────────────────────────────────────
    val cfg = drawingDimensionsConfig()

    // ── Code-reference annotation ──────────────────────────────────────────
    val codeLabel = designCode.version

    var showInfo by remember { mutableStateOf(false) }

    val resolvedViewModes = if (viewModes.isEmpty()) listOf(
        stringResource(R.string.drawing_view_all),
        stringResource(R.string.drawing_view_longitudinal),
        stringResource(R.string.drawing_view_cross_section),
        stringResource(R.string.drawing_view_plan)
    ) else viewModes

    // Responsive drawing height: use explicit if provided, else from config
    val resolvedHeightDp = if (drawingHeightDp > 0) drawingHeightDp else cfg.interactiveScreenHeightDp

    // Responsive padding & font sizes
    val toolbarHPadding = if (cfg.isTablet) 16.dp else 12.dp
    val toolbarVPadding = if (cfg.isTablet) 10.dp else 8.dp
    val titleFontSize = if (cfg.isTablet) 16.sp else 14.sp
    val subtitleFontSize = if (cfg.isTablet) 11.sp else 10.sp
    val tabFontSize = if (cfg.isTablet) 13.sp else 12.sp
    val iconSize = if (cfg.isTablet) 24.dp else 20.dp
    val buttonSize = if (cfg.isTablet) 36.dp else 32.dp
    val infoFontSize = if (cfg.isTablet) 13.sp else 12.sp
    val cardRadius = if (cfg.isLargeTablet) 20.dp else if (cfg.isTablet) 18.dp else 16.dp
    val cardElevation = if (cfg.isTablet) 6.dp else 4.dp

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = AppSurfaces.drawingCard
        ),
        shape = if (legacyChrome) RoundedCornerShape(cardRadius) else AppShape.input,
        elevation = if (legacyChrome) {
            CardDefaults.cardElevation(cardElevation)
        } else {
            CardDefaults.cardElevation()
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top toolbar
            DrawingToolbar(
                title = title,
                subtitle = subtitle,
                onToggleInfo = { showInfo = !showInfo },
                showInfo = showInfo,
                onExportPdf = onExportPdf,
                onExportDxf = onExportDxf,
                hPadding = toolbarHPadding,
                vPadding = toolbarVPadding,
                titleFontSize = titleFontSize,
                subtitleFontSize = subtitleFontSize,
                iconSize = iconSize,
                buttonSize = buttonSize
            )

            // View mode tabs
            if (showViewModes && resolvedViewModes.size > 1) {
                if (legacyChrome) {
                    Surface(
                        color = Color(0x22FFFFFF),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ScrollableTabRow(
                            selectedTabIndex = selectedViewMode,
                            containerColor = Color.Transparent,
                            contentColor = Color.White,
                            edgePadding = if (cfg.isTablet) 24.dp else 16.dp,
                            divider = {},
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            resolvedViewModes.forEachIndexed { index, mode ->
                                Tab(
                                    selected = selectedViewMode == index,
                                    onClick = { onViewModeChanged(index) },
                                    text = {
                                        AppText(
                                            mode,
                                            fontSize = tabFontSize,
                                            color = if (selectedViewMode == index)
                                                Color(0xFF4A90D9) else Color(0xAAFFFFFF)
                                        )
                                    }
                                )
                            }
                        }
                    }
                } else {
                    AppChoiceRow(
                        options = resolvedViewModes.indices.toList(),
                        selected = selectedViewMode,
                        label = { resolvedViewModes[it] },
                        onSelect = onViewModeChanged,
                        modifier = Modifier.padding(
                            horizontal = if (cfg.isTablet) 16.dp else 12.dp,
                            vertical = 4.dp
                        )
                    )
                }
            }

            // Drawing area — uses responsive height for phone/tablet compatibility
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(resolvedHeightDp.dp)
                    .background(AppSurfaces.drawingCard)
            ) {
                drawingContent()
            }

            // The invisible capture area for the export: the drawing at the exported view, not the one on screen.
            if (captureLayer != null && captureContent != null) {
                ComposeDrawingCaptureUtil.DrawingCaptureArea(
                    captureLayer = captureLayer,
                    widthPx = captureWidthPx,
                    heightPx = captureHeightPx
                ) {
                    Box(modifier = Modifier.background(AppSurfaces.drawingCard)) {
                        captureContent()
                    }
                }
            }

            // Info overlay with more detail on tablets
            if (showInfo) {
                Surface(
                    color = Color(0xCC000000),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(if (cfg.isTablet) 16.dp else 12.dp),
                        verticalArrangement = Arrangement.spacedBy(if (cfg.isTablet) 6.dp else 4.dp)
                    ) {
                        InfoRow(stringResource(R.string.drawing_info_title), title, infoFontSize)
                        InfoRow(stringResource(R.string.drawing_info_type), subtitle, infoFontSize)
                        InfoRow(stringResource(R.string.drawing_info_code), codeLabel, infoFontSize)
                        InfoRow(stringResource(R.string.drawing_info_device), stringResource(if (cfg.isTablet) R.string.drawing_device_tablet else R.string.drawing_device_phone), infoFontSize)
                        InfoRow(stringResource(R.string.drawing_info_scale), String.format("%.1fx", cfg.deviceScale), infoFontSize)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawingToolbar(
    title: String,
    subtitle: String,
    onToggleInfo: () -> Unit,
    showInfo: Boolean,
    onExportPdf: (() -> Unit)? = null,
    onExportDxf: (() -> Unit)? = null,
    hPadding: Dp = 12.dp,
    vPadding: Dp = 8.dp,
    titleFontSize: TextUnit = 14.sp,
    subtitleFontSize: TextUnit = 10.sp,
    iconSize: Dp = 20.dp,
    buttonSize: Dp = 32.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = hPadding, vertical = vPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.Draw,
                contentDescription = null,
                tint = Color(0xFF4A90D9),
                modifier = Modifier.size(iconSize)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                AppText(
                    title,
                    color = Color.White,
                    fontSize = titleFontSize,
                    style = MaterialTheme.typography.titleSmall
                )
                AppText(
                    subtitle,
                    color = Color(0xAAFFFFFF),
                    fontSize = subtitleFontSize
                )
            }
        }

        Row {
            // DXF (CAD) export button — restores the standalone CAD drawing export
            if (onExportDxf != null) {
                TextButton(
                    onClick = onExportDxf,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(buttonSize)
                ) {
                    Icon(
                        Icons.Default.Architecture,
                        contentDescription = stringResource(R.string.drawing_export_dxf_desc),
                        tint = Color(0xFFFFB300),
                        modifier = Modifier.size((iconSize.value * 0.9f).dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    AppText(
                        stringResource(R.string.drawing_dxf_label),
                        color = Color(0xFFFFB300),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            // PDF Export button
            if (onExportPdf != null) {
                IconButton(onClick = onExportPdf, modifier = Modifier.size(buttonSize)) {
                    Icon(
                        Icons.Default.PictureAsPdf,
                        contentDescription = stringResource(R.string.drawing_export_pdf_desc),
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size((iconSize.value * 0.9f).dp)
                    )
                }
            }
            // Info toggle
            IconButton(onClick = onToggleInfo, modifier = Modifier.size(buttonSize)) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = stringResource(R.string.drawing_info_desc),
                    tint = if (showInfo) Color(0xFF4A90D9) else Color.White,
                    modifier = Modifier.size((iconSize.value * 0.9f).dp)
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, fontSize: androidx.compose.ui.unit.TextUnit = 12.sp) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AppText(label, color = Color(0xAAFFFFFF), fontSize = fontSize)
        AppText(value, color = Color.White, fontSize = fontSize)
    }
}
}
