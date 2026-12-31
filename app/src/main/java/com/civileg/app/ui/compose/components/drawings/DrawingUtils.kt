package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.theme.LocalIsDarkTheme
import com.civileg.app.ui.theme.PremiumColorsDark
import com.civileg.app.ui.theme.PremiumColorsLight

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt


// ============================================================================
// CRASH-SAFE COERCE
// ============================================================================

/**
 * coerceIn whose upper bound is derived from canvas size or scaled geometry.
 * A computed maximum (panel width, scaled span, zone height, ...) can fall
 * below the fixed readable minimum on tiny or degenerate canvases, and
 * coerceIn then throws IllegalArgumentException (empty range), crashing the
 * whole frame. Prefer the readable minimum over crashing: when max < min the
 * value is clamped to min.
 */
fun Float.coerceInMin(min: Float, max: Float): Float =
    this.coerceIn(min, maxOf(min, max))


/** Px threshold below which a canvas cannot hold a truthful engineering drawing. */
private const val MIN_DRAWABLE_PX = 96f

/**
 * True when this canvas is too small for a truthful drawing: below the
 * threshold a drawing would have to distort engineering geometry to fit,
 * so callers omit the drawing entirely instead of rendering a false image.
 */
fun DrawScope.isDegenerateForDrawing(): Boolean =
    size.width < MIN_DRAWABLE_PX || size.height < MIN_DRAWABLE_PX

/** Double overload of [coerceInMin]. */
fun Double.coerceInMin(min: Double, max: Double): Double =
    this.coerceIn(min, maxOf(min, max))

// ============================================================================
// RESPONSIVE DRAWING DIMENSIONS CONFIG
// ============================================================================

/**
 * Device-aware drawing dimension configuration.
 * Provides scaled values for text sizes, margins, stroke widths, and layout zones
 * based on screen size (phone vs tablet).
 *
 * Usage: `val cfg = drawingDimensionsConfig()` inside a @Composable,
 * then pass `cfg.dimTextSize` instead of hardcoded `9f * density`.
 */
data class DrawingDimensionsConfig(
    /** Screen width in pixels */
    val screenWidthPx: Float,
    /** Screen height in pixels */
    val screenHeightPx: Float,
    /** Screen density (for dp→px) */
    val density: Float,
    /** True if device is tablet (sw ≥ 600dp) */
    val isTablet: Boolean,
    /** True if device is large tablet (sw ≥ 720dp) */
    val isLargeTablet: Boolean,

    // ── Text sizes (in px, already scaled by density) ──
    /** Dimension label text size (e.g. "L=1200mm") */
    val dimTextSize: Float,
    /** Small annotation text (e.g. bar marks, cover labels) */
    val annotationTextSmall: Float,
    /** Header/title text size */
    val headerTextSize: Float,
    /** Table cell text size */
    val tableTextSize: Float,
    /** Section label text size (e.g. "PLAN", "SECTION A-A") */
    val sectionLabelTextSize: Float,
    /** Force/value label text size */
    val valueLabelTextSize: Float,

    // ── Stroke widths ──
    /** Default line stroke */
    val strokeDefault: Float,
    /** Bold outline stroke */
    val strokeBold: Float,
    /** Rebar line stroke */
    val strokeRebar: Float,
    /** Dimension line stroke */
    val strokeDimension: Float,
    /** Table border stroke */
    val strokeTable: Float,

    // ── Spacing & margins ──
    /** Drawing margin from canvas edge */
    val margin: Float,
    /** Header height */
    val headerHeight: Float,
    /** Dimension extension line length */
    val dimExtLen: Float,
    /** Dimension arrow size */
    val dimArrowSize: Float,
    /** Dimension line offset from measured feature */
    val dimOffset: Float,
    /** Hatch pattern spacing */
    val hatchSpacing: Float,
    /** Table row height */
    val tableRowHeight: Float,
    /** Table header height */
    val tableHeaderHeight: Float,
    /** Section gap (vertical gap between drawing sections) */
    val sectionGap: Float,
    /** Rebar circle minimum radius */
    val rebarMinRadius: Float,
    /** Cover dimension offset px */
    val coverDimOffset: Float,
    /** Title block width */
    val titleBlockWidth: Float,
    /** Title block height */
    val titleBlockHeight: Float,

    // ── Layout zone proportions ──
    /** Plan view height fraction in "All" viewMode */
    val planHeightFraction: Float,
    /** Section view height fraction in "All" viewMode */
    val sectionHeightFraction: Float,
    /** Table height fraction in "All" viewMode */
    val tableHeightFraction: Float,
    /** Drawing area height in dp */
    val drawingAreaHeightDp: Int,
    /** Interactive drawing screen height in dp */
    val interactiveScreenHeightDp: Int,

    // ── Scale helpers ──
    /** Multiplier for phone (1.0) or tablet (1.3-1.6) to enlarge features */
    val deviceScale: Float
) {
    companion object {
        /**
         * Create config from screen metrics.
         * @param widthPx canvas/screen width in pixels
         * @param heightPx canvas/screen height in pixels
         * @param density screen density
         * @param screenWidthDp shortest width in dp (used for tablet detection)
         */
        fun fromMetrics(
            widthPx: Float, heightPx: Float,
            density: Float, screenWidthDp: Float
        ): DrawingDimensionsConfig {
            val isTablet = screenWidthDp >= 600f
            val isLargeTablet = screenWidthDp >= 720f
            val deviceScale = when {
                isLargeTablet -> 1.6f
                isTablet -> 1.3f
                else -> 1.0f
            }
            val sp = density // shortcut

            return DrawingDimensionsConfig(
                screenWidthPx = widthPx,
                screenHeightPx = heightPx,
                density = density,
                isTablet = isTablet,
                isLargeTablet = isLargeTablet,
                // Text sizes
                dimTextSize = (if (isLargeTablet) 12f else if (isTablet) 11f else 10f) * sp,
                annotationTextSmall = (if (isLargeTablet) 10f else if (isTablet) 9f else 8.5f) * sp,
                headerTextSize = (if (isLargeTablet) 16f else if (isTablet) 15f else 14f) * sp,
                tableTextSize = (if (isLargeTablet) 12f else if (isTablet) 11f else 10f) * sp,
                sectionLabelTextSize = (if (isLargeTablet) 12f else if (isTablet) 11f else 10.5f) * sp,
                valueLabelTextSize = (if (isLargeTablet) 11f else if (isTablet) 10f else 9f) * sp,
                // Stroke widths
                strokeDefault = if (isTablet) 1.8f else 1.2f,
                strokeBold = if (isTablet) 3.8f else 2.8f,
                strokeRebar = if (isTablet) 2.5f else 2.0f,
                strokeDimension = if (isTablet) 2.0f else 1.6f,
                strokeTable = if (isTablet) 2.2f else 1.6f,
                // Spacing
                margin = if (isLargeTablet) 40f else if (isTablet) 35f else 30f,
                headerHeight = if (isTablet) 48f else 40f,
                dimExtLen = if (isTablet) 10f else 8f,
                dimArrowSize = if (isTablet) 5f else 4f,
                dimOffset = if (isTablet) 24f else 20f,
                hatchSpacing = if (isTablet) 14f else 12f,
                tableRowHeight = if (isTablet) 26f else 22f,
                tableHeaderHeight = if (isTablet) 30f else 26f,
                sectionGap = if (isTablet) heightPx/2f * 0.025f else heightPx/2f * 0.02f,
                rebarMinRadius = if (isTablet) 4f else 3f,
                coverDimOffset = if (isTablet) 20f else 14f,
                titleBlockWidth = if (isTablet) 200f else 160f,
                titleBlockHeight = if (isTablet) 52f else 44f,
                // Layout fractions
                planHeightFraction = 0.35f,
                sectionHeightFraction = 0.28f,
                tableHeightFraction = 0.22f,
                drawingAreaHeightDp = if (isLargeTablet) 800 else if (isTablet) 700 else 600,
                interactiveScreenHeightDp = if (isLargeTablet) 850 else if (isTablet) 750 else 620,
                deviceScale = deviceScale
            )
        }

        /** Default phone config (fallback when metrics unavailable) */
        val Default = fromMetrics(1080f, 1920f, 2.75f, 360f)
    }
}

/**
 * Composable that provides a [DrawingDimensionsConfig] based on the current
 * screen configuration. Must be called from a @Composable context.
 */
@Composable
fun drawingDimensionsConfig(): DrawingDimensionsConfig {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val screenWidthDp = configuration.smallestScreenWidthDp.toFloat()
    val widthPx = configuration.screenWidthDp.toFloat() * density
    val heightPx = configuration.screenHeightDp.toFloat() * density
    return DrawingDimensionsConfig.fromMetrics(widthPx, heightPx, density, screenWidthDp)
}

// ============================================================================
// SHARED COLOR PALETTE (defaults — not theme-aware)
// ============================================================================

/** Static color defaults used by non-theme-aware drawings (Beam, Column, etc.). */
object DrawingColorDefaults {
    val RebarBlue = Color(0xFF4A90D9)
    val TopRebarBlue = Color(0xFF7EC8E3)
    val StirrupPurple = Color(0xFF9B59B6)
    val SecondaryRed = Color(0xFFE74C3C)
    val ConcreteGray = Color(0xFF6B6B6B)
    val ConcreteTopGray = Color(0xFF8A8A8A)
    val ConcreteSideGray = Color(0xFF505050)
    val StressPink = Color(0xFFE91E8C)
    val DimensionWhite = Color(0xFF38BDF8)
    val ExtensionGray = Color(0xFFAAAAAA)
    val TableHeaderBg = Color(0x33FFFFFF)
    val TableRowAlt = Color(0x1AFFFFFF)
    val DevLengthColor = Color(0xFF4A90D9)
    val LapSpliceColor = Color(0xFFE74C3C)
    val SupportColor = Color(0xFFCCCCCC)
    val HatchColor = Color(0x99AAAAAA)
    val SoilBrown = Color(0xFF8B6914)
    val WaterBlue = Color(0xFF3498DB)
    val SafeGreen = Color(0xFF2ECC71)
    val UnsafeRed = Color(0xFFE74C3C)
    val WarningOrange = Color(0xFFF39C12)
    val AccentCyan = Color(0xFF00BCD4)
    val ConcreteFill = Color(0xFF3D3D3D)
    val GridLine = Color(0x33FFFFFF)
    val SectionLine = Color(0xFFE74C3C)
    val CenterLine = Color(0x4488FF88)
}

// ============================================================================
// THEME-AWARE DRAWING COLORS (data class with light/dark variants)
// ============================================================================

/**
 * Theme-aware color palette for professional engineering drawings.
 * Provides light and dark variants for all colors so drawings adapt
 * to the system theme at runtime.
 *
 * Obtain the correct palette via the [drawingColors] composable function.
 */
data class DrawingColors(
    // ── The sheet the drawing is painted on (§12.5). Every drawn text/line is
    //    checked against this, not against the theme surface behind the canvas. ──
    val paper: Color = PremiumColorsLight.paper,
    // ── Structural element colors (same in both themes for clarity) ──
    val rebarBlue: Color = Color(0xFF4A90D9),
    val topRebarBlue: Color = Color(0xFF7EC8E3),
    val stirrupPurple: Color = Color(0xFF9B59B6),
    val secondaryRed: Color = Color(0xFFE74C3C),
    val distBarGreen: Color = Color(0xFF2E7D32),
    // ── Concrete fills (theme-dependent) ──
    val concreteFill: Color = Color(0xFFE0E0E0),
    val concreteStroke: Color = Color(0xFF424242),
    val concreteGray: Color = Color(0xFF6B6B6B),
    val concreteTopGray: Color = Color(0xFF8A8A8A),
    val concreteSideGray: Color = Color(0xFF505050),
    val ribFill: Color = Color(0xFFBDBDBD),
    val dropFill: Color = Color(0xFFB0BEC5),
    val columnFill: Color = Color(0xFF616161),
    val planBackground: Color = Color(0xFF37474F),
    // ── Text colors (theme-dependent) ──
    val textPrimary: Color = Color(0xFF212121),
    val textSecondary: Color = Color(0xFF757575),
    val textOnHeader: Color = Color(0xFFFFFFFF),
    // ── Dimension lines (theme-dependent) ──
    val dimColor: Color = Color(0xFF6A1B9A),
    val dimLineColor: Color = Color(0xFF757575),
    val extensionGray: Color = Color(0xFFAAAAAA),
    // ── Hatch / pattern colors (theme-dependent) ──
    val hatchColor: Color = Color(0x60BDBDBD),
    // ── Table colors (theme-dependent) ──
    val tableHeaderBg: Color = Color(0xFF1A237E),
    val tableHeaderText: Color = Color(0xFFFFFFFF),
    val tableCellText: Color = Color(0xFF212121),
    val tableRowColor: Color = Color(0xFFFAFAFA),
    val tableRowAltColor: Color = Color(0xFFF5F5F5),
    val tableTitleBg: Color = Color(0xFF263238),
    val tableBorder: Color = Color(0xFF37474F),
    val tableRowBorder: Color = Color(0xFFBDBDBD),
    val tableColumnBorder: Color = Color(0xFF90A4AE),
    // ── Status colors (same in both themes) ──
    val safeGreen: Color = Color(0xFF2E7D32),
    val unsafeRed: Color = Color(0xFFC62828),
    val warningOrange: Color = Color(0xFFF39C12),
    // ── Utility colors (theme-dependent) ──
    val stripColor: Color = Color(0xFF757575),
    val shearPerimColor: Color = Color(0xFFE65100),
    val coverColor: Color = Color(0xFF2E7D32),
    val labelGray: Color = Color(0xFF757575),
    val sectionLineColor: Color = Color(0xFFC62828),
    val totalsGold: Color = Color(0xFFFFD700),
    // ── Force diagram / misc (same in both themes) ──
    val stressPink: Color = Color(0xFFE91E8C),
    val soilBrown: Color = Color(0xFF8B6914),
    val waterBlue: Color = Color(0xFF3498DB),
    val accentCyan: Color = Color(0xFF00BCD4),
    val centerLine: Color = Color(0x4488FF88),
    val gridLine: Color = Color(0x33FFFFFF),
    val sectionLine: Color = Color(0xFFE74C3C),
    val safeCheckGreen: Color = Color(0x33FFFFFF)
) {
    companion object {
        /** Light theme drawing palette */
        val Light = DrawingColors(
            paper = PremiumColorsLight.paper,
            concreteFill = Color(0xFFE0E0E0),
            concreteStroke = Color(0xFF424242),
            textPrimary = Color(0xFF212121),
            textSecondary = Color(0xFF757575),
            dimLineColor = Color(0xFF6A6A6A),
            extensionGray = Color(0xFF888888),
            hatchColor = Color(0x60BDBDBD),
            tableHeaderBg = Color(0xFF1A237E),
            tableHeaderText = Color(0xFFFFFFFF),
            tableCellText = Color(0xFF212121),
            tableRowColor = Color(0xFFFAFAFA),
            tableRowAltColor = Color(0xFFF5F5F5),
            tableTitleBg = Color(0xFF263238),
            tableBorder = Color(0xFF37474F),
            tableRowBorder = Color(0xFFBDBDBD),
            tableColumnBorder = Color(0xFF90A4AE),
            stripColor = Color(0xFF757575),
            labelGray = Color(0xFF757575),
            gridLine = Color(0x22000000),
            safeCheckGreen = Color(0x22000000),
            ribFill = Color(0xFFBDBDBD),
            dropFill = Color(0xFFB0BEC5),
            columnFill = Color(0xFF616161),
            planBackground = Color(0xFF37474F),
            // Light-surface legibility: pale cyan / pure orange were 1.87:1 and 2.19:1.
            topRebarBlue = Color(0xFF2C7FA6),
            shearPerimColor = Color(0xFFB23C00),
            warningOrange = Color(0xFFB45309)
        )

        /** Dark theme drawing palette */
        val Dark = DrawingColors(
            paper = PremiumColorsDark.paper,
            concreteFill = Color(0xFF2A2A2A),
            concreteStroke = Color(0xFF9E9E9E),
            textPrimary = Color(0xFFE0E0E0),
            textSecondary = Color(0xFFB0B0B0),
            dimLineColor = Color(0xFFBDBDBD),
            extensionGray = Color(0xFFAAAAAA),
            hatchColor = Color(0x50888888),
            tableHeaderBg = Color(0xFF283593),
            tableHeaderText = Color(0xFFFFFFFF),
            tableCellText = Color(0xFFE0E0E0),
            tableRowColor = Color(0xFF2C2C2C),
            tableRowAltColor = Color(0xFF333333),
            tableTitleBg = Color(0xFF37474F),
            tableBorder = Color(0xFF546E7A),
            tableRowBorder = Color(0xFF424242),
            tableColumnBorder = Color(0xFF546E7A),
            stripColor = Color(0xFF9E9E9E),
            labelGray = Color(0xFFB0B0B0),
            gridLine = Color(0x33FFFFFF),
            safeCheckGreen = Color(0x33FFFFFF),
            ribFill = Color(0xFF4A4A4A),
            dropFill = Color(0xFF455A64),
            columnFill = Color(0xFF424242),
            planBackground = Color(0xFF1E1E1E),
            // These inherited the light defaults (dark purple/green/red) and dropped to
            // 1.83:1–3.35:1 on the dark sheet. Lifted to the light tints of the same hues.
            dimColor = Color(0xFFCE93D8),
            coverColor = Color(0xFF66BB6A),
            sectionLineColor = Color(0xFFEF9A9A),
            safeGreen = Color(0xFF66BB6A),
            unsafeRed = Color(0xFFEF9A9A),
            shearPerimColor = Color(0xFFFFAB91)
        )
    }
}

/**
 * Returns the theme-appropriate [DrawingColors] palette.
 * Must be called from a @Composable context so it reacts to theme changes.
 */
@Composable
fun drawingColors(): DrawingColors =
    if (LocalIsDarkTheme.current) DrawingColors.Dark else DrawingColors.Light

// ============================================================================
// SHARED DRAWSCOPE EXTENSIONS
// ============================================================================

/**
 * Draw a horizontal dimension line with extension lines and centered text.
 * Extension lines extend 8px above/below, arrows at both ends, text centered.
 * @param cfg Optional responsive config — when provided, uses device-aware extLen/arrowSize/stroke.
 */
fun DrawScope.drawHorizontalDimension(
    x1: Float, x2: Float, y: Float,
    text: String,
    color: Color = DrawingColorDefaults.DimensionWhite,
    textSize: Float = 22f,
    offset: Float = 20f,  // how far below the measured points the dimension line sits
    cfg: DrawingDimensionsConfig? = null
) {
    val dimY = y + offset
    val extLen = cfg?.dimExtLen ?: 8f
    val arrowSize = cfg?.dimArrowSize ?: 4f
    val stroke = cfg?.strokeDimension ?: 1.5f

    // Extension lines
    drawLine(color, Offset(x1, y + 2f), Offset(x1, dimY + extLen), cfg?.strokeDefault?.coerceAtLeast(0.5f) ?: 1f)
    drawLine(color, Offset(x2, y + 2f), Offset(x2, dimY + extLen), cfg?.strokeDefault?.coerceAtLeast(0.5f) ?: 1f)

    // Dimension line
    drawLine(color, Offset(x1 + arrowSize, dimY), Offset(x2 - arrowSize, dimY), stroke)

    // Arrows (filled triangles)
    // Left arrow pointing left
    drawPath(
        path = Path().apply {
            moveTo(x1, dimY)
            lineTo(x1 + arrowSize * 2, dimY - arrowSize)
            lineTo(x1 + arrowSize * 2, dimY + arrowSize)
            close()
        },
        color = color
    )
    // Right arrow pointing right
    drawPath(
        path = Path().apply {
            moveTo(x2, dimY)
            lineTo(x2 - arrowSize * 2, dimY - arrowSize)
            lineTo(x2 - arrowSize * 2, dimY + arrowSize)
            close()
        },
        color = color
    )

    // Text centered
    val textX = (x1 + x2) / 2f
    drawTextAnnotated(text, textX, dimY + extLen + 2f, color, textSize, center = true)
}

/**
 * Draw a vertical dimension line with extension lines and centered text.
 * @param cfg Optional responsive config — when provided, uses device-aware extLen/arrowSize/stroke.
 */
fun DrawScope.drawVerticalDimension(
    y1: Float, y2: Float, x: Float,
    text: String,
    color: Color = DrawingColorDefaults.DimensionWhite,
    textSize: Float = 22f,
    offset: Float = 20f,
    cfg: DrawingDimensionsConfig? = null
) {
    val dimX = x + offset
    val extLen = cfg?.dimExtLen ?: 8f
    val arrowSize = cfg?.dimArrowSize ?: 4f
    val stroke = cfg?.strokeDimension ?: 1.5f

    // Extension lines
    drawLine(color, Offset(x + 2f, y1), Offset(dimX + extLen, y1), cfg?.strokeDefault?.coerceAtLeast(0.5f) ?: 1f)
    drawLine(color, Offset(x + 2f, y2), Offset(dimX + extLen, y2), cfg?.strokeDefault?.coerceAtLeast(0.5f) ?: 1f)

    // Dimension line
    drawLine(color, Offset(dimX, y1 + arrowSize), Offset(dimX, y2 - arrowSize), stroke)

    // Top arrow pointing up
    drawPath(
        path = Path().apply {
            moveTo(dimX, y1)
            lineTo(dimX - arrowSize, y1 + arrowSize * 2)
            lineTo(dimX + arrowSize, y1 + arrowSize * 2)
            close()
        },
        color = color
    )
    // Bottom arrow pointing down
    drawPath(
        path = Path().apply {
            moveTo(dimX, y2)
            lineTo(dimX - arrowSize, y2 - arrowSize * 2)
            lineTo(dimX + arrowSize, y2 - arrowSize * 2)
            close()
        },
        color = color
    )

    // Text centered (rotated 90°)
    val textY = (y1 + y2) / 2f
    drawTextAnnotated(
        text, dimX + extLen + 2f, textY, color, textSize,
        center = true, rotation = -90f
    )
}

/**
 * Draw engineering hatch pattern (diagonal lines for cut concrete/soil).
 * Uses native [clipRect] to ensure hatch lines stay 100% inside the specified area.
 */
fun DrawScope.drawHatchPattern(
    x: Float, y: Float, w: Float, h: Float,
    spacing: Float = 12f,
    angleDeg: Float = 45f,
    color: Color = DrawingColorDefaults.HatchColor
) {
    if (w <= 0f || h <= 0f) return
    clipRect(x, y, x + w, y + h) {
        val rad = Math.toRadians(angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val diag = sqrt((w * w + h * h).toDouble()).toFloat()
        val numLines = (diag / spacing).toInt() + 2
        for (i in -numLines..numLines) {
            val offset = i * spacing
            val x0 = x + offset * cosA
            val y0 = y + offset * sinA
            val dx = diag * sinA
            val dy = -diag * cosA
            drawLine(
                color = color,
                start = Offset(x0 - dx, y0 - dy),
                end = Offset(x0 + dx, y0 + dy),
                strokeWidth = 0.8f
            )
        }
    }
}

/**
 * Draw a rebar circle at the given position with optional label.
 */
fun DrawScope.drawRebarCircle(
    x: Float, y: Float, diameter: Float, scale: Float = 1f,
    color: Color = DrawingColorDefaults.RebarBlue,
    label: String? = null,
    labelColor: Color = DrawingColorDefaults.DimensionWhite,
    textSize: Float = 18f
) {
    val r = (diameter / 2f) * scale
    val actualR = maxOf(r, 3f) // minimum visible radius

    drawCircle(
        color = color,
        radius = actualR,
        center = Offset(x, y)
    )
    // Inner dot
    drawCircle(
        color = color.copy(alpha = 0.5f),
        radius = actualR * 0.35f,
        center = Offset(x, y)
    )

    if (label != null) {
        drawTextAnnotated(label, x + actualR + 3f, y - textSize / 3f, labelColor, textSize)
    }
}

/**
 * Draw a stirrup/tie rectangle with given cover offset.
 */
fun DrawScope.drawStirrupRect(
    x: Float, y: Float, w: Float, h: Float,
    color: Color = DrawingColorDefaults.StirrupPurple,
    strokeWidth: Float = 1.5f,
    cornerRadius: Float = 6f
) {
    drawRoundRect(
        color = color,
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(cornerRadius),
        style = Stroke(width = strokeWidth)
    )
}

/**
 * Draw a pin support triangle.
 */
fun DrawScope.drawPinSupport(
    x: Float, y: Float, size: Float = 20f,
    color: Color = DrawingColorDefaults.SupportColor
) {
    drawPath(
        path = Path().apply {
            moveTo(x - size / 2, y)
            lineTo(x + size / 2, y)
            lineTo(x, y + size)
            close()
        },
        color = color
    )
    // Ground line
    drawLine(color, Offset(x - size, y + size), Offset(x + size, y + size), 1.5f)
    // Hatch below ground
    for (i in 0..4) {
        val hx = x - size + i * size / 2f
        drawLine(color, Offset(hx, y + size), Offset(hx - 4f, y + size + 6f), 1f)
    }
}

/**
 * Draw a roller support triangle with circle.
 */
fun DrawScope.drawRollerSupport(
    x: Float, y: Float, size: Float = 20f,
    color: Color = DrawingColorDefaults.SupportColor
) {
    // Triangle
    drawPath(
        path = Path().apply {
            moveTo(x - size / 2, y)
            lineTo(x + size / 2, y)
            lineTo(x, y + size * 0.7f)
            close()
        },
        color = color
    )
    // Rollers
    val rollerY = y + size * 0.7f + 4f
    drawCircle(color = color, radius = 3f, center = Offset(x - 6f, rollerY))
    drawCircle(color = color, radius = 3f, center = Offset(x + 6f, rollerY))
    // Ground
    drawLine(color, Offset(x - size, rollerY + 4f), Offset(x + size, rollerY + 4f), 1.5f)
}

/**
 * Draw a fixed support (hatched wall).
 */
fun DrawScope.drawFixedSupport(
    x: Float, y: Float, width: Float = 15f, height: Float = 40f,
    color: Color = DrawingColorDefaults.SupportColor
) {
    drawRect(
        color = color.copy(alpha = 0.6f),
        topLeft = Offset(x, y),
        size = Size(width, height)
    )
    // Hatch lines
    for (i in 0 until (height / 6f).toInt()) {
        val hy = y + i * 6f
        drawLine(color, Offset(x, hy + 6f), Offset(x + width, hy), 1f)
    }
}

/**
 * Draw a dashed center line.
 */
fun DrawScope.drawCenterLine(
    x1: Float, y1: Float, x2: Float, y2: Float,
    color: Color = DrawingColorDefaults.CenterLine,
    strokeWidth: Float = 1f
) {
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 4f, 3f, 4f), 0f)
    drawLine(color, Offset(x1, y1), Offset(x2, y2), strokeWidth, pathEffect = dashEffect)
}

/**
 * Draw a section cut line with label (A-A, B-B, etc.).
 */
fun DrawScope.drawSectionCutLine(
    x1: Float, y1: Float, x2: Float, y2: Float,
    label: String = "A",
    color: Color = DrawingColorDefaults.SectionLine,
    circleRadius: Float = 12f,
    textSize: Float = 20f
) {
    drawLine(
        color = color,
        start = Offset(x1, y1),
        end = Offset(x2, y2),
        strokeWidth = 2f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 4f), 0f)
    )
    // Start circle with label
    drawCircle(color = color, radius = circleRadius, center = Offset(x1, y1))
    drawCircle(color = Color(0xFF1A1A1A), radius = circleRadius - 2f, center = Offset(x1, y1))
    drawTextAnnotated(label, x1, y1 - textSize / 3f, Color.White, textSize, center = true)
    // End circle with label
    drawCircle(color = color, radius = circleRadius, center = Offset(x2, y2))
    drawCircle(color = Color(0xFF1A1A1A), radius = circleRadius - 2f, center = Offset(x2, y2))
    drawTextAnnotated(label, x2, y2 - textSize / 3f, Color.White, textSize, center = true)
}

/**
 * Draw a simple table for reinforcement schedule.
 * @param x, y: top-left corner
 * @param colWidths: list of column widths
 * @param headers: list of header texts
 * @param rows: list of row string lists
 * @param rowHeight: height per row
 * @param headerHeight: header row height
 */
fun DrawScope.drawReinforcementTable(
    x: Float, y: Float,
    colWidths: List<Float>,
    headers: List<String>,
    rows: List<List<String>>,
    rowHeight: Float = 28f,
    headerHeight: Float = 32f,
    headerBg: Color = DrawingColorDefaults.TableHeaderBg,
    altRowBg: Color = DrawingColorDefaults.TableRowAlt,
    textColor: Color = DrawingColorDefaults.DimensionWhite,
    textSize: Float = 18f
) {
    val totalW = colWidths.sum()
    val totalH = headerHeight + rows.size * rowHeight

    // Background
    drawRect(Color(0x22FFFFFF), Offset(x, y), Size(totalW, totalH))

    // Header background
    drawRect(headerBg, Offset(x, y), Size(totalW, headerHeight))

    // Header text and dividers
    var cx = x
    headers.forEachIndexed { i, header ->
        if (i > 0) {
            drawLine(DrawingColorDefaults.ExtensionGray, Offset(cx, y), Offset(cx, y + totalH), 1f)
        }
        drawTextAnnotated(
            header, cx + colWidths[i] / 2f, y + headerHeight / 2f - textSize / 3f,
            textColor, textSize, center = true, bold = true
        )
        cx += colWidths[i]
    }

    // Rows
    rows.forEachIndexed { rowIdx, row ->
        val ry = y + headerHeight + rowIdx * rowHeight
        // Alternating row background
        if (rowIdx % 2 == 1) {
            drawRect(altRowBg, Offset(x, ry), Size(totalW, rowHeight))
        }
        // Row text
        cx = x
        row.forEachIndexed { colIdx, cell ->
            drawTextAnnotated(
                cell, cx + colWidths[colIdx] / 2f, ry + rowHeight / 2f - textSize / 3f,
                textColor, textSize, center = true
            )
            cx += colWidths[colIdx]
        }
        // Bottom divider
        drawLine(
            DrawingColorDefaults.ExtensionGray, Offset(x, ry + rowHeight),
            Offset(x + totalW, ry + rowHeight), 0.5f
        )
    }

    // Border
    drawRect(
        Color(0x66FFFFFF), Offset(x, y), Size(totalW, totalH),
        style = Stroke(1.5f)
    )
}

/**
 * Draw a bending moment or shear force diagram.
 * @param values: list of (x_ratio, value) pairs where x_ratio is 0..1 along span
 * @param spanStart, spanEnd: x coordinates in drawing space
 * @param baselineY: y coordinate for zero line
 * @param maxAbsValue: for scaling (maximum absolute value across all points)
 * @param positiveUp: true = positive values go up (moment), false = positive go down (shear convention)
 */
fun DrawScope.drawForceDiagram(
    values: List<Pair<Float, Float>>,
    spanStart: Float, spanEnd: Float,
    baselineY: Float,
    maxAbsValue: Float,
    positiveUp: Boolean = true,
    fillColor: Color = DrawingColorDefaults.StressPink.copy(alpha = 0.25f),
    lineColor: Color = DrawingColorDefaults.StressPink,
    strokeWidth: Float = 2f,
    label: String = "M (kN.m)"
) {
    if (values.isEmpty() || maxAbsValue < 0.001f) return

    val spanW = spanEnd - spanStart
    val maxH = 50f // max diagram height in px
    val scale = maxH / maxAbsValue

    // Build path
    val path = Path()
    values.forEachIndexed { i, (xr, value) ->
        val px = spanStart + xr * spanW
        val py = if (positiveUp) baselineY - value * scale else baselineY + value * scale
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }

    // Fill
    val fillPath = Path().apply {
        moveTo(spanStart, baselineY)
        values.forEach { (xr, value) ->
            val px = spanStart + xr * spanW
            val py = if (positiveUp) baselineY - value * scale else baselineY + value * scale
            lineTo(px, py)
        }
        lineTo(spanEnd, baselineY)
        close()
    }
    drawPath(fillPath, fillColor)
    drawPath(path, lineColor, style = Stroke(width = strokeWidth))

    // Baseline
    drawLine(
        DrawingColorDefaults.ExtensionGray,
        Offset(spanStart, baselineY),
        Offset(spanEnd, baselineY),
        1f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f)
    )

    // Label
    drawTextAnnotated(
        label, spanStart + spanW / 2f, baselineY - maxH - 14f,
        lineColor, 20f, center = true
    )

    // Max/min value annotations
    val maxEntry = values.maxByOrNull { it.second } ?: return
    val minEntry = values.minByOrNull { it.second } ?: return
    if (abs(maxEntry.second) > 0.01f) {
        val mx = spanStart + maxEntry.first * spanW
        val my = if (positiveUp) baselineY - maxEntry.second * scale
                 else baselineY + maxEntry.second * scale
        drawTextAnnotated(
            "%.1f".format(maxEntry.second), mx, my - 14f,
            lineColor, 16f, center = true
        )
    }
    if (abs(minEntry.second) > 0.01f && abs(minEntry.second - maxEntry.second) > 0.01f) {
        val mx = spanStart + minEntry.first * spanW
        val my = if (positiveUp) baselineY - minEntry.second * scale
                 else baselineY + minEntry.second * scale
        drawTextAnnotated(
            "%.1f".format(minEntry.second), mx, my + 4f,
            lineColor, 16f, center = true
        )
    }
}

/**
 * Draw text on native canvas with optional centering and rotation.
 * Uses Noto Sans Arabic font for Arabic text support.
 * For Arabic text, uses StaticLayout for proper BIDI reordering + HarfBuzz shaping.
 */
fun DrawScope.drawTextAnnotated(
    text: String,
    x: Float,
    y: Float,
    color: Color = DrawingColorDefaults.DimensionWhite,
    size: Float = 22f,
    center: Boolean = false,
    bold: Boolean = false,
    rotation: Float = 0f
) = drawTextAnnotatedStyled(text, x, y, color, size, center, bold, rotation)

/**
 * The same call with the parts a sheet's own type style needs: a typeface, a fake-bold flag and an optional
 * shadow. The Arabic path is not something a sheet opts out of by asking for a style: text with Arabic
 * characters still goes through the Arabic typeface and StaticLayout for reordering and shaping, whatever
 * [typeface] says, because a sheet that draws its labels in monospace still has to reorder an Arabic callout.
 */
fun DrawScope.drawTextAnnotatedStyled(
    text: String,
    x: Float,
    y: Float,
    color: Color = DrawingColorDefaults.DimensionWhite,
    size: Float = 22f,
    center: Boolean = false,
    bold: Boolean = false,
    rotation: Float = 0f,
    typeface: android.graphics.Typeface? = null,
    fakeBold: Boolean = false,
    shadowRadius: Float = 0f,
    shadowDx: Float = 0f,
    shadowDy: Float = 0f,
    shadowColor: Int = 0
) {
    if (text.isBlank()) return
    drawContext.canvas.nativeCanvas.apply {
        val hasArabic = text.any { it.code in 0x0600..0x06FF || it.code in 0xFB50..0xFEFF }

        if (!hasArabic || rotation != 0f) {
            // Latin-only or rotated text: use Canvas.drawText directly (faster)
            val paint = android.graphics.Paint().apply {
                this.color = color.toArgb()
                this.textSize = size
                this.isAntiAlias = true
                this.textAlign = if (center) android.graphics.Paint.Align.CENTER
                                 else android.graphics.Paint.Align.LEFT
                this.typeface = typeface ?: if (bold) {
                    android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                } else {
                    android.graphics.Typeface.SANS_SERIF
                }
                this.isFakeBoldText = fakeBold
                if (shadowRadius > 0f) {
                    this.setShadowLayer(shadowRadius, shadowDx, shadowDy, shadowColor)
                }
                // Try to use Arabic-supporting font for Arabic text
                if (hasArabic) {
                    this.typeface = try {
                        com.civileg.app.utils.ArabicFontProvider.getArabicTypeface(
                            com.civileg.app.CivilEGApplication.instance.applicationContext,
                            bold = bold || fakeBold
                        )
                    } catch (e: Exception) {
                        android.graphics.Typeface.SANS_SERIF
                    }
                }
            }

            if (rotation != 0f) {
                save()
                translate(x, y)
                rotate(rotation)
                drawText(text, 0f, 0f, paint)
                restore()
            } else {
                drawText(text, x, y, paint)
            }
            if (com.civileg.app.BuildConfig.DEBUG && CanvasTextRecorder.sink != null) {
                // The box the paint itself reports, not one recomputed from the caller's idea of the size: measureText
                // and the font metrics are what this draw call used. Rotated text is recorded unrotated, which is the
                // conservative direction - it can only over-report a stack, never hide one.
                val fm = paint.fontMetrics
                val w = paint.measureText(text)
                val left = if (center) x - w / 2f else x
                CanvasTextRecorder.record(left, y + fm.ascent, w, fm.descent - fm.ascent, text)
            }
        } else {
            // Arabic text: use StaticLayout for proper BIDI + shaping
            val tf = try {
                com.civileg.app.utils.ArabicFontProvider.getArabicTypeface(
                    com.civileg.app.CivilEGApplication.instance.applicationContext,
                    bold = bold || fakeBold
                )
            } catch (_: Exception) { null }
            val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color.toArgb()
                this.textSize = size
                this.isAntiAlias = true
                this.textAlign = if (center) android.graphics.Paint.Align.CENTER
                                 else android.graphics.Paint.Align.LEFT
                this.typeface = tf ?: android.graphics.Typeface.SANS_SERIF
                this.isFakeBoldText = fakeBold
                if (shadowRadius > 0f) {
                    this.setShadowLayer(shadowRadius, shadowDx, shadowDy, shadowColor)
                }
            }
            val canvasW = if (this.width > 0) this.width.toFloat() else 1000f
            val layoutWidth = if (center) {
                // For centered text, allow more space to avoid wrapping
                (canvasW * 0.9f).toInt().coerceAtLeast(100)
            } else {
                // Keep a right inset of about one em so right-aligned Arabic is not cut by the card edge.
                (canvasW - x - size * 1.2f).toInt().coerceAtLeast(100)
            }
            val layoutAlign = when {
                center -> android.text.Layout.Alignment.ALIGN_CENTER
                else -> android.text.Layout.Alignment.ALIGN_NORMAL
            }
            val sl = android.text.StaticLayout.Builder
                .obtain(text, 0, text.length, tp, layoutWidth)
                .setAlignment(layoutAlign)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .build()
            val drawX = when {
                center -> x - sl.width / 2f
                else -> x
            }
            val layoutTop = y - tp.ascent() - tp.descent() / 2f
            save()
            translate(drawX, layoutTop)
            sl.draw(this)
            restore()
            if (com.civileg.app.BuildConfig.DEBUG && CanvasTextRecorder.sink != null) {
                // The StaticLayout's own width and height, at the translation this draw used: the Arabic path reorders
                // and shapes the run, so its box is the layout's and not a measure of the source string.
                CanvasTextRecorder.record(drawX, layoutTop, sl.width.toFloat(), sl.height.toFloat(), text)
            }
        }
    }
}

/**
 * Draw a title block (drawing title box at bottom-right of engineering drawings).
 */
fun DrawScope.drawTitleBlock(
    x: Float, y: Float, width: Float, height: Float,
    projectName: String = "CivilEG",
    drawingTitle: String = "Structural Drawing",
    scale: String = "NTS",
    drawingNo: String = "1",
    color: Color = DrawingColorDefaults.DimensionWhite,
    borderColor: Color = DrawingColorDefaults.ExtensionGray
) {
    // Background
    drawRect(Color(0x11FFFFFF), Offset(x, y), Size(width, height))
    // Border
    drawRect(borderColor, Offset(x, y), Size(width, height), style = Stroke(1.5f))

    // Divider lines
    drawLine(
        borderColor, Offset(x, y + height * 0.33f),
        Offset(x + width, y + height * 0.33f), 1f
    )
    drawLine(
        borderColor, Offset(x, y + height * 0.66f),
        Offset(x + width, y + height * 0.66f), 1f
    )
    drawLine(
        borderColor, Offset(x + width * 0.4f, y),
        Offset(x + width * 0.4f, y + height), 1f
    )

    // Project name (top-left)
    drawTextAnnotated("Project:", x + 6f, y + height * 0.22f, color, 16f)
    drawTextAnnotated(
        projectName, x + width * 0.4f + 6f, y + height * 0.22f,
        color, 16f, bold = true
    )
    // Drawing title (middle)
    drawTextAnnotated("Title:", x + 6f, y + height * 0.55f, color, 16f)
    drawTextAnnotated(
        drawingTitle, x + width * 0.4f + 6f, y + height * 0.55f,
        color, 16f, bold = true
    )
    // Scale and drawing number (bottom)
    drawTextAnnotated("Scale: $scale", x + 6f, y + height * 0.88f, color, 14f)
    drawTextAnnotated(
        "No: $drawingNo", x + width * 0.4f + 6f, y + height * 0.88f,
        color, 14f
    )
}

/**
 * Draw a north arrow / drawing direction indicator.
 */
fun DrawScope.drawNorthArrow(
    x: Float, y: Float, size: Float = 24f,
    color: Color = DrawingColorDefaults.DimensionWhite
) {
    // Circle
    drawCircle(
        color = color, radius = size, center = Offset(x, y),
        style = Stroke(1f)
    )
    // Arrow up (N)
    drawPath(
        path = Path().apply {
            moveTo(x, y - size + 4f)
            lineTo(x - 5f, y - 4f)
            lineTo(x + 5f, y - 4f)
            close()
        },
        color = color
    )
    drawLine(color, Offset(x, y - 4f), Offset(x, y + size - 8f), 1.5f)
    drawTextAnnotated("N", x, y - size - 4f, color, 16f, center = true, bold = true)
}

// ============================================================================
// PROFESSIONAL SECTION & ZONE UTILITIES (Responsive)
// ============================================================================

/**
 * Draw a horizontal section separator with centered label.
 * Used to visually divide drawing zones (Elevation / Section / Table / Plan).
 *
 * @param y Y position of the separator line
 * @param width Total width of the separator
 * @param label Section label text (e.g. "SECTION A-A", "PLAN VIEW", "TABLE")
 * @param cfg Responsive config for text size and stroke
 * @param color Line and text color
 */
fun DrawScope.drawSectionSeparator(
    y: Float,
    width: Float,
    label: String,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.ExtensionGray,
    labelBgColor: Color = Color(0xFF1A1A2E)
) {
    val labelSize = cfg.sectionLabelTextSize
    val strokeW = cfg.strokeDefault

    // Full-width thin line
    drawLine(
        color = color,
        start = Offset(0f, y),
        end = Offset(width, y),
        strokeWidth = strokeW,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 3f), 0f)
    )

    // Label centered with background pill
    if (label.isNotBlank()) {
        val centerX = width / 2f
        // Estimate text width (rough: 0.6 * textSize per char)
        val textWidth = label.length * labelSize * 0.55f
        val pillW = textWidth + cfg.margin * 0.8f
        val pillH = labelSize * 1.6f

        // Pill background
        drawRoundRect(
            color = labelBgColor,
            topLeft = Offset(centerX - pillW / 2f, y - pillH / 2f),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH * 0.3f)
        )
        // Label text
        drawTextAnnotated(
            label, centerX, y + labelSize * 0.35f,
            color, labelSize, center = true, bold = true
        )
    }
}

/**
 * Draw a zone/section label badge in the top-left corner of a drawing zone.
 * Used to clearly identify each section for phone/tablet users.
 *
 * @param x, y Top-left corner of the zone
 * @param label Zone label (e.g. "ELEVATION", "PLAN", "CROSS SECTION")
 * @param cfg Responsive config
 */
fun DrawScope.drawZoneLabel(
    x: Float, y: Float,
    label: String,
    cfg: DrawingDimensionsConfig,
    accentColor: Color = DrawingColorDefaults.AccentCyan,
    bgColor: Color = Color(0xCC1A1A2E)
) {
    val textSize = cfg.annotationTextSmall
    val padding = cfg.margin * 0.2f
    val textWidth = label.length * textSize * 0.55f
    val badgeW = textWidth + padding * 2f
    val badgeH = textSize * 1.5f + padding

    // Badge background
    drawRoundRect(
        color = bgColor,
        topLeft = Offset(x, y),
        size = Size(badgeW, badgeH),
        cornerRadius = CornerRadius(badgeH * 0.2f)
    )
    // Accent left stripe
    drawRect(
        color = accentColor,
        topLeft = Offset(x, y),
        size = Size(2.5f * cfg.strokeDefault, badgeH)
    )
    // Label text
    drawTextAnnotated(
        label, x + padding + 2.5f * cfg.strokeDefault, y + badgeH * 0.72f,
        accentColor, textSize, bold = true
    )
}

/**
 * Draw a scale bar indicating drawing scale.
 * Essential for phone/tablet users to understand proportions.
 *
 * @param x, y Position of the scale bar
 * @param scale Drawing scale factor (e.g. 0.01 means 1px = 100mm)
 * @param realLengthMm Real length represented by the bar in mm
 * @param cfg Responsive config
 */
fun DrawScope.drawScaleBar(
    x: Float, y: Float,
    scale: Float,
    realLengthMm: Float = 1000f, // default: 1m
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.DimensionWhite
) {
    val barLengthPx = realLengthMm * scale
    val textSize = cfg.annotationTextSmall
    val tickH = cfg.dimArrowSize * 1.5f
    val stroke = cfg.strokeDefault

    // Main bar line
    drawLine(color, Offset(x, y), Offset(x + barLengthPx, y), stroke)

    // Left tick
    drawLine(color, Offset(x, y - tickH), Offset(x, y + tickH), stroke)
    // Right tick
    drawLine(color, Offset(x + barLengthPx, y - tickH), Offset(x + barLengthPx, y + tickH), stroke)
    // Mid tick
    drawLine(color, Offset(x + barLengthPx / 2f, y - tickH * 0.6f), Offset(x + barLengthPx / 2f, y + tickH * 0.6f), stroke * 0.7f)

    // Fill left half with alternating pattern
    val segW = barLengthPx / 4f
    for (i in 0 until 4) {
        if (i % 2 == 0) {
            drawRect(
                color = color.copy(alpha = 0.35f),
                topLeft = Offset(x + i * segW, y - tickH * 0.4f),
                size = Size(segW, tickH * 0.8f)
            )
        }
    }

    // Scale text
    val label = if (realLengthMm >= 1000f) {
        "${(realLengthMm / 1000f).roundToInt()}m"
    } else {
        "${realLengthMm.roundToInt()}mm"
    }
    drawTextAnnotated(label, x + barLengthPx / 2f, y + tickH + textSize, color, textSize, center = true)

    // "SCALE" label above
    drawTextAnnotated("SCALE", x + barLengthPx / 2f, y - tickH - textSize * 0.3f, color.copy(alpha = 0.6f), textSize * 0.7f, center = true)
}

private fun Float.roundToInt(): Int = kotlin.math.round(this).toInt()
private fun Double.roundToInt(): Int = kotlin.math.round(this).toInt()

/**
 * Draw a combined/merged section indicator.
 * When multiple sections are shown together, this marks the boundary
 * and labels which sections are combined in this view.
 *
 * @param y Y position of the separator
 * @param width Total width
 * @param sections List of section names being combined (e.g. listOf("Elevation", "Section"))
 * @param cfg Responsive config
 */
fun DrawScope.drawCombinedSectionLabel(
    y: Float,
    width: Float,
    sections: List<String>,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.AccentCyan
) {
    if (sections.size < 2) return

    val textSize = cfg.annotationTextSmall
    val combinedLabel = sections.joinToString(" + ")
    val fullLabel = "[$combinedLabel]"

    // Bracket lines
    val bracketH = textSize * 0.6f
    val bracketW = width * 0.12f
    val centerX = width / 2f

    // Left bracket
    drawLine(color, Offset(centerX - bracketW, y - bracketH), Offset(centerX - bracketW, y + bracketH), cfg.strokeDefault)
    drawLine(color, Offset(centerX - bracketW, y - bracketH), Offset(centerX - bracketW + 4f, y - bracketH), cfg.strokeDefault)
    drawLine(color, Offset(centerX - bracketW, y + bracketH), Offset(centerX - bracketW + 4f, y + bracketH), cfg.strokeDefault)

    // Right bracket
    drawLine(color, Offset(centerX + bracketW, y - bracketH), Offset(centerX + bracketW, y + bracketH), cfg.strokeDefault)
    drawLine(color, Offset(centerX + bracketW, y - bracketH), Offset(centerX + bracketW - 4f, y - bracketH), cfg.strokeDefault)
    drawLine(color, Offset(centerX + bracketW, y + bracketH), Offset(centerX + bracketW - 4f, y + bracketH), cfg.strokeDefault)

    // Combined label
    drawTextAnnotated(fullLabel, centerX, y + textSize * 0.35f, color, textSize, center = true, bold = true)
}

/**
 * Draw responsive rebar circle using DrawingDimensionsConfig for minimum radius.
 */
fun DrawScope.drawResponsiveRebarCircle(
    x: Float, y: Float, diameter: Float, scale: Float = 1f,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.RebarBlue,
    label: String? = null,
    labelColor: Color = DrawingColorDefaults.DimensionWhite
) {
    val r = (diameter / 2f) * scale
    val actualR = maxOf(r, cfg.rebarMinRadius)

    drawCircle(
        color = color,
        radius = actualR,
        center = Offset(x, y)
    )
    // Inner dot
    drawCircle(
        color = color.copy(alpha = 0.5f),
        radius = actualR * 0.35f,
        center = Offset(x, y)
    )

    if (label != null) {
        drawTextAnnotated(label, x + actualR + 3f, y - cfg.annotationTextSmall / 3f, labelColor, cfg.annotationTextSmall)
    }
}

/**
 * Draw responsive reinforcement table using DrawingDimensionsConfig.
 * Ensures table is readable on both phone and tablet.
 */
fun DrawScope.drawResponsiveReinforcementTable(
    x: Float, y: Float,
    colWidths: List<Float>,
    headers: List<String>,
    rows: List<List<String>>,
    cfg: DrawingDimensionsConfig,
    headerBg: Color = DrawingColorDefaults.TableHeaderBg,
    altRowBg: Color = DrawingColorDefaults.TableRowAlt,
    textColor: Color = DrawingColorDefaults.DimensionWhite
) {
    val rowHeight = cfg.tableRowHeight
    val headerHeight = cfg.tableHeaderHeight
    val textSize = cfg.tableTextSize
    val totalW = colWidths.sum()
    val totalH = headerHeight + rows.size * rowHeight

    // Background
    drawRect(Color(0x22FFFFFF), Offset(x, y), Size(totalW, totalH))

    // Header background
    drawRect(headerBg, Offset(x, y), Size(totalW, headerHeight))

    // Header text and dividers
    var cx = x
    headers.forEachIndexed { i, header ->
        if (i > 0) {
            drawLine(DrawingColorDefaults.ExtensionGray, Offset(cx, y), Offset(cx, y + totalH), cfg.strokeTable * 0.5f)
        }
        drawTextAnnotated(
            header, cx + colWidths[i] / 2f, y + headerHeight / 2f - textSize / 3f,
            textColor, textSize, center = true, bold = true
        )
        cx += colWidths[i]
    }

    // Rows
    rows.forEachIndexed { rowIdx, row ->
        val ry = y + headerHeight + rowIdx * rowHeight
        // Alternating row background
        if (rowIdx % 2 == 1) {
            drawRect(altRowBg, Offset(x, ry), Size(totalW, rowHeight))
        }
        // Row text
        cx = x
        row.forEachIndexed { colIdx, cell ->
            drawTextAnnotated(
                cell, cx + colWidths[colIdx] / 2f, ry + rowHeight / 2f - textSize / 3f,
                textColor, textSize, center = true
            )
            cx += colWidths[colIdx]
        }
        // Bottom divider
        drawLine(
            DrawingColorDefaults.ExtensionGray, Offset(x, ry + rowHeight),
            Offset(x + totalW, ry + rowHeight), cfg.strokeTable * 0.3f
        )
    }

    // Border
    drawRect(
        Color(0x66FFFFFF), Offset(x, y), Size(totalW, totalH),
        style = Stroke(cfg.strokeTable)
    )
}

/**
 * Draw a responsive cover dimension annotation.
 * Shows concrete cover distance with proper offset for phone/tablet.
 */
fun DrawScope.drawCoverDimension(
    x: Float, y1: Float, y2: Float,
    coverValue: Double,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.SafeGreen
) {
    val offset = cfg.coverDimOffset
    val textSize = cfg.annotationTextSmall
    val coverText = "c=${coverValue.roundToInt()}mm"

    // Cover bracket
    drawLine(color, Offset(x, y1), Offset(x + offset, y1), cfg.strokeDefault)
    drawLine(color, Offset(x + offset, y1), Offset(x + offset, y2), cfg.strokeDefault)
    drawLine(color, Offset(x, y2), Offset(x + offset, y2), cfg.strokeDefault)

    // Cover text
    val midY = (y1 + y2) / 2f
    drawTextAnnotated(coverText, x + offset + 3f, midY + textSize / 3f, color, textSize)
}

/**
 * Draw a grid overlay for drawing alignment reference.
 * Very light grid that helps users understand proportions on different devices.
 */
fun DrawScope.drawAlignmentGrid(
    w: Float, h: Float,
    cfg: DrawingDimensionsConfig,
    gridSpacing: Float = 50f,
    color: Color = DrawingColorDefaults.GridLine
) {
    val spacing = gridSpacing * cfg.deviceScale
    var x = spacing
    while (x < w) {
        drawLine(color, Offset(x, 0f), Offset(x, h), cfg.strokeDefault * 0.3f)
        x += spacing
    }
    var y = spacing
    while (y < h) {
        drawLine(color, Offset(0f, y), Offset(w, y), cfg.strokeDefault * 0.3f)
        y += spacing
    }
}

/**
 * Draw a responsive title block with device-aware sizing.
 * Uses DrawingDimensionsConfig for width/height/text sizing.
 */
fun DrawScope.drawResponsiveTitleBlock(
    x: Float, y: Float,
    cfg: DrawingDimensionsConfig,
    projectName: String = "CivilEG",
    drawingTitle: String = "Structural Drawing",
    scale: String = "NTS",
    drawingNo: String = "1",
    designCode: String = "",
    color: Color = DrawingColorDefaults.DimensionWhite,
    borderColor: Color = DrawingColorDefaults.ExtensionGray
) {
    val width = cfg.titleBlockWidth
    val height = cfg.titleBlockHeight
    val smallText = cfg.annotationTextSmall
    val medText = cfg.annotationTextSmall * 1.15f

    // Background
    drawRect(Color(0x11FFFFFF), Offset(x, y), Size(width, height))
    // Border
    drawRect(borderColor, Offset(x, y), Size(width, height), style = Stroke(cfg.strokeTable))

    // Divider lines
    drawLine(borderColor, Offset(x, y + height * 0.33f), Offset(x + width, y + height * 0.33f), cfg.strokeDefault)
    drawLine(borderColor, Offset(x, y + height * 0.66f), Offset(x + width, y + height * 0.66f), cfg.strokeDefault)
    drawLine(borderColor, Offset(x + width * 0.35f, y), Offset(x + width * 0.35f, y + height), cfg.strokeDefault)

    // Project name (top-left)
    drawTextAnnotated("Project:", x + 4f, y + height * 0.22f, color, smallText)
    drawTextAnnotated(projectName, x + width * 0.35f + 4f, y + height * 0.22f, color, medText, bold = true)
    // Drawing title (middle)
    drawTextAnnotated("Title:", x + 4f, y + height * 0.55f, color, smallText)
    drawTextAnnotated(drawingTitle, x + width * 0.35f + 4f, y + height * 0.55f, color, medText, bold = true)
    // Scale, drawing number, code (bottom)
    drawTextAnnotated("Scale: $scale", x + 4f, y + height * 0.88f, color, smallText)
    val codeStr = if (designCode.isNotBlank()) " | $designCode" else ""
    drawTextAnnotated("No:$drawingNo$codeStr", x + width * 0.35f + 4f, y + height * 0.88f, color, smallText)
}
/**
 * Draw a compact result-summary strip above the title block.
 *
 * Shows the design status, utilization, code, number of passing checks,
 * concrete volume and steel weight, so a single exported sheet carries the
 * same information as the on-screen result card.
 */
fun DrawScope.drawResultSummaryStrip(
    summary: DrawingResultSummary,
    x: Float,
    y: Float,
    width: Float,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.DimensionWhite,
    borderColor: Color = DrawingColorDefaults.ExtensionGray,
    stacked: Boolean = false
) {
    val small = cfg.annotationTextSmall
    if (stacked) { drawStackedResultSummaryStrip(summary, x, y, width, cfg, color, borderColor); return }
    val rowHeight = small * 1.35f
    val height = rowHeight * 2f
    val statusColor = if (summary.listedChecksFailed || !summary.codeAcceptanceComplete) DrawingColorDefaults.UnsafeRed else if (summary.isSafe) DrawingColorDefaults.SafeGreen else DrawingColorDefaults.UnsafeRed
    val pad = small * 0.4f

    drawRect(Color(0x22FFFFFF), Offset(x, y), Size(width, height))
    drawRect(borderColor, Offset(x, y), Size(width, height), style = Stroke(cfg.strokeTable))
    drawLine(borderColor, Offset(x, y + rowHeight), Offset(x + width, y + rowHeight), cfg.strokeDefault)

    val status = if (summary.listedChecksFailed) "UNSAFE" else if (summary.acceptanceIncomplete) "UNVERIFIED" else if (summary.isSafe) "SAFE" else "UNSAFE"
    drawTextAnnotated("STATUS: $status", x + pad, y + small * 1.05f, statusColor, small, bold = true)
    drawTextAnnotated(
        summary.utilizationText ?: "UTIL: ${summary.utilizationPercent}",
        x + width * 0.32f, y + small * 1.05f, color, small
    )
    if (summary.designCodeLabel.isNotBlank()) {
        drawTextAnnotated(
            "CODE: ${summary.designCodeLabel}",
            x + width * 0.60f, y + small * 1.05f, color, small
        )
    }

    // Nov 29 rule: a check that is not computed is not counted or named on the sheet; the plain note carries it.
    val total = summary.safetyChecks.size - summary.notAssessedCheckCount - summary.informationalCheckCount
    val passed = total - summary.failedCheckCount
    val checks = if (total == 0) "CHECKS: N/A"
        else if (!summary.codeAcceptanceComplete) "CHECKS: $passed/$total PASS (LISTED ONLY)" else "CHECKS: $passed/$total PASS"
    drawTextAnnotated(checks, x + pad, y + rowHeight + small * 1.05f, color, small)
    drawTextAnnotated(
        "CONC: %.2f m3".format(summary.concreteVolume),
        x + width * 0.38f, y + rowHeight + small * 1.05f, color, small
    )
    // Only a figure whose own basis sentence describes a quantity is printed (DrawingResultSummary.steelIsQuantity);
    // an indicative ratio or a per-metre figure leaves this cell empty rather than printing as if it were a total.
    summary.steelLine?.let { steel ->
        drawTextAnnotated(steel, x + width * 0.67f, y + rowHeight + small * 1.05f, color, small)
    }

}

/**
 * Draw the sheet status strip and a north arrow directly above the title block.
 * Call once per drawing so every sheet is self-describing when exported to PDF.
 */
fun DrawScope.drawSheetAnnotations(
    x: Float,
    y: Float,
    cfg: DrawingDimensionsConfig,
    summary: DrawingResultSummary? = null,
    color: Color = DrawingColorDefaults.DimensionWhite,
    stackedSummary: Boolean = false
) {
    val blockWidth = cfg.titleBlockWidth
    val small = cfg.annotationTextSmall
    if (summary != null) {
        val stripY = if (stackedSummary) y - small * 1.35f * stackedSummaryStripRows(summary) - small * 0.4f else y - small * 2.7f
        // The notes go between the strip and the north arrow, and their height is MEASURED rather than allowed.
        // Six of the nine pages that can carry notes carry none on a clean design and several on a talkative one, so
        // one constant would leave a hole under the arrow on the first and clip the top of the sheet on the second,
        // on the same page depending on the input. The order from the title block upward stays strip, notes, arrow.
        val arrowGap = if (stackedSummary) small * 2.8f else small * 3.5f
        val topMargin = small * 1.2f
        val roomForNotes = (stripY - arrowGap - topMargin).coerceAtLeast(0f)
        val notesHeight = resultCodeNotesHeight(summary, blockWidth, cfg)
        val movedStripY = stripY - minOf(notesHeight, roomForNotes)
        // The notes are the only thing that gives way: drawn first in the band the strip and the arrow vacated, and
        // bounded so that a note which would not fit is not drawn at all and the block says how many did not fit.
        // Nothing clips at the top, and no sentence is cut to fit.
        drawResultCodeNotes(
            summary = summary,
            x = x,
            y = movedStripY,
            width = blockWidth,
            cfg = cfg,
            color = color,
            bottomLimit = stripY - small * 0.2f
        )
        drawResultSummaryStrip(
            summary = summary,
            x = x,
            y = movedStripY,
            width = blockWidth,
            cfg = cfg,
            color = color,
            stacked = stackedSummary
        )
        drawNorthArrow(
            x = x + blockWidth * 0.5f,
            y = movedStripY - arrowGap,
            size = small * 1.4f,
            color = color
        )
    } else {
        drawNorthArrow(
            x = x + blockWidth * 0.5f,
            y = y - small * 2.2f,
            size = small * 1.4f,
            color = color
        )
    }
}

/**
 * The result's own notes, printed on the sheet under the strip.
 *
 * Every note in [DrawingResultSummary.codeNotes] is drawn verbatim, in order, wrapped at the sheet width. Nothing is
 * composed here: the text is the result's, and a renderer that rewrote it would be a second author of a fact. Nothing
 * is cut here either - a wrapped note keeps every word, and a note that would run past the bottom of the sheet is not
 * drawn at all, with one line saying how many notes did not fit. A truncated clause reads as a complete one, which is
 * worse than an absent one.
 *
 * Called from the result strip itself rather than from each drawing, so a page cannot forget the notes: every sheet
 * that draws a summary strip draws its notes with it.
 */
fun DrawScope.drawResultCodeNotes(
    summary: DrawingResultSummary,
    x: Float,
    y: Float,
    width: Float,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.DimensionWhite,
    bottomLimit: Float = cfg.screenHeightPx - cfg.annotationTextSmall * 2f
): Float {
    val notes = summary.codeNotes.filter { it.isNotBlank() }
    val basis = sheetBasisLines(summary, width, cfg)
    if (notes.isEmpty() && basis.isEmpty()) return y
    val small = cfg.annotationTextSmall
    val lineHeight = small * 1.25f
    var cursor = y
    // The basis of the sheet comes first and is not part of the notes budget: a sheet that names a code must say what
    // of that name has been checked, and a note that did not fit must not take that sentence with it.
    for (lines in basis) {
        lines.forEach { line -> drawTextAnnotated(line, x + small * 0.4f, cursor + small * 0.95f, color, small, bold = false); cursor += lineHeight }
    }
    var printed = 0
    for (lines in codeNoteLines(summary, width, cfg)) {
        if (cursor + lineHeight * lines.size > bottomLimit) break
        lines.forEachIndexed { i, line ->
            drawTextAnnotated(line, x + small * 0.4f, cursor + small * 0.95f, color, small, bold = false)
            if (i < lines.size - 1) cursor += lineHeight
        }
        cursor += lineHeight
        printed++
    }
    val left = notes.size - printed
    if (left > 0) {
        // Never a cut sentence: say what is missing and how much of it.
        drawTextAnnotated(
            if (left == 1) "1 NOTE DID NOT FIT THE SHEET" else "$left NOTES DID NOT FIT THE SHEET",
            x + small * 0.4f, cursor + small * 0.95f, color, small, bold = true
        )
        cursor += lineHeight
    }
    return cursor
}

/** The notes as wrapped lines, one entry per note. The measure comes from the same paint the drawing uses. */
private fun codeNoteLines(
    summary: DrawingResultSummary,
    width: Float,
    cfg: DrawingDimensionsConfig
): List<List<String>> {
    val notes = summary.codeNotes.filter { it.isNotBlank() }
    if (notes.isEmpty()) return emptyList()
    val small = cfg.annotationTextSmall
    val paint = android.graphics.Paint().apply { textSize = small }
    val usable = (width - small).coerceAtLeast(small)
    return notes.map { wrapNoteLines(it, usable) { text -> paint.measureText(text).toFloat() } }
}

/**
 * The height the notes will actually take at this width, measured the same way they are drawn.
 *
 * A caller that has to make room for them asks this rather than assuming a line count: a note wraps to as many lines
 * as its words need at this sheet's width, and half of the pages that carry notes carry none on a clean design.
 */
fun DrawScope.resultCodeNotesHeight(
    summary: DrawingResultSummary,
    width: Float,
    cfg: DrawingDimensionsConfig
): Float {
    val lines = sheetBasisLines(summary, width, cfg) + codeNoteLines(summary, width, cfg)
    if (lines.isEmpty()) return 0f
    return lines.sumOf { it.size.toDouble() }.toFloat() * (cfg.annotationTextSmall * 1.25f)
}

/**
 * The sentence a drawing sheet owes its reader about the code it names, wrapped like any other note.
 *
 * A sheet has no step table, so the notice the report prints above its steps ([StepsBasisNotice.english]) has nowhere
 * to go here; the same object supplies this line, so the sheet and the report cannot say different things. Empty when
 * the sheet names no code at all, because then there is nothing to qualify.
 */
private fun sheetBasisLines(
    summary: DrawingResultSummary,
    width: Float,
    cfg: DrawingDimensionsConfig
): List<List<String>> {
    if (summary.designCodeLabel.isBlank()) return emptyList()
    val small = cfg.annotationTextSmall
    val paint = android.graphics.Paint().apply { textSize = small }
    val usable = (width - small).coerceAtLeast(small)
    return listOf(wrapNoteLines(com.civileg.app.domain.entities.StepsBasisNotice.sheetLine(summary.designCodeLabel), usable) { text -> paint.measureText(text).toFloat() })
}

/**
 * One note wrapped to [maxWidth], every word kept.
 *
 * [widthOf] is the measure of a string, passed in so the wrapping can be tested without a canvas: a note whose tail is
 * dropped by a wrap is the failure this exists to prevent, and a test that needs a device to see it would not run.
 * A word wider than the sheet is kept whole rather than broken: a bar size cut in half reads as another bar size.
 */
internal fun wrapNoteLines(text: String, maxWidth: Float, widthOf: (String) -> Float): List<String> {
    val words = text.trim().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val lines = mutableListOf<String>()
    var current = StringBuilder()
    for (word in words) {
        val candidate = if (current.isEmpty()) word else current.toString() + " " + word
        if (current.isEmpty() || widthOf(candidate) <= maxWidth) {
            current = StringBuilder(candidate)
        } else {
            lines.add(current.toString())
            current = StringBuilder(word)
        }
    }
    if (current.isNotEmpty()) lines.add(current.toString())
    return lines
}

/** Footing-only layout: one short line per row so STATUS, UTIL and CODE do not overprint in the narrow strip. */
private fun DrawScope.drawStackedResultSummaryStrip(
    summary: DrawingResultSummary,
    x: Float,
    y: Float,
    width: Float,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.DimensionWhite,
    borderColor: Color = DrawingColorDefaults.ExtensionGray
) {
    val small = cfg.annotationTextSmall
    val rowHeight = small * 1.35f
    val statusColor = if (summary.listedChecksFailed || !summary.codeAcceptanceComplete) DrawingColorDefaults.UnsafeRed else if (summary.isSafe) DrawingColorDefaults.SafeGreen else DrawingColorDefaults.UnsafeRed
    val pad = small * 0.4f

    val status = if (summary.listedChecksFailed) "UNSAFE" else if (!summary.codeAcceptanceComplete) "UNVERIFIED" else if (summary.isSafe) "SAFE" else "UNSAFE"
    // Nov 29 rule: a check that is not computed is not counted or named on the sheet; the plain note carries it.
    val total = summary.safetyChecks.size - summary.notAssessedCheckCount - summary.informationalCheckCount
    val passed = total - summary.failedCheckCount
    val checks = if (total == 0) "CHECKS: N/A"
        else if (!summary.codeAcceptanceComplete) "CHECKS: $passed/$total PASS (LISTED ONLY)" else "CHECKS: $passed/$total PASS"
    // One short line per row: the old two-row layout put STATUS, UTIL and CODE side by side and they overprinted each other.
    // The steel row exists only when the figure may be printed as a quantity, and the box is sized from the rows that are
    // actually drawn, so an absent figure leaves no empty bordered row and the arrow above it keeps its place.
    val lines = buildList {
        add("STATUS: $status")
        add(checks)
        add(summary.utilizationText ?: "UTIL: ${summary.utilizationPercent}")
        add(if (summary.designCodeLabel.isNotBlank()) "CODE: ${summary.designCodeLabel}" else "")
        add("CONC: %.2f m3".format(summary.concreteVolume))
        summary.steelLine?.let { add(it) }
    }
    val height = rowHeight * lines.size

    drawRect(Color(0x22FFFFFF), Offset(x, y), Size(width, height))
    drawRect(borderColor, Offset(x, y), Size(width, height), style = Stroke(cfg.strokeTable))

    lines.forEachIndexed { i, text ->
        if (i > 0) drawLine(borderColor, Offset(x, y + rowHeight * i), Offset(x + width, y + rowHeight * i), cfg.strokeDefault)
        drawTextAnnotated(text, x + pad, y + rowHeight * i + small * 1.05f, if (i == 0) statusColor else color, small, bold = i == 0)
    }

}

/** Sheet-block text and the strip row counts live beside the summary they describe, in DrawingResultSummary.kt. */


/**
 * Footing sheet block: result strip and title block merged into one box whose size comes from the measured text.
 * The shared strip/title block use fixed pixel widths (160-200 px) while their text is scaled by screen density, so on a
 * dense screen the text ran past the box, was clipped at the canvas edge and overprinted the next row. ASCII digits are
 * forced so the text stays on the plain drawing path (a device with Arabic digits sent the utilisation line through the
 * Arabic layout path and shifted it off its row).
 * Returns the top-left corner of the box so the caller can place the north arrow beside it.
 */
fun DrawScope.drawMeasuredSheetBlock(
    summary: DrawingResultSummary?,
    drawingTitle: String,
    designCode: String,
    right: Float,
    bottom: Float,
    cfg: DrawingDimensionsConfig,
    color: Color = DrawingColorDefaults.DimensionWhite,
    borderColor: Color = DrawingColorDefaults.ExtensionGray
): Offset {
    val small = cfg.annotationTextSmall
    val rowHeight = small * 1.35f
    val pad = small * 0.5f
    var statusColor = color
    if (summary != null) {
        statusColor = if (summary.listedChecksFailed || !summary.codeAcceptanceComplete) DrawingColorDefaults.UnsafeRed
            else if (summary.isSafe) DrawingColorDefaults.SafeGreen else DrawingColorDefaults.UnsafeRed
    }
    val lines = sheetBlockLines(summary, drawingTitle, designCode)

    val paint = android.graphics.Paint().apply { textSize = small; isAntiAlias = true }
    val boldPaint = android.graphics.Paint().apply {
        textSize = small; isAntiAlias = true
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }
    val textWidth = lines.maxOf { (t, b) -> (if (b) boldPaint else paint).measureText(t) }
    val boxW = (textWidth + 2 * pad).coerceAtMost(size.width - 2 * cfg.margin * 0.3f)
    val boxH = rowHeight * lines.size
    val x = right - boxW
    val y = bottom - boxH
    drawRect(Color(0x22FFFFFF), Offset(x, y), Size(boxW, boxH))
    drawRect(borderColor, Offset(x, y), Size(boxW, boxH), style = Stroke(cfg.strokeTable))
    lines.forEachIndexed { i, (text, bold) ->
        if (i > 0) drawLine(borderColor, Offset(x, y + rowHeight * i), Offset(x + boxW, y + rowHeight * i), cfg.strokeDefault)
        val c = if (summary != null && i == 0) statusColor else color
        drawTextAnnotated(text, x + pad, y + rowHeight * i + small * 1.0f, c, small, bold = bold)
    }
    return Offset(x, y)
}

/** Bidi-aware shared text drawing, reachable from files that declare their own private drawTextAnnotated. */
fun DrawScope.drawTextBidi(
    text: String,
    x: Float,
    y: Float,
    color: Color = DrawingColorDefaults.DimensionWhite,
    size: Float = 22f,
    center: Boolean = false,
    bold: Boolean = false,
    rotation: Float = 0f
) = drawTextAnnotated(text, x, y, color, size, center, bold, rotation)
