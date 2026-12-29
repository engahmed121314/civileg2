package com.civileg.app.shared.reporting

import com.civileg.app.utils.ArabicFontProvider
import com.civileg.app.utils.LocaleHelper
import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.geometry.Offset
import com.civileg.app.domain.entities.SteelWarehouseAnalysisResult
import com.civileg.app.domain.entities.SteelWarehouseInputs
import kotlin.math.roundToInt
import kotlin.math.*

/**
 * Generates engineering drawing Bitmaps for PDF report embedding.
 * Uses Android Canvas API (not Compose) for direct bitmap generation.
 * Drawing style matches the Professional*Drawing Compose components.
 *
 * ********************************************************************************
 * BILINGUAL SUPPORT (2026-07-27 v2)
 * ********************************************************************************
 * All text on drawings is rendered via [drawBilingualText] which uses StaticLayout
 * for proper Arabic BIDI reordering + HarfBuzz shaping. This ensures Arabic
 * descriptions render correctly (connected letters, right-to-left order) while
 * engineering symbols (fy, fcu, Mu, As) remain in Latin script.
 *
 * Use [t] to pick the right label based on the current app locale.
 */
object PdfDrawingGenerator {

    // Color palette matching Compose drawings
    private val BG_COLOR = Color.parseColor("#1A1A2E")
    private val CONCRETE = Color.parseColor("#6B6B6B")
    private val CONCRETE_TOP = Color.parseColor("#8A8A8A")
    private val CONCRETE_SIDE = Color.parseColor("#505050")
    private val REBAR_BLUE = Color.parseColor("#4A90D9")
    private val TOP_REBAR = Color.parseColor("#7EC8E3")
    private val STIRRUP = Color.parseColor("#9B59B6")
    private val SECONDARY_RED = Color.parseColor("#E74C3C")
    private val DIM_TEXT = Color.parseColor("#38BDF8")
    private val DIM_LINE = Color.parseColor("#AAAAAA")
    private val HATCH = Color.parseColor("#99AAAAAA")
    private val SUPPORT = Color.parseColor("#CCCCCC")
    private val TABLE_HEADER = Color.parseColor("#33FFFFFF")
    private val TABLE_ALT = Color.parseColor("#1AFFFFFF")
    private val SOIL_BROWN = Color.parseColor("#8B4513")
    private val WATER_BLUE = Color.argb(128, 74, 144, 217)

    /** Arabic typeface (cached, lazy-loaded) for bilingual drawing text */
    @Volatile private var arabicTypeface: Typeface? = null

    private fun getArabicTypeface(): Typeface? {
        if (arabicTypeface != null) return arabicTypeface
        // We need an app context to load assets. Use LocaleHelper's stored context.
        return try {
            val ctx = com.civileg.app.utils.LocaleHelper.getAppContext() ?: return null
            val tf = Typeface.createFromAsset(ctx.assets, "fonts/NotoNaskhArabic-Regular.ttf")
            arabicTypeface = tf
            tf
        } catch (_: Exception) { null }
    }

    /** Pick Arabic or English label based on current locale */
    fun t(en: String): String = en
    fun t(ar: String, en: String): String = en

    fun generateWarehouseDrawing(
        inputs: SteelWarehouseInputs,
        result: SteelWarehouseAnalysisResult
    ): Bitmap {
        val (bitmap, canvas) = createCanvas(1200, 1600)
        val paintMain = createPaint(Color.WHITE, 3f)
        val paintDim = createPaint(DIM_LINE, 1.5f)
        val paintText = textPaint(DIM_TEXT, 22f, true)
        
        // --- 1. Front Elevation (Top) ---
        drawWarehouseElevationCanvas(canvas, inputs, 600f, 300f, 1000f, 400f, paintMain, paintDim, paintText)
        
        // --- 2. Plan View (Middle) ---
        drawWarehousePlanCanvas(canvas, inputs, 600f, 800f, 1000f, 400f, paintMain, paintDim, paintText)
        
        // --- 3. 3D View (Bottom) ---
        drawWarehouse3DCanvas(canvas, inputs, 600f, 1300f, 1000f, 400f, paintMain, paintDim, paintText)
        
        return bitmap
    }

    private fun drawWarehouseElevationCanvas(canvas: Canvas, inputs: SteelWarehouseInputs, cx: Float, cy: Float, w: Float, h: Float, pMain: Paint, pDim: Paint, pText: Paint) {
        val span = inputs.span
        val eh = inputs.eaveHeight
        val rh = inputs.ridgeHeight
        // fit-to-content: limited by both width and height so a tall building cannot overflow
        val scale = min((w * 0.8f) / span.toFloat(), (h - 130f) / rh.toFloat())
        
        val dw = span.toFloat() * scale
        val deh = eh.toFloat() * scale
        val drh = rh.toFloat() * scale
        
        val x1 = cx - dw/2
        val x2 = cx + dw/2
        val xMid = cx
        val yBase = cy + h/2 - 40f
        val yEave = yBase - deh
        val yRidge = yBase - drh
        
        val path = Path().apply {
            moveTo(x1, yBase); lineTo(x1, yEave); lineTo(xMid, yRidge); lineTo(x2, yEave); lineTo(x2, yBase)
        }
        canvas.drawPath(path, pMain)
        canvas.drawLine(cx - w/2, yBase, cx + w/2, yBase, pDim)
        
        canvas.drawBilingualText("FRONT ELEVATION", cx, cy - h/2 + 30f, DIM_TEXT, 22f, true)
        canvas.drawBilingualText("${span}m", cx, yBase + 30f, DIM_TEXT, 20f, true)
        canvas.drawBilingualText("eave ${eh}m / ridge ${rh}m", cx, yBase + 56f, DIM_TEXT, 18f, false)
    }

    private fun drawWarehousePlanCanvas(canvas: Canvas, inputs: SteelWarehouseInputs, cx: Float, cy: Float, w: Float, h: Float, pMain: Paint, pDim: Paint, pText: Paint) {
        val length = inputs.length
        val span = inputs.span
        val bay = inputs.baySpacing
        val scale = min((w * 0.8f) / length.toFloat(), (h * 0.8f) / span.toFloat())
        
        val dl = length.toFloat() * scale
        val ds = span.toFloat() * scale
        val db = bay.toFloat() * scale
        
        val xStart = cx - dl/2
        val yStart = cy - ds/2
        
        canvas.drawRect(xStart, yStart, xStart + dl, yStart + ds, pMain)
        val numBays = (length / bay).toInt()
        for (i in 0..numBays) {
            val x = xStart + i * db
            canvas.drawLine(x, yStart, x, yStart + ds, pDim)
        }
        
        canvas.drawBilingualText("PLAN VIEW", cx, cy - h/2 + 30f, DIM_TEXT, 22f, true)
        canvas.drawBilingualText("L = ${length}m, B = ${span}m", cx, yStart + ds + 35f, DIM_TEXT, 20f, true)
    }

    private fun drawWarehouse3DCanvas(canvas: Canvas, inputs: SteelWarehouseInputs, cx: Float, cy: Float, w: Float, h: Float, pMain: Paint, pDim: Paint, pText: Paint) {
        val s = inputs.span.toFloat()
        val l = inputs.length.toFloat()
        val eh = inputs.eaveHeight.toFloat()
        val rh = inputs.ridgeHeight.toFloat()
        val numBays = (l / inputs.baySpacing.toFloat()).roundToInt().coerceIn(1, 40)

        // Isometric projection: x across span, y along length, z up.
        val c30 = cos(Math.toRadians(30.0)).toFloat()
        val s30 = 0.5f
        fun px(x: Float, y: Float) = (x - y) * c30
        fun py(x: Float, y: Float, z: Float) = (x + y) * s30 - z

        // Fit-to-content: bounding box of all corner points scaled into the drawing area.
        val pts = listOf(
            0f to 0f, s to 0f, 0f to l, s to l
        ).flatMap { (x, y) -> listOf(Pair(px(x, y), py(x, y, 0f)), Pair(px(x, y), py(x, y, rh))) }
        val minX = pts.minOf { it.first }; val maxX = pts.maxOf { it.first }
        val minY = pts.minOf { it.second }; val maxY = pts.maxOf { it.second }
        val scale = min((w * 0.9f) / (maxX - minX), (h - 90f) / (maxY - minY))
        val ox = cx - (minX + maxX) / 2f * scale
        val oy = cy + 25f - (minY + maxY) / 2f * scale
        fun sx(x: Float, y: Float) = ox + px(x, y) * scale
        fun sy(x: Float, y: Float, z: Float) = oy + py(x, y, z) * scale
        fun line(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, p: Paint) =
            canvas.drawLine(sx(x1, y1), sy(x1, y1, z1), sx(x2, y2), sy(x2, y2, z2), p)

        // Shaded faces (translucent, back to front) so the building reads as a solid, not a bare wireframe.
        fun face(alpha: Int, r: Int, g: Int, b: Int, vararg v: Triple<Float, Float, Float>) {
            val path = Path()
            v.forEachIndexed { i, t ->
                val x = sx(t.first, t.second); val y = sy(t.first, t.second, t.third)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            canvas.drawPath(path, fillPaint(Color.argb(alpha, r, g, b)))
        }
        face(60, 90, 90, 90, Triple(0f, 0f, 0f), Triple(s, 0f, 0f), Triple(s, l, 0f), Triple(0f, l, 0f))      // floor
        face(35, 120, 150, 190, Triple(0f, 0f, 0f), Triple(0f, l, 0f), Triple(0f, l, eh), Triple(0f, 0f, eh)) // far side wall
        face(35, 120, 150, 190, Triple(0f, 0f, 0f), Triple(s, 0f, 0f), Triple(s, 0f, eh), Triple(s / 2f, 0f, rh), Triple(0f, 0f, eh)) // far gable
        face(55, 150, 180, 220, Triple(s, 0f, 0f), Triple(s, l, 0f), Triple(s, l, eh), Triple(s, 0f, eh))    // near side wall
        face(55, 150, 180, 220, Triple(0f, l, 0f), Triple(s, l, 0f), Triple(s, l, eh), Triple(s / 2f, l, rh), Triple(0f, l, eh)) // near gable
        face(85, 200, 120, 70, Triple(0f, 0f, eh), Triple(0f, l, eh), Triple(s / 2f, l, rh), Triple(s / 2f, 0f, rh)) // roof, left slope
        face(110, 220, 140, 80, Triple(s, 0f, eh), Triple(s, l, eh), Triple(s / 2f, l, rh), Triple(s / 2f, 0f, rh)) // roof, right slope

        // Portal frames at each bay line
        for (i in 0..numBays) {
            val y = l * i / numBays
            line(0f, y, 0f, 0f, y, eh, pMain)
            line(s, y, 0f, s, y, eh, pMain)
            line(0f, y, eh, s / 2f, y, rh, pMain)
            line(s, y, eh, s / 2f, y, rh, pMain)
        }
        // Longitudinal lines: eaves, ridge and base
        line(0f, 0f, eh, 0f, l, eh, pDim); line(s, 0f, eh, s, l, eh, pDim)
        line(s / 2f, 0f, rh, s / 2f, l, rh, pDim)
        line(0f, 0f, 0f, 0f, l, 0f, pDim); line(s, 0f, 0f, s, l, 0f, pDim)
        line(0f, 0f, 0f, s, 0f, 0f, pDim); line(0f, l, 0f, s, l, 0f, pDim)

        canvas.drawBilingualText("3D VIEW (isometric, schematic)", cx, cy - h/2 + 30f, DIM_TEXT, 22f, true)
        canvas.drawBilingualText("span ${s}m x length ${l}m, eave ${eh}m, ridge ${rh}m, ${numBays} bays", cx, cy + h/2 - 10f, DIM_TEXT, 18f, false)
    }

    /**
     * Side-wall X-bracing elevation (tag B1): braced bays hatched with both diagonals,
     * brace length and angle dimensioned, bay and eave dimensions. Scaled to fit the sheet.
     */
    fun generateBracingDrawing(b: com.civileg.app.domain.entities.BracingPreliminary): Bitmap {
        val (bitmap, canvas) = createCanvas(1200, 400)
        val pMain = createPaint(Color.WHITE, 3f)
        val pDim = createPaint(DIM_LINE, 1.5f)
        val pBrace = createPaint(Color.parseColor("#F39C12"), 5f)
        val pHatch = createPaint(Color.parseColor("#55F39C12"), 2f)
        canvas.drawBilingualText("SIDE WALL X-BRACING (B1)", 600f, 40f, DIM_TEXT, 24f, true)
        if (!b.issued) {
            canvas.drawBilingualText(b.reason ?: "NOT ISSUED", 600f, 200f, DIM_TEXT, 22f, true)
            return bitmap
        }
        val totalW = b.numBays * b.bayM.toFloat()
        val scale = min(900f / totalW, 160f / b.eaveM.toFloat())
        val x0 = 600f - totalW * scale / 2f
        val yBase = 140f + b.eaveM.toFloat() * scale
        val yEave = yBase - b.eaveM.toFloat() * scale
        val bw = b.bayM.toFloat() * scale
        canvas.drawLine(x0, yBase, x0 + totalW * scale, yBase, pMain)
        canvas.drawLine(x0, yEave, x0 + totalW * scale, yEave, pMain)
        for (i in 0..b.numBays) canvas.drawLine(x0 + i * bw, yBase, x0 + i * bw, yEave, pMain)
        for (bay in b.bracedBays) {
            val xl = x0 + (bay - 1) * bw
            val xr = xl + bw
            // hatch
            var hx = xl
            while (hx < xr) { canvas.drawLine(hx, yBase, min(hx + (yBase - yEave), xr), yBase - (min(hx + (yBase - yEave), xr) - hx), pHatch); hx += 18f }
            canvas.drawLine(xl, yBase, xr, yEave, pBrace)
            canvas.drawLine(xl, yEave, xr, yBase, pBrace)
            canvas.drawBilingualText("B1", (xl + xr) / 2f, (yBase + yEave) / 2f - 10f, Color.WHITE, 22f, true, Paint.Align.CENTER)
        }
        // dimensions: bay, eave height, brace length and angle (first braced bay)
        canvas.drawLine(x0, yBase + 25f, x0 + bw, yBase + 25f, pDim)
        val loc = java.util.Locale.US
        canvas.drawBilingualText(String.format(loc, "bay %.2f m", b.bayM), x0 + bw / 2f, yBase + 50f, DIM_TEXT, 18f, false, Paint.Align.CENTER)
        canvas.drawLine(x0 - 25f, yBase, x0 - 25f, yEave, pDim)
        canvas.drawBilingualText(String.format(loc, "H %.2f m", b.eaveM), x0 - 35f, (yBase + yEave) / 2f, DIM_TEXT, 18f, false, Paint.Align.RIGHT)
        canvas.drawBilingualText(String.format(loc, "Brace length L = %.2f m, angle to horizontal %.1f deg", b.lengthM, b.angleDeg), 600f, 85f, Color.WHITE, 20f, true, Paint.Align.CENTER)
        canvas.drawBilingualText("Braced bays: ${b.bracedBays.joinToString(", ")}${if (b.usedDefaultBays) " (default: end bays)" else ""}   |   B1 = ${b.sectionName}, tension-only X", 600f, yBase + 85f, DIM_TEXT, 20f, false)
        canvas.drawBilingualText("Both side walls are braced identically. Schematic: not a shop drawing; connections not designed.", 600f, yBase + 115f, DIM_TEXT, 18f, false)
        return bitmap
    }

    fun generateBasePlateDrawing(
        plateWidth: Double,
        plateLength: Double,
        plateThickness: Double,
        colBf: Double,
        colDepth: Double,
        boltDiameter: Double,
        boltCount: Int,
        isSafe: Boolean,
        /**
         * The basis the anchor capacities are computed on, printed under the plan. Empty prints nothing: a plan with
         * no basis line is what every caller had before, and this never invents one.
         */
        notes: List<String> = emptyList()
    ): Bitmap {
        // Room under the plan for the notes and for the verdict that follows them, so a basis line is never clipped by
        // the canvas edge: a clipped note is worse than no note, because it looks like it says something.
        val noteSpace = if (notes.isEmpty()) 0 else 20 + notes.size * 44
        val (bitmap, canvas) = createCanvas(1000, 1000 + noteSpace)
        val paintPlate = fillPaint(Color.parseColor("#95A5A6"))
        val paintPlateOutline = createPaint(Color.DKGRAY, 3f)
        val paintColumn = fillPaint(Color.parseColor("#34495E"))
        val paintBolt = fillPaint(Color.parseColor("#F39C12"))
        val paintText = textPaint(DIM_TEXT, 24f, true)
        val paintDim = createPaint(DIM_LINE, 1.5f)

        val cx = 500f
        val cy = 500f
        
        // Scale to fit 70% of canvas
        val maxDim = max(plateWidth, plateLength).coerceAtLeast(100.0)
        val scale = 700f / maxDim.toFloat()
        
        val drawW = plateWidth.toFloat() * scale
        val drawL = plateLength.toFloat() * scale
        val drawColW = colBf.toFloat() * scale
        val drawColL = colDepth.toFloat() * scale
        
        // Draw Plate
        canvas.drawRect(cx - drawW/2, cy - drawL/2, cx + drawW/2, cy + drawL/2, paintPlate)
        canvas.drawRect(cx - drawW/2, cy - drawL/2, cx + drawW/2, cy + drawL/2, paintPlateOutline)
        
        // Draw Column Section (I-Shape approx)
        val tw = (drawColW * 0.1f).coerceAtLeast(5f)
        val tf = (drawColL * 0.1f).coerceAtLeast(8f)
        
        // Flanges
        canvas.drawRect(cx - drawColW/2, cy - drawColL/2, cx + drawColW/2, cy - drawColL/2 + tf, paintColumn)
        canvas.drawRect(cx - drawColW/2, cy + drawColL/2 - tf, cx + drawColW/2, cy + drawColL/2, paintColumn)
        // Web
        canvas.drawRect(cx - tw/2, cy - drawColL/2 + tf, cx + tw/2, cy + drawColL/2 - tf, paintColumn)
        
        // Draw Bolts (Assuming 4 bolts at corners if not specified otherwise)
        val boltR = (boltDiameter.toFloat() * scale / 2f).coerceIn(8f, 20f)
        val edgeDist = 50f * scale
        val bx1 = cx - drawW/2 + edgeDist
        val bx2 = cx + drawW/2 - edgeDist
        val by1 = cy - drawL/2 + edgeDist
        val by2 = cy + drawL/2 - edgeDist
        
        canvas.drawCircle(bx1, by1, boltR, paintBolt)
        canvas.drawCircle(bx2, by1, boltR, paintBolt)
        canvas.drawCircle(bx1, by2, boltR, paintBolt)
        canvas.drawCircle(bx2, by2, boltR, paintBolt)
        
        // Dimensions
        canvas.drawHDim(cx - drawW/2, cx + drawW/2, cy + drawL/2 + 40f, "${plateWidth.toInt()} mm")
        canvas.drawVDim(cy - drawL/2, cy + drawL/2, cx + drawW/2 + 40f, "${plateLength.toInt()} mm")
        
        canvas.drawBilingualText("BASE PLATE PLAN", cx, 60f, DIM_TEXT, 24f, true)
        val statusColor = if (isSafe) Color.parseColor("#2E7D32") else Color.RED
        // The basis comes before the verdict, not after it: it qualifies the capacities, and the verdict is the
        // conclusion drawn from them. A reader who meets SAFE first and a qualification later has read the verdict
        // without its basis. With no notes the verdict sits where it always did.
        var noteY = cy + drawL / 2 + 40f
        notes.forEach { note ->
            canvas.drawBilingualText(note, 40f, noteY, DIM_TEXT, 17f)
            noteY += 44f
        }
        canvas.drawBilingualText(if (isSafe) "SAFE ✓" else "UNSAFE ✗", cx, noteY + 60f, statusColor, 32f, true)

        return bitmap
    }

    fun generateWarehouse3DDrawing(
        inputs: SteelWarehouseInputs,
        result: SteelWarehouseAnalysisResult
    ): Bitmap {
        val (bitmap, canvas) = createCanvas(1200, 800)
        val paintMain = createPaint(Color.WHITE, 3f)
        val paintDim = createPaint(DIM_LINE, 1.5f)
        val paintText = textPaint(DIM_TEXT, 22f, true)
        
        drawWarehouse3DCanvas(canvas, inputs, 600f, 400f, 1100f, 700f, paintMain, paintDim, paintText)
        
        return bitmap
    }

    private fun createCanvas(width: Int, height: Int): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BG_COLOR)
        return Pair(bitmap, canvas)
    }

    private fun createPaint(color: Int, strokeWidth: Float = 1f, textSize: Float = 20f, bold: Boolean = false): Paint {
        return Paint().apply {
            this.color = color
            this.strokeWidth = strokeWidth
            this.textSize = textSize
            this.isAntiAlias = true
            this.style = Paint.Style.STROKE
            if (bold) this.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    private fun fillPaint(color: Int): Paint {
        return Paint().apply {
            this.color = color
            this.isAntiAlias = true
            this.style = Paint.Style.FILL
        }
    }

    private fun textPaint(color: Int = DIM_TEXT, size: Float = 20f, bold: Boolean = false): Paint {
        return Paint().apply {
            this.color = color
            this.textSize = size
            this.isAntiAlias = true
            this.style = Paint.Style.FILL
            // Use Arabic typeface if text contains Arabic characters
            val defaultTf = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                            else Typeface.SANS_SERIF
            this.typeface = defaultTf
        }
    }

    /**
     * Build a TextPaint that uses the Arabic-capable font when text contains Arabic.
     * This is critical for proper letter joining + BIDI reordering via StaticLayout.
     */
    private fun bilingualTextPaint(text: String, color: Int = DIM_TEXT, size: Float = 20f, bold: Boolean = false): TextPaint {
        return TextPaint().apply {
            this.color = color
            this.textSize = size
            this.isAntiAlias = true
            this.style = Paint.Style.FILL
            val hasArabic = ArabicFontProvider.containsArabic(text)
            this.typeface = when {
                hasArabic && getArabicTypeface() != null -> {
                    if (bold) Typeface.create(getArabicTypeface(), Typeface.BOLD)
                    else getArabicTypeface()
                }
                bold -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                else -> Typeface.SANS_SERIF
            }
        }
    }

    /**
     * Draw bilingual text using StaticLayout for proper Arabic BIDI + shaping.
     * CRITICAL: Do NOT use Canvas.drawText for Arabic — it produces wrong joining
     * context (treats text as LTR) resulting in "encrypted-looking" squares.
     */
    private fun Canvas.drawBilingualText(
        rawText: String,
        x: Float,
        y: Float,
        color: Int = DIM_TEXT,
        size: Float = 20f,
        bold: Boolean = false,
        align: Paint.Align = Paint.Align.LEFT
    ) {
        // A Canvas drops a glyph its Typeface lacks, silently. SheetGlyphs maps the diameter glyphs WinAnsi can carry
        // and marks the rest, so a callout cannot lose its sign and still look like a number. The font is then chosen
        // by the characters that survived, not by the ones that were asked for.
        val text = com.civileg.app.utils.SheetGlyphs.printable(rawText)

        if (text.isEmpty()) return
        val paint = bilingualTextPaint(text, color, size, bold)
        // Layout width = max available width to the right edge
        val canvasW = if (this.width > 0) this.width.toFloat() else 1400f
        val layoutWidth = (canvasW - x).toInt().coerceAtLeast(100)
        val sl = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, layoutWidth)
            .setAlignment(
                when (align) {
                    Paint.Align.CENTER -> Layout.Alignment.ALIGN_CENTER
                    Paint.Align.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                    else -> if (ArabicFontProvider.containsArabic(text)) Layout.Alignment.ALIGN_OPPOSITE
                            else Layout.Alignment.ALIGN_NORMAL
                }
            )
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .build()
        // Compute drawX for alignment
        val drawX = when (align) {
            Paint.Align.CENTER -> x - sl.width / 2f
            Paint.Align.RIGHT -> x - sl.width
            else -> if (ArabicFontProvider.containsArabic(text)) x - sl.width else x
        }
        this.save()
        // y is the baseline; StaticLayout draws from top, so offset by ascent
        this.translate(drawX, y - paint.ascent() - paint.descent() / 2f)
        sl.draw(this)
        this.restore()
    }

    // ========== TEXT HELPER ==========
    private fun Canvas.drawTextCentered(text: String, x: Float, y: Float, paint: Paint) {
        // Use bilingual rendering for proper Arabic shaping
        drawBilingualText(text, x, y, paint.color, paint.textSize, bold = paint.typeface?.style == Typeface.BOLD, align = Paint.Align.CENTER)
    }

    // ========== DIMENSION LINES ==========
    private fun Canvas.drawHDim(x1: Float, x2: Float, y: Float, text: String, offset: Float = 20f, paint: Paint? = null) {
        val p = paint ?: createPaint(DIM_TEXT, 1f)
        val dimY = y + offset
        val extLen = 8f
        val arrowSize = 5f

        drawLine(x1, y + 2f, x1, dimY + extLen, p)
        drawLine(x2, y + 2f, x2, dimY + extLen, p)
        drawLine(x1 + arrowSize, dimY, x2 - arrowSize, dimY, p)

        // Left arrow
        drawPath(Path().apply {
            moveTo(x1, dimY); lineTo(x1 + arrowSize * 2, dimY - arrowSize); lineTo(x1 + arrowSize * 2, dimY + arrowSize); close()
        }, p)
        // Right arrow
        drawPath(Path().apply {
            moveTo(x2, dimY); lineTo(x2 - arrowSize * 2, dimY - arrowSize); lineTo(x2 - arrowSize * 2, dimY + arrowSize); close()
        }, p)

        val tp = textPaint(DIM_TEXT, 18f)
        drawTextCentered(text, (x1 + x2) / 2f, dimY + extLen + 16f, tp)
    }

    private fun Canvas.drawVDim(y1: Float, y2: Float, x: Float, text: String, offset: Float = 20f) {
        val p = createPaint(DIM_TEXT, 1f)
        val dimX = x + offset
        val extLen = 8f
        val arrowSize = 5f

        drawLine(x + 2f, y1, dimX + extLen, y1, p)
        drawLine(x + 2f, y2, dimX + extLen, y2, p)
        drawLine(dimX, y1 + arrowSize, dimX, y2 - arrowSize, p)

        val tp = textPaint(DIM_TEXT, 18f)
        drawText(text, dimX + extLen + 4f, (y1 + y2) / 2f + 6f, tp)
    }

    // ========== REBAR CIRCLE ==========
    private fun Canvas.drawRebar(cx: Float, cy: Float, r: Float, color: Int = REBAR_BLUE) {
        drawCircle(cx, cy, r, fillPaint(color))
        drawCircle(cx, cy, r * 0.35f, fillPaint(Color.argb(128, Color.red(color), Color.green(color), Color.blue(color))))
    }

    // ========== HATCH PATTERN ==========
    private fun Canvas.drawHatch(x: Float, y: Float, w: Float, h: Float, spacing: Float = 12f) {
        val p = createPaint(HATCH, 0.8f)
        var i = 0
        while (i * spacing < w + h) {
            val sx = x + i * spacing
            val sy = y + h
            val ex = sx + h
            val ey = y
            drawLine(
                sx.coerceIn(x, x + w), maxOf(y, sy - (sx - x).coerceAtLeast(0f)).coerceAtMost(y + h),
                ex.coerceIn(x, x + w), minOf(y + h, ey + (x + w - ex).coerceAtLeast(0f)).coerceAtLeast(y),
                p
            )
            i++
        }
    }

    // ========== GENERATE BEAM DRAWING ==========
    fun generateBeamDrawing(
        beamWidth: Double, beamDepth: Double, span: Double,
        mainRebarDia: Double, mainRebarCount: Int,
        stirrupDia: Double, stirrupSpacing: Double,
        cover: Double = 50.0,
        hasTopSteel: Boolean = false, topRebarDia: Double = 0.0, topRebarCount: Int = 0
    ): Bitmap {
        val W = 1200; val H = 700
        val (bitmap, canvas) = createCanvas(W, H)

        // Layout
        val marginL = 80f; val marginR = 80f; val marginT = 50f
        val mainBottom = H * 0.55f
        val availW = W - marginL - marginR - 60f
        val availH = mainBottom - marginT - 40f
        val scaleW = availW / span.toFloat()
        val scaleH = availH / beamDepth.toFloat()
        val scale = min(scaleW, scaleH) * 0.75f

        val bDrawW = span.toFloat() * scale
        val bDrawH = beamDepth.toFloat() * scale
        val bDrawD = beamWidth.toFloat() * scale * 0.3f
        val bLeft = marginL + 40f
        val bTop = marginT + 40f + bDrawD * 0.2f
        val bRight = bLeft + bDrawW
        val bBottom = bTop + bDrawH

        // 3D beam body
        // Front face
        canvas.drawRect(bLeft, bTop, bRight, bBottom, fillPaint(CONCRETE))
        // Top face (3D)
        canvas.drawPath(Path().apply {
            moveTo(bLeft, bTop); lineTo(bLeft + bDrawD * 0.3f, bTop - bDrawD * 0.2f)
            lineTo(bRight + bDrawD * 0.3f, bTop - bDrawD * 0.2f); lineTo(bRight, bTop); close()
        }, fillPaint(CONCRETE_TOP))
        // Right side face
        canvas.drawPath(Path().apply {
            moveTo(bRight, bTop); lineTo(bRight + bDrawD * 0.3f, bTop - bDrawD * 0.2f)
            lineTo(bRight + bDrawD * 0.3f, bBottom - bDrawD * 0.2f); lineTo(bRight, bBottom); close()
        }, fillPaint(CONCRETE_SIDE))

        // Outline
        val outlineP = createPaint(Color.WHITE, 1.5f)
        canvas.drawRect(bLeft, bTop, bRight, bBottom, outlineP)

        // Supports (pin left, roller right)
        val supportSize = 20f
        // Left pin
        canvas.drawPath(Path().apply {
            moveTo(bLeft - supportSize/2, bBottom); lineTo(bLeft + supportSize/2, bBottom)
            lineTo(bLeft, bBottom + supportSize); close()
        }, fillPaint(SUPPORT))
        canvas.drawLine(bLeft - supportSize, bBottom + supportSize, bLeft + supportSize, bBottom + supportSize, outlineP)

        // Right roller
        canvas.drawPath(Path().apply {
            moveTo(bRight - supportSize/2, bBottom); lineTo(bRight + supportSize/2, bBottom)
            lineTo(bRight, bBottom + supportSize * 0.7f); close()
        }, fillPaint(SUPPORT))
        canvas.drawCircle(bRight - 6f, bBottom + supportSize * 0.7f + 4f, 3f, fillPaint(SUPPORT))
        canvas.drawCircle(bRight + 6f, bBottom + supportSize * 0.7f + 4f, 3f, fillPaint(SUPPORT))
        canvas.drawLine(bRight - supportSize, bBottom + supportSize, bRight + supportSize, bBottom + supportSize, outlineP)

        // Main reinforcement (bottom)
        val rebarR = maxOf(mainRebarDia.toFloat() / 2f * scale * 0.5f, 3f)
        val rebarY = bBottom - cover.toFloat() * scale - rebarR
        val spacing = (bDrawW - 2 * cover.toFloat() * scale) / maxOf(mainRebarCount - 1, 1)
        for (i in 0 until mainRebarCount) {
            val rx = bLeft + cover.toFloat() * scale + i * spacing
            canvas.drawRebar(rx, rebarY, rebarR, REBAR_BLUE)
        }

        // Stirrups
        val stirrupP = createPaint(STIRRUP, 1.5f)
        val stirrupY1 = bTop + cover.toFloat() * scale
        val stirrupY2 = bBottom - cover.toFloat() * scale
        val stirrupX1 = bLeft + cover.toFloat() * scale
        val stirrupX2 = bRight - cover.toFloat() * scale
        val stirrupSpacingPx = stirrupSpacing.toFloat() * scale
        var sx = bLeft + stirrupSpacingPx
        while (sx < bRight - stirrupSpacingPx) {
            canvas.drawRect(sx - 2f, stirrupY1, sx + 2f, stirrupY2, stirrupP)
            sx += stirrupSpacingPx
        }

        // Top reinforcement
        if (hasTopSteel && topRebarCount > 0) {
            val topR = maxOf(topRebarDia.toFloat() / 2f * scale * 0.5f, 3f)
            val topY = bTop + cover.toFloat() * scale + topR
            val topSpacing = (bDrawW - 2 * cover.toFloat() * scale) / maxOf(topRebarCount - 1, 1)
            for (i in 0 until topRebarCount) {
                val rx = bLeft + cover.toFloat() * scale + i * topSpacing
                canvas.drawRebar(rx, topY, topR, TOP_REBAR)
            }
        }

        // Dimensions
        canvas.drawHDim(bLeft, bRight, bBottom + supportSize + 20f, "${span.toInt()} mm (L)")
        canvas.drawVDim(bTop, bBottom, bLeft - 20f, "${beamDepth.toInt()} mm (h)")
        canvas.drawVDim(bTop, bTop + cover.toFloat() * scale, bRight + 20f, "c=${cover.toInt()}")

        // Title
        val titleP = textPaint(Color.WHITE, 24f, true)
        canvas.drawTextCentered("BEAM REINFORCEMENT DETAIL", W / 2f, 30f, titleP)

        // Cross-section inset (bottom-left)
        val csX = 80f; val csY = H * 0.60f; val csScale = 0.4f
        val csW = beamWidth.toFloat() * scale * csScale
        val csH = beamDepth.toFloat() * scale * csScale

        canvas.drawRect(csX, csY, csX + csW, csY + csH, fillPaint(CONCRETE))
        canvas.drawRect(csX, csY, csX + csW, csY + csH, outlineP)

        // Cross-section stirrup
        val csCover = cover.toFloat() * scale * csScale
        canvas.drawRect(csX + csCover, csY + csCover, csX + csW - csCover, csY + csH - csCover, createPaint(STIRRUP, 1.5f))

        // Cross-section bars
        val csRebarR = maxOf(mainRebarDia.toFloat() * csScale * 0.3f, 3f)
        val csBarY = csY + csH - csCover - csRebarR
        for (i in 0 until minOf(mainRebarCount, 6)) {
            val rx = if (mainRebarCount <= 2) {
                csX + csW / 2f
            } else {
                csX + csCover + csRebarR + i * (csW - 2 * csCover - 2 * csRebarR) / maxOf(mainRebarCount - 1, 1)
            }
            canvas.drawRebar(rx, csBarY, csRebarR, REBAR_BLUE)
        }

        // Section label
        canvas.drawTextCentered("Section A-A", csX + csW / 2f, csY - 8f, textPaint(DIM_TEXT, 16f))
        
        // [AUDIT: DIMENSIONS] Added dimensions for professional cross-section
        canvas.drawHDim(csX, csX + csW, csY + csH + 15f, "b=${beamWidth.toInt()}")
        canvas.drawVDim(csY, csY + csH, csX - 15f, "h=${beamDepth.toInt()}")

        // Reinforcement table (bottom-right)
        drawRebarTable(canvas, 
            x = W * 0.5f, y = H * 0.60f,
            data = listOf(
                listOf("Mark", "Dia", "No.", "Spacing", "Length"),
                listOf("B1", "${mainRebarDia.toInt()}mm", "$mainRebarCount", "-", "${span.toInt()}mm"),
                listOf("S1", "${stirrupDia.toInt()}mm", "-", "${stirrupSpacing.toInt()}mm", "-")
            ) + if (hasTopSteel && topRebarCount > 0) listOf(listOf("T1", "${topRebarDia.toInt()}mm", "$topRebarCount", "-", "${span.toInt()}mm")) else emptyList()
        )
        // No computed moment envelope exists, so no honest top-bar cut-off can be drawn or
        // scheduled: T1 runs the full span (drawn and scheduled) until an envelope-based
        // cut-off is implemented (drawing todo).
        if (hasTopSteel && topRebarCount > 0) {
            canvas.drawText("Cut-off not computed, bar drawn full length", W * 0.5f, H * 0.60f + 32f + 3 * 28f + 16f, textPaint(DIM_TEXT, 12f))
        }

        // Title block
        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Beam Detail")
        
        // [AUDIT: PRECISION LABELS] Add structural design summary
        val infoP = textPaint(Color.WHITE, 12f)
        canvas.drawText("Rebar Ratio: ${String.format(java.util.Locale.US, "%.2f", (mainRebarCount * PI * mainRebarDia * mainRebarDia / 4.0) / (beamWidth * beamDepth) * 100)}%", 80f, H - 20f, infoP)

        return bitmap
    }

    // ========== GENERATE COLUMN DRAWING ==========
    fun generateColumnDrawing(
        columnWidth: Double, columnDepth: Double, columnHeight: Double,
        numBars: Int, barDia: Double, tieDia: Double, tieSpacing: Double,
        cover: Double = 40.0,
        isSpiral: Boolean = false,
        spiralPitch: Double = 0.0,
        sectionType: String = "Rectangular"
    ): Bitmap {
        val W = 1200; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)

        val outlineP = createPaint(Color.WHITE, 1.5f)
        val titleP = textPaint(Color.WHITE, 24f, true)

        // 3D Elevation (left side)
        val elevLeft = 100f; val elevW = 200f
        val elevTop = 80f; val elevH = min(columnHeight.toFloat(), 500f)
        val depth3D = 40f

        // Front face
        canvas.drawRect(elevLeft, elevTop, elevLeft + elevW, elevTop + elevH, fillPaint(CONCRETE))
        // Top face
        canvas.drawPath(Path().apply {
            moveTo(elevLeft, elevTop); lineTo(elevLeft + depth3D, elevTop - depth3D * 0.3f)
            lineTo(elevLeft + elevW + depth3D, elevTop - depth3D * 0.3f); lineTo(elevLeft + elevW, elevTop); close()
        }, fillPaint(CONCRETE_TOP))
        // Side face
        canvas.drawPath(Path().apply {
            moveTo(elevLeft + elevW, elevTop); lineTo(elevLeft + elevW + depth3D, elevTop - depth3D * 0.3f)
            lineTo(elevLeft + elevW + depth3D, elevTop + elevH - depth3D * 0.3f); lineTo(elevLeft + elevW, elevTop + elevH); close()
        }, fillPaint(CONCRETE_SIDE))

        canvas.drawRect(elevLeft, elevTop, elevLeft + elevW, elevTop + elevH, outlineP)

        // Visible bars on front face
        val barR = maxOf(barDia.toFloat() * 0.4f, 3f)
        val coverPx = cover.toFloat()
        // Corner bars (front face - 4 bars)
        val corners = listOf(
            Offset(elevLeft + coverPx, elevTop + coverPx),
            Offset(elevLeft + elevW - coverPx, elevTop + coverPx),
            Offset(elevLeft + coverPx, elevTop + elevH - coverPx),
            Offset(elevLeft + elevW - coverPx, elevTop + elevH - coverPx)
        )
        corners.forEach { canvas.drawRebar(it.x, it.y, barR, REBAR_BLUE) }

        // Ties
        val tieP = createPaint(STIRRUP, 1.5f)
        var ty = elevTop + coverPx + 20f
        while (ty < elevTop + elevH - coverPx) {
            canvas.drawRect(elevLeft + coverPx, ty, elevLeft + elevW - coverPx, ty + 3f, tieP)
            ty += tieSpacing.toFloat() * (elevH / columnHeight.toFloat())
        }

        // Floor slabs at top/bottom
        canvas.drawRect(elevLeft - 60f, elevTop - 15f, elevLeft + elevW + depth3D + 60f, elevTop, fillPaint(CONCRETE_TOP))
        canvas.drawRect(elevLeft - 60f, elevTop - 15f, elevLeft + elevW + depth3D + 60f, elevTop, outlineP)
        canvas.drawRect(elevLeft - 60f, elevTop + elevH, elevLeft + elevW + depth3D + 60f, elevTop + elevH + 15f, fillPaint(CONCRETE_TOP))
        canvas.drawRect(elevLeft - 60f, elevTop + elevH, elevLeft + elevW + depth3D + 60f, elevTop + elevH + 15f, outlineP)

        // Elevation dimensions
        canvas.drawVDim(elevTop, elevTop + elevH, elevLeft - 25f, "H=${columnHeight.toInt()} mm")
        canvas.drawHDim(elevLeft, elevLeft + elevW, elevTop + elevH + 30f, "b=${columnWidth.toInt()}")

        canvas.drawTextCentered("COLUMN ELEVATION", elevLeft + elevW / 2f, elevTop - 30f, titleP)

        // Cross-section (right side)
        val csCx = W * 0.65f; val csCy = H * 0.35f
        val isCircular = sectionType.contains("Circular", ignoreCase = true) ||
                          sectionType.contains("CIRCULAR", ignoreCase = true)

        if (isCircular) {
            // ── Circular cross-section ──
            val csRadius = columnWidth.toFloat() * 0.4f  // use width as diameter
            canvas.drawCircle(csCx, csCy, csRadius, fillPaint(CONCRETE))
            canvas.drawCircle(csCx, csCy, csRadius, outlineP)

            // Circular tie
            val tieRadius = csRadius - cover.toFloat()
            canvas.drawCircle(csCx, csCy, tieRadius, createPaint(STIRRUP, 1.5f))

            // Bars in circular pattern
            val csBarR = maxOf(barDia.toFloat() * 0.5f, 4f)
            val barCircleR = tieRadius - csBarR - 2f
            val barPositionsCircular = mutableListOf<Offset>()
            for (i in 0 until numBars) {
                val angle = 2 * Math.PI * i / numBars - Math.PI / 2
                barPositionsCircular.add(Offset(
                    csCx + (barCircleR * kotlin.math.cos(angle)).toFloat(),
                    csCy + (barCircleR * kotlin.math.sin(angle)).toFloat()
                ))
            }
            barPositionsCircular.forEachIndexed { idx, pos ->
                canvas.drawRebar(pos.x, pos.y, csBarR, REBAR_BLUE)
                val mark = getCircleNumber(idx + 1)
                canvas.drawTextCentered(mark, pos.x, pos.y - csBarR - 6f, textPaint(DIM_TEXT, 14f, true))
            }

            // Section dimensions
            canvas.drawHDim(csCx - csRadius, csCx + csRadius, csCy + csRadius + 15f, "Ø${columnWidth.toInt()} mm", 20f)
            canvas.drawTextCentered("SECTION A-A", csCx, csCy - csRadius - 20f, titleP)
        } else {
            // ── Rectangular cross-section (original logic) ──
            val csW2 = columnWidth.toFloat() * 0.8f
            val csH2 = columnDepth.toFloat() * 0.8f
            val csLeft = csCx - csW2 / 2f; val csTop2 = csCy - csH2 / 2f

            canvas.drawRect(csLeft, csTop2, csLeft + csW2, csTop2 + csH2, fillPaint(CONCRETE))
            canvas.drawRect(csLeft, csTop2, csLeft + csW2, csTop2 + csH2, outlineP)

            // Tie in section
            val csCover = cover.toFloat()
            canvas.drawRect(csLeft + csCover, csTop2 + csCover, csLeft + csW2 - csCover, csTop2 + csH2 - csCover, createPaint(STIRRUP, 1.5f))

            // Bars in section
            val effW = csW2 - 2 * csCover
            val effH = csH2 - 2 * csCover
            val csBarR = maxOf(barDia.toFloat() * 0.5f, 4f)
            val barPositions = mutableListOf<Offset>()
            barPositions.add(Offset(csLeft + csCover + csBarR, csTop2 + csCover + csBarR))
            barPositions.add(Offset(csLeft + csW2 - csCover - csBarR, csTop2 + csCover + csBarR))
            barPositions.add(Offset(csLeft + csCover + csBarR, csTop2 + csH2 - csCover - csBarR))
            barPositions.add(Offset(csLeft + csW2 - csCover - csBarR, csTop2 + csH2 - csCover - csBarR))

            val remaining = numBars - 4
            if (remaining > 0) {
                val perSide = remaining / 4
                val extra = remaining % 4
                for (side in 0 until 4) {
                    val count = perSide + if (side < extra) 1 else 0
                    for (i in 1..count) {
                        val t = i.toFloat() / (count + 1)
                        when (side) {
                            0 -> barPositions.add(Offset(csLeft + csCover + csBarR + t * (effW - 2 * csBarR), csTop2 + csCover + csBarR))
                            1 -> barPositions.add(Offset(csLeft + csW2 - csCover - csBarR, csTop2 + csCover + csBarR + t * (effH - 2 * csBarR)))
                            2 -> barPositions.add(Offset(csLeft + csCover + csBarR + t * (effW - 2 * csBarR), csTop2 + csH2 - csCover - csBarR))
                            3 -> barPositions.add(Offset(csLeft + csCover + csBarR, csTop2 + csCover + csBarR + t * (effH - 2 * csBarR)))
                        }
                    }
                }
            }

            barPositions.forEachIndexed { idx, pos ->
                canvas.drawRebar(pos.x, pos.y, csBarR, REBAR_BLUE)
                val mark = getCircleNumber(idx + 1)
                canvas.drawTextCentered(mark, pos.x, pos.y - csBarR - 6f, textPaint(DIM_TEXT, 14f, true))
            }

            // Section dimensions
            canvas.drawHDim(csLeft, csLeft + csW2, csTop2 + csH2 + 15f, "${columnWidth.toInt()} mm (b)", 20f)
            canvas.drawVDim(csTop2, csTop2 + csH2, csLeft + csW2 + 15f, "${columnDepth.toInt()} mm (d)", 20f)
            canvas.drawTextCentered("SECTION A-A", csCx, csTop2 - 20f, titleP)
        }

        // Rebar table
        val tieTypeLabel = if (isSpiral) "Spiral" else "Ties"
        val tieSpacingLabel = if (isSpiral) "${spiralPitch.toInt()}mm" else "${tieSpacing.toInt()}mm"
        drawRebarTable(canvas, 
            x = 100f, y = H * 0.65f,
            data = listOf(
                listOf("Mark", "Dia", "No.", "Type", "Spacing"),
                listOf("M1", "${barDia.toInt()}mm", "$numBars", "Main", "-"),
                listOf("T1", "${tieDia.toInt()}mm", "-", tieTypeLabel, tieSpacingLabel)
            )
        )

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Column Detail")

        return bitmap
    }

    // ========== GENERATE SLAB DRAWING ==========
    // Legacy function — kept for backward compatibility. Renders a generic
    // solid-slab-style drawing. For type-specific drawings, use
    // [generateSlabDrawingByType] instead.
    fun generateSlabDrawing(
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double = 25.0
    ): Bitmap {
        val W = 1400; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)
        val dimP = createPaint(DIM_TEXT, 1f)

        // ===== PLAN VIEW (top-left, larger area) =====
        val planL = 80f; val planT = 80f
        val maxPlanW = 550f; val maxPlanH = 420f
        val scale = min(maxPlanW / spanX.toFloat(), maxPlanH / spanY.toFloat()) * 0.85f
        val planW = spanX.toFloat() * scale; val planH = spanY.toFloat() * scale

        // Slab outline with fill
        canvas.drawRect(planL, planT, planL + planW, planT + planH, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + planW, planT + planH, outlineP)

        // Concrete hatch pattern
        canvas.drawHatch(planL, planT, planW, planH, 18f)

        // Main bars (short span Lx) run ALONG Lx → HORIZONTAL lines on plan
        // In plan view: X-axis = horizontal (spanX=Lx), main bars span along X → drawn as horizontal lines
        val mainP = createPaint(REBAR_BLUE, 2.5f)
        val scaledMainSpacing = mainSpacing.toFloat() * scale
        val visibleMainSpacing = maxOf(scaledMainSpacing, 15f) // minimum visible spacing
        var my_main = planT + visibleMainSpacing / 2f
        var mainBarCount = 0
        while (my_main < planT + planH - visibleMainSpacing / 2f && mainBarCount < 40) {
            canvas.drawLine(planL + 8f, my_main, planL + planW - 8f, my_main, mainP)
            my_main += visibleMainSpacing
            mainBarCount++
        }

        // Distribution bars (long span Ly) run ALONG Ly → VERTICAL lines on plan
        // In plan view: Y-axis = vertical (spanY=Ly), dist bars span along Y → drawn as vertical lines
        val distP = createPaint(STIRRUP, 2f)
        val scaledDistSpacing = distSpacing.toFloat() * scale
        val visibleDistSpacing = maxOf(scaledDistSpacing, 15f)
        var mx_dist = planL + visibleDistSpacing / 2f
        var distBarCount = 0
        while (mx_dist < planL + planW - visibleDistSpacing / 2f && distBarCount < 40) {
            canvas.drawLine(mx_dist, planT + 8f, mx_dist, planT + planH - 8f, distP)
            mx_dist += visibleDistSpacing
            distBarCount++
        }

        // Support indicators (edges)
        val supportP = createPaint(SUPPORT, 2f)
        val hatchP = createPaint(HATCH, 0.8f)
        // Bottom support (hatched)
        for (i in 0..8) {
            val sx = planL + i * planW / 8f
            canvas.drawLine(sx, planT + planH, sx + 10f, planT + planH + 12f, hatchP)
        }
        canvas.drawLine(planL, planT + planH + 12f, planL + planW, planT + planH + 12f, supportP)
        // Top support
        for (i in 0..8) {
            val sx = planL + i * planW / 8f
            canvas.drawLine(sx, planT, sx + 10f, planT - 12f, hatchP)
        }
        canvas.drawLine(planL, planT - 12f, planL + planW, planT - 12f, supportP)

        // Plan dimensions (bilingual labels)
        canvas.drawHDim(planL, planL + planW, planT + planH + 25f, "${(spanX * 1000).toInt()} mm (Lx)", offset = 25f)
        canvas.drawVDim(planT, planT + planH, planL - 25f, "${(spanY * 1000).toInt()} mm (Ly)", offset = 25f)
        
        // Add reinforcing bar labels in plan
        canvas.drawTextCentered("Lx: ${(spanX*1000).toInt()}", planL + planW/2f, planT + planH + 60f, textPaint(DIM_TEXT, 14f))

        // Plan title (bilingual)
        canvas.drawTextCentered("SLAB REINFORCEMENT PLAN", planL + planW / 2f, planT - 35f, textPaint(DIM_TEXT, 22f, true))
        
        // [AUDIT: PRECISION] Show thickness in plan
        val fadedWhite = Color.argb(128, 255, 255, 255)
        canvas.drawTextCentered("t = ${thickness.toInt()} mm", planL + planW / 2f, planT + planH / 2f, textPaint(fadedWhite, 18f, true))

        // Legend in plan area (bilingual)
        val legX = planL + 10f; val legY = planT + planH - 55f
        canvas.drawLine(legX, legY, legX + 25f, legY, mainP)
        canvas.drawBilingualText(
            "Main ${mainDia.toInt()}mm @ ${mainSpacing.toInt()}mm",
            legX + 30f, legY + 8f, DIM_TEXT, 14f
        )
        canvas.drawLine(legX, legY + 18f, legX + 25f, legY + 18f, distP)
        canvas.drawBilingualText(
            "Dist ${distDia.toInt()}mm @ ${distSpacing.toInt()}mm",
            legX + 30f, legY + 26f, DIM_TEXT, 14f
        )

        // ===== CROSS SECTION B-B (right side) =====
        val secL = W * 0.52f; val secT = 100f
        val secViewW = planW * 0.75f
        // Scale section height to be visible (thickness is in mm, spans in m)
        val secScale = secViewW / (spanX.toFloat())
        val secH = thickness.toFloat() / 1000f * secScale * 4f // exaggerate thickness for visibility
        val actualSecH = maxOf(secH, 40f) // minimum visible height

        // Concrete body
        canvas.drawRect(secL, secT, secL + secViewW, secT + actualSecH, fillPaint(CONCRETE))
        canvas.drawRect(secL, secT, secL + secViewW, secT + actualSecH, outlineP)

        // Cover zone
        val covPx = cover.toFloat() / 1000f * secScale * 4f
        val visCover = maxOf(covPx, 8f)

        // Bottom main bars in section (circles)
        val barR = maxOf(mainDia.toFloat() * 0.4f, 4f)
        val numBarsInSection = SlabSectionBars.drawn(spanX * 1000, mainSpacing, SlabSectionBars.MAIN_LIMIT)
        val barStartX = secL + visCover + barR
        val barEndX = secL + secViewW - visCover - barR
        for (i in 0 until numBarsInSection) {
            val bx = if (numBarsInSection <= 1) secL + secViewW / 2f
                      else barStartX + i * (barEndX - barStartX) / (numBarsInSection - 1)
            canvas.drawRebar(bx, secT + actualSecH - visCover - barR, barR, REBAR_BLUE)
        }

        // Distribution bars ABOVE main bars at bottom (both layers at bottom per engineering practice)
        // [FIX: Distribution bars were incorrectly drawn at TOP — moved to bottom, above main bars]
        val distBarR = maxOf(distDia.toFloat() * 0.35f, 3f)
        val numDistBars = SlabSectionBars.drawn(spanX * 1000, distSpacing, SlabSectionBars.DIST_LIMIT)
        val distStartX = secL + visCover + distBarR
        val distEndX = secL + secViewW - visCover - distBarR
        val distY = secT + actualSecH - visCover - barR - distBarR - 2f  // just above main bars
        for (i in 0 until numDistBars) {
            val dx = if (numDistBars <= 1) secL + secViewW / 2f
                      else distStartX + i * (distEndX - distStartX) / (numDistBars - 1)
            canvas.drawRebar(dx, distY, distBarR, STIRRUP)
        }

        // Section dimensions
        canvas.drawHDim(secL, secL + secViewW, secT + actualSecH + 20f, "${(spanX * 1000).toInt()} mm")
        canvas.drawVDim(secT, secT + actualSecH, secL + secViewW + 20f, "t=${thickness.toInt()}mm", offset = 25f)
        // Cover dimension
        val coverDimX = secL + secViewW + 10f
        canvas.drawLine(coverDimX - 5f, secT, coverDimX + 5f, secT, dimP)
        canvas.drawLine(coverDimX, secT, coverDimX, secT + visCover, dimP)
        canvas.drawLine(coverDimX - 5f, secT + visCover, coverDimX + 5f, secT + visCover, dimP)
        canvas.drawBilingualText("cover=${cover.toInt()}", coverDimX + 8f, secT + visCover / 2f + 5f, DIM_TEXT, 14f)

        // Top support bars (negative moment reinforcement at supports — NOT distribution bars)
        // [FIX: Added proper top steel for continuous slabs, matching Compose drawing behavior]
        val topBarR = maxOf(mainDia.toFloat() * 0.35f, 3f)
        val topBarCount = SlabSectionBars.drawn(spanX * 1000, mainSpacing, SlabSectionBars.TOP_LIMIT)
        if (topBarCount > 1) {
            val topBarStep = (secViewW * 0.3f) / (topBarCount - 1)
            for (i in 0 until topBarCount) {
                // Left support top bars
                val bx1 = secL + 10f + i * topBarStep
                canvas.drawRebar(bx1, secT + visCover + topBarR, topBarR, TOP_REBAR)
                // Right support top bars
                val bx2 = secL + secViewW - 10f - i * topBarStep
                canvas.drawRebar(bx2, secT + visCover + topBarR, topBarR, TOP_REBAR)
            }
        }

        // Section title (bilingual)
        canvas.drawTextCentered("SECTION B-B", secL + secViewW / 2f, secT - 20f, textPaint(DIM_TEXT, 18f, true))

        // A section draws a representation, not a census: a 10 m slab at 100 mm holds 101 bars and the section has a
        // few hundred pixels. When it draws fewer than the run holds, the sheet says so here, where the reader is
        // looking at the bars. Nothing reads a number back from these circles - the schedule states the spacing and
        // the take-off states the counts.
        if (SlabSectionBars.indicative(spanX * 1000, mainSpacing, SlabSectionBars.MAIN_LIMIT) ||
            SlabSectionBars.indicative(spanX * 1000, distSpacing, SlabSectionBars.DIST_LIMIT)
        ) {
            canvas.drawTextCentered(
                SlabSectionBars.INDICATIVE_NOTE,
                secL + secViewW / 2f, secT - 6f, textPaint(DIM_TEXT, 12f, false)
            )
        }

        // ===== REINFORCEMENT SCHEDULE TABLE (bottom) =====
        drawRebarTable(canvas,
            x = 80f, y = H * 0.6f,
            data = listOf(
                listOf("Mark", "Dia (mm)", "Direction", "Spacing (mm)", "Layer", "Length (mm)"),
                listOf("M1", "${mainDia.toInt()}", "Short span (Lx)", "@ ${mainSpacing.toInt()} c/c", "Bottom", "${(spanX * 1000).toInt()}"),
                listOf("D1", "${distDia.toInt()}", "Long span (Ly)", "@ ${distSpacing.toInt()} c/c", "Bottom", "${(spanY * 1000).toInt()}"),
                listOf("T1", "${mainDia.toInt()}", "Top support (neg. moment)", "@ ${mainSpacing.toInt()} c/c", "Top", "—")
            )
        )

        // ===== TITLE BLOCK =====
        drawTitleBlock(canvas, W - 320f, H - 70f, 320f, 70f, "Slab Reinforcement Detail")

        // Scale note (bilingual)
        canvas.drawBilingualText("Scale: Not to scale - For reference only", 80f, H - 20f, DIM_TEXT, 12f)

        return bitmap
    }

// ========== GENERATE SLAB DRAWING BY TYPE ==========
    // Type-aware slab drawing generator. Dispatches to specialized drawing
    // functions based on the SlabType enum value.
    //
    // SOLID       → standard two-way solid slab (main + distribution bars)
    // FLAT        → flat slab with drop panels at column locations
    // HOLLOW_BLOCK → Hordi slab with ribs + voids (one-way ribbed)
    // WAFFLE      → two-way ribbed slab with voids in both directions
    // POST_TENSION → flat slab with parabolic tendon profile
    fun generateSlabDrawingByType(
        slabType: com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType,
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double = 25.0,
        dropPanelSize: Double = 0.0,
        dropPanelThickness: Double = 0.0,
        ribWidth: Double = 100.0,
        ribSpacing: Double = 500.0,
        columnSize: Double = 400.0,
        spansInMm: Boolean = false
    ): Bitmap {
        // Unit contract: spanX/spanY are metres unless spansInMm is true. The flat,
        // hollow-block and waffle drawings work in millimetres (column, drop panel,
        // rib width and spacing are mm), so spans are normalised to mm for them.
        val spanXmm = SlabDrawingUnits.spanToMm(spanX, spansInMm)
        val spanYmm = SlabDrawingUnits.spanToMm(spanY, spansInMm)
        return when (slabType) {
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.SOLID ->
                generateSolidSlabDrawing(spanX, spanY, thickness, mainDia, mainSpacing, distDia, distSpacing, cover)
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.FLAT ->
                generateFlatSlabDrawing(spanXmm, spanYmm, thickness, mainDia, mainSpacing, distDia, distSpacing, cover, dropPanelSize, dropPanelThickness, columnSize)
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.HOLLOW_BLOCK ->
                generateHordiSlabDrawing(spanXmm, spanYmm, thickness, mainDia, mainSpacing, distDia, distSpacing, cover, ribWidth, ribSpacing)
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.WAFFLE ->
                generateWaffleSlabDrawing(spanXmm, spanYmm, thickness, mainDia, mainSpacing, distDia, distSpacing, cover, ribWidth, ribSpacing)
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.POST_TENSION ->
                generatePostTensionSlabDrawing(spanX, spanY, thickness, mainDia, mainSpacing, distDia, distSpacing, cover)
        }
    }

    // ---- SOLID SLAB ----
    private fun generateSolidSlabDrawing(
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double
    ): Bitmap {
        // Delegate to legacy implementation (it draws a proper solid slab)
        return generateSlabDrawing(spanX, spanY, thickness, mainDia, mainSpacing, distDia, distSpacing, cover)
    }

    // ---- FLAT SLAB (with drop panels) ----
    private fun generateFlatSlabDrawing(
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double, dropPanelSize: Double, dropPanelThickness: Double, columnSize: Double
    ): Bitmap {
        val W = 1400; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)

        // ===== PLAN VIEW (left, larger) =====
        val planL = 80f; val planT = 80f
        val maxPlanW = 550f; val maxPlanH = 420f
        val scale = min(maxPlanW / spanX.toFloat(), maxPlanH / spanY.toFloat()) * 0.85f
        val planW = spanX.toFloat() * scale
        val planH = spanY.toFloat() * scale

        // Slab body
        canvas.drawRect(planL, planT, planL + planW, planT + planH, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + planW, planT + planH, outlineP)
        canvas.drawHatch(planL, planT, planW, planH, 22f)

        // Drop panels at column locations (4 corners + center if span > 1 bay)
        val hasDropPanel = dropPanelSize > 0.0
        val dpSize = if (hasDropPanel) (dropPanelSize.toFloat() * scale).coerceAtLeast(40f) else 0f
        val colSize = (columnSize.toFloat() * scale).coerceAtLeast(15f)
        val dpColor = Color.parseColor("#8A8A8A")
        val colColor = Color.parseColor("#505050")

        // Place drop panels at 4 corners + center
        val dropPositions = listOf(
            planL to planT,
            planL + planW to planT,
            planL to planT + planH,
            planL + planW to planT + planH,
            planL + planW / 2f to planT + planH / 2f
        )
        dropPositions.forEach { (cx, cy) ->
            // Drop panel (lighter shade)
            if (hasDropPanel) {
                canvas.drawRect(cx - dpSize / 2f, cy - dpSize / 2f, cx + dpSize / 2f, cy + dpSize / 2f, fillPaint(dpColor))
                canvas.drawRect(cx - dpSize / 2f, cy - dpSize / 2f, cx + dpSize / 2f, cy + dpSize / 2f, outlineP)
            }
            // Column (darker shade, smaller)
            canvas.drawRect(cx - colSize / 2f, cy - colSize / 2f, cx + colSize / 2f, cy + colSize / 2f, fillPaint(colColor))
            canvas.drawRect(cx - colSize / 2f, cy - colSize / 2f, cx + colSize / 2f, cy + colSize / 2f, outlineP)
        }

        // Main bars (X-direction, horizontal lines on plan)
        val mainP = createPaint(REBAR_BLUE, 2f)
        val scaledMainSpacing = mainSpacing.toFloat() * scale
        val visMainSp = maxOf(scaledMainSpacing, 15f)
        var my = planT + visMainSp / 2f
        var mainBarCount = 0
        while (my < planT + planH - visMainSp / 2f && mainBarCount < 40) {
            canvas.drawLine(planL + 8f, my, planL + planW - 8f, my, mainP)
            my += visMainSp; mainBarCount++
        }

        // Distribution bars (Y-direction, vertical lines on plan)
        val distP = createPaint(STIRRUP, 2f)
        val scaledDistSp = distSpacing.toFloat() * scale
        val visDistSp = maxOf(scaledDistSp, 15f)
        var dx = planL + visDistSp / 2f
        var distBarCount = 0
        while (dx < planL + planW - visDistSp / 2f && distBarCount < 40) {
            canvas.drawLine(dx, planT + 8f, dx, planT + planH - 8f, distP)
            dx += visDistSp; distBarCount++
        }

        // Dimensions
        canvas.drawHDim(planL, planL + planW, planT + planH + 25f, "${SlabDrawingUnits.mmLabel(spanX)} (Lx)", offset = 25f)
        canvas.drawVDim(planT, planT + planH, planL - 25f, "${SlabDrawingUnits.mmLabel(spanY)} (Ly)", offset = 25f)
        canvas.drawTextCentered("FLAT SLAB PLAN — DROP PANELS", planL + planW / 2f, planT - 35f, textPaint(DIM_TEXT, 22f, true))

        // Legend
        val legX = planL + 10f; val legY = planT + planH - 75f
        canvas.drawRect(legX, legY, legX + 20f, legY + 14f, fillPaint(dpColor))
        canvas.drawBilingualText("Drop Panel", legX + 26f, legY + 12f, DIM_TEXT, 14f)
        canvas.drawRect(legX, legY + 20f, legX + 20f, legY + 34f, fillPaint(colColor))
        canvas.drawBilingualText("Column", legX + 26f, legY + 32f, DIM_TEXT, 14f)
        canvas.drawLine(legX, legY + 44f, legX + 25f, legY + 44f, mainP)
        canvas.drawBilingualText("Main ${mainDia.toInt()}@${mainSpacing.toInt()}", legX + 30f, legY + 50f, DIM_TEXT, 13f)
        canvas.drawLine(legX, legY + 60f, legX + 25f, legY + 60f, distP)
        canvas.drawBilingualText("Dist ${distDia.toInt()}@${distSpacing.toInt()}", legX + 30f, legY + 66f, DIM_TEXT, 13f)

        // ===== CROSS SECTION (right) =====
        val secL = W * 0.55f; val secT = 100f
        val secViewW = planW * 0.75f
        val secScale = secViewW / spanX.toFloat()
        val secH = maxOf(thickness.toFloat() * secScale * 4f, 40f)
        val dpH = if (dropPanelThickness > 0.0) maxOf(dropPanelThickness.toFloat() * secScale * 4f, 20f) else 0f

        // Drop panel zone (left + right — represents column strip)
        if (dpH > 0f) {
            canvas.drawRect(secL, secT, secL + 60f, secT + secH + dpH, fillPaint(Color.parseColor("#8A8A8A")))
            canvas.drawRect(secL + secViewW - 60f, secT, secL + secViewW, secT + secH + dpH, fillPaint(Color.parseColor("#8A8A8A")))
        }

        // Slab body
        canvas.drawRect(secL, secT + dpH, secL + secViewW, secT + secH + dpH, fillPaint(CONCRETE))
        canvas.drawRect(secL, secT + dpH, secL + secViewW, secT + secH + dpH, outlineP)

        // Column below
        val colW = (columnSize.toFloat() * secScale).coerceAtLeast(20f)
        canvas.drawRect(secL + 30f - colW / 2f, secT + secH + dpH, secL + 30f + colW / 2f, secT + secH + dpH + 30f, fillPaint(Color.parseColor("#505050")))
        canvas.drawRect(secL + secViewW - 30f - colW / 2f, secT + secH + dpH, secL + secViewW - 30f + colW / 2f, secT + secH + dpH + 30f, fillPaint(Color.parseColor("#505050")))

        // Bottom bars in section
        val barR = maxOf(mainDia.toFloat() * 0.4f, 4f)
        val numBars = minOf((spanX / mainSpacing).toInt(), 12)
        val barStartX = secL + 10f + barR
        val barEndX = secL + secViewW - 10f - barR
        for (i in 0 until numBars) {
            val bx = if (numBars <= 1) secL + secViewW / 2f
                     else barStartX + i * (barEndX - barStartX) / (numBars - 1)
            canvas.drawRebar(bx, secT + secH + dpH - 8f - barR, barR, REBAR_BLUE)
        }

        // Dimensions
        canvas.drawHDim(secL, secL + secViewW, secT + secH + dpH + 50f, "${SlabDrawingUnits.mmLabel(spanX)}")
        canvas.drawVDim(secT, secT + secH + dpH, secL + secViewW + 20f, if (dropPanelThickness > 0.0) "t=${thickness.toInt()}mm + DP=${dropPanelThickness.toInt()}mm" else "t=${thickness.toInt()}mm", offset = 25f)
        canvas.drawTextCentered("SECTION A-A (WITH DROP PANEL)", secL + secViewW / 2f, secT - 20f, textPaint(DIM_TEXT, 18f, true))

        // ===== TABLE =====
        drawRebarTable(canvas,
            x = 80f, y = H * 0.6f,
            data = listOf(
                listOf("Mark", "Dia", "Direction", "Spacing", "Layer", "Length"),
                listOf("M1", "${mainDia.toInt()}", "Short span Lx", "@ ${mainSpacing.toInt()} c/c", "Bottom", "${spanX.toInt()}"),
                listOf("D1", "${distDia.toInt()}", "Long span Ly", "@ ${distSpacing.toInt()} c/c", "Bottom", "${spanY.toInt()}")
            )
        )
        drawTitleBlock(canvas, W - 320f, H - 70f, 320f, 70f, "Flat Slab Detail")
        canvas.drawBilingualText("Scale: Not to scale", 80f, H - 20f, DIM_TEXT, 12f)
        return bitmap
    }

    // ---- HORDI (HOLLOW BLOCK) SLAB — one-way ribbed ----
    private fun generateHordiSlabDrawing(
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double, ribWidth: Double, ribSpacing: Double
    ): Bitmap {
        val W = 1400; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)

        // ===== PLAN VIEW =====
        val planL = 80f; val planT = 80f
        val maxPlanW = 550f; val maxPlanH = 420f
        val scale = min(maxPlanW / spanX.toFloat(), maxPlanH / spanY.toFloat()) * 0.85f
        val planW = spanX.toFloat() * scale
        val planH = spanY.toFloat() * scale

        // Outer slab outline
        canvas.drawRect(planL, planT, planL + planW, planT + planH, fillPaint(Color.parseColor("#3A3A4E")))
        canvas.drawRect(planL, planT, planL + planW, planT + planH, outlineP)

        // Ribs (horizontal lines = ribs running along spanX direction)
        // Each rib is ribWidth mm wide, spaced ribSpacing mm apart
        val ribW = maxOf(ribWidth.toFloat() * scale, 8f)
        val ribSp = maxOf(ribSpacing.toFloat() * scale, 30f)
        val ribP = createPaint(CONCRETE, 0f)
        ribP.style = Paint.Style.FILL

        var ry = planT + 5f
        var ribIdx = 0
        while (ry < planT + planH - 5f && ribIdx < 25) {
            // Rib (concrete strip)
            canvas.drawRect(planL + 5f, ry, planL + planW - 5f, ry + ribW, ribP)
            canvas.drawRect(planL + 5f, ry, planL + planW - 5f, ry + ribW, outlineP)

            // Hollow blocks (voids) between ribs — shown as lighter rectangles
            if (ry + ribW + 5f < planT + planH - 5f) {
                val voidTop = ry + ribW
                val voidBot = minOf(ry + ribSp, planT + planH - 5f)
                if (voidBot > voidTop + 5f) {
                    val voidPaint = fillPaint(Color.parseColor("#1F1F2E"))
                    // Draw multiple void blocks along the rib
                    val blockW = 80f
                    var vx = planL + 15f
                    while (vx + blockW < planL + planW - 15f) {
                        canvas.drawRect(vx, voidTop + 3f, vx + blockW, voidBot - 3f, voidPaint)
                        // Hollow block outline (dashed look — small marks)
                        val dashP = createPaint(Color.parseColor("#666666"), 0.6f)
                        canvas.drawRect(vx, voidTop + 3f, vx + blockW, voidBot - 3f, dashP)
                        vx += blockW + 10f
                    }
                }
            }
            ry += ribSp
            ribIdx++
        }

        // Solid strip at perimeter (perimeter beam)
        val perimW = 20f
        canvas.drawRect(planL, planT, planL + planW, planT + perimW, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + planW, planT + perimW, outlineP)
        canvas.drawRect(planL, planT + planH - perimW, planL + planW, planT + planH, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT + planH - perimW, planL + planW, planT + planH, outlineP)
        canvas.drawRect(planL, planT, planL + perimW, planT + planH, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + perimW, planT + planH, outlineP)
        canvas.drawRect(planL + planW - perimW, planT, planL + planW, planT + planH, fillPaint(CONCRETE))
        canvas.drawRect(planL + planW - perimW, planT, planL + planW, planT + planH, outlineP)

        // Main reinforcement in ribs (top — visible as red dots along each rib)
        val ribMainP = createPaint(REBAR_BLUE, 2f)
        ry = planT + 5f
        ribIdx = 0
        while (ry < planT + planH - 5f && ribIdx < 25) {
            // Bottom main bar in rib (dot in middle)
            canvas.drawCircle(planL + planW / 2f, ry + ribW / 2f, 3f, fillPaint(REBAR_BLUE))
            ry += ribSp
            ribIdx++
        }

        // Dimensions
        canvas.drawHDim(planL, planL + planW, planT + planH + 25f, "${SlabDrawingUnits.mmLabel(spanX)} (Lx)", offset = 25f)
        canvas.drawVDim(planT, planT + planH, planL - 25f, "${SlabDrawingUnits.mmLabel(spanY)} (Ly)", offset = 25f)
        canvas.drawTextCentered("HORDI SLAB PLAN — RIBS & VOID BLOCKS", planL + planW / 2f, planT - 35f, textPaint(DIM_TEXT, 22f, true))

        // Legend
        val legX = planL + 10f; val legY = planT + 10f
        canvas.drawRect(legX, legY, legX + 18f, legY + 12f, fillPaint(CONCRETE))
        canvas.drawBilingualText("Rib", legX + 24f, legY + 10f, DIM_TEXT, 13f)
        canvas.drawRect(legX, legY + 18f, legX + 18f, legY + 30f, fillPaint(Color.parseColor("#1F1F2E")))
        canvas.drawBilingualText("Hollow Block", legX + 24f, legY + 28f, DIM_TEXT, 13f)
        canvas.drawCircle(legX + 9f, legY + 40f, 3f, fillPaint(REBAR_BLUE))
        canvas.drawBilingualText("Main bar ${mainDia.toInt()}mm", legX + 24f, legY + 44f, DIM_TEXT, 13f)

        // ===== CROSS SECTION (showing ribs + voids + blocks) =====
        val secL = W * 0.55f; val secT = 100f
        val secViewW = planW * 0.75f
        val secH = maxOf(thickness.toFloat() * 0.3f, 60f)
        val blockH = secH * 0.55f

        // Top concrete flange
        canvas.drawRect(secL, secT, secL + secViewW, secT + (secH - blockH), fillPaint(CONCRETE))
        canvas.drawRect(secL, secT, secL + secViewW, secT + (secH - blockH), outlineP)

        // Ribs + hollow blocks (alternating)
        val numRibs = 5
        val ribSecW = secViewW / (numRibs * 2 - 1) * 0.7f
        val blockSecW = secViewW / (numRibs * 2 - 1) * 1.3f
        var sx = secL
        for (i in 0 until numRibs) {
            // Rib (concrete column down to bottom)
            canvas.drawRect(sx, secT, sx + ribSecW, secT + secH, fillPaint(CONCRETE))
            canvas.drawRect(sx, secT, sx + ribSecW, secT + secH, outlineP)

            // Bottom main bar in rib
            canvas.drawRebar(sx + ribSecW / 2f, secT + secH - 8f, 4f, REBAR_BLUE)

            // Stirrup in rib
            val stirP = createPaint(STIRRUP, 1f)
            canvas.drawRect(sx + 4f, secT + (secH - blockH) + 4f, sx + ribSecW - 4f, secT + secH - 4f, stirP)

            sx += ribSecW
            // Hollow block (void)
            if (i < numRibs - 1) {
                canvas.drawRect(sx, secT + (secH - blockH), sx + blockSecW, secT + secH, fillPaint(Color.parseColor("#1F1F2E")))
                val dashP = createPaint(Color.parseColor("#888888"), 0.8f)
                canvas.drawRect(sx, secT + (secH - blockH), sx + blockSecW, secT + secH, dashP)
                sx += blockSecW
            }
        }

        // Dimensions
        canvas.drawHDim(secL, secL + secViewW, secT + secH + 20f, "${SlabDrawingUnits.mmLabel(spanX)}")
        canvas.drawVDim(secT, secT + secH, secL + secViewW + 20f, "t=${thickness.toInt()}mm", offset = 25f)
        canvas.drawTextCentered("SECTION A-A — RIBS & BLOCKS", secL + secViewW / 2f, secT - 20f, textPaint(DIM_TEXT, 18f, true))

        // ===== TABLE =====
        drawRebarTable(canvas,
            x = 80f, y = H * 0.6f,
            data = listOf(
                listOf("Mark", "Dia", "Location", "Spacing", "Length"),
                listOf("R1", "${mainDia.toInt()}", "Rib bottom", "ribs @ ${ribSpacing.toInt()} mm", "${spanX.toInt()}"),
                listOf("T1", if (distDia > 0.0) "${distDia.toInt()}" else "-", "Slab top", if (distDia > 0.0) "@ ${distSpacing.toInt()} mm" else "not designed", "${spanY.toInt()}"),
                listOf("S1", "-", "Rib stirrups", "not designed", "-")
            )
        )
        drawTitleBlock(canvas, W - 320f, H - 70f, 320f, 70f, "Hordi Slab Detail")
        canvas.drawBilingualText("Scale: Not to scale", 80f, H - 20f, DIM_TEXT, 12f)
        return bitmap
    }

    // ---- WAFFLE SLAB — two-way ribbed ----
    private fun generateWaffleSlabDrawing(
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double, ribWidth: Double, ribSpacing: Double
    ): Bitmap {
        val W = 1400; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)

        // ===== PLAN VIEW =====
        val planL = 80f; val planT = 80f
        val maxPlanW = 550f; val maxPlanH = 420f
        val scale = min(maxPlanW / spanX.toFloat(), maxPlanH / spanY.toFloat()) * 0.85f
        val planW = spanX.toFloat() * scale
        val planH = spanY.toFloat() * scale

        // Background (darker = voids)
        canvas.drawRect(planL, planT, planL + planW, planT + planH, fillPaint(Color.parseColor("#1F1F2E")))
        canvas.drawRect(planL, planT, planL + planW, planT + planH, outlineP)

        // Ribs in BOTH directions (forming a grid)
        val ribSp = maxOf(ribSpacing.toFloat() * scale, 30f)
        val ribW = maxOf(ribWidth.toFloat() * scale, 8f)

        // Vertical ribs (X-direction)
        var vx = planL + ribSp / 2f
        var vCount = 0
        while (vx < planL + planW - ribSp / 2f && vCount < 25) {
            canvas.drawRect(vx - ribW / 2f, planT + 5f, vx + ribW / 2f, planT + planH - 5f, fillPaint(CONCRETE))
            vx += ribSp; vCount++
        }

        // Horizontal ribs (Y-direction)
        var hy = planT + ribSp / 2f
        var hCount = 0
        while (hy < planT + planH - ribSp / 2f && hCount < 25) {
            canvas.drawRect(planL + 5f, hy - ribW / 2f, planL + planW - 5f, hy + ribW / 2f, fillPaint(CONCRETE))
            hy += ribSp; hCount++
        }

        // Solid head zone at column locations (perimeter ~1/4 of span)
        val headW = minOf(planW * 0.2f, 100f)
        // 4 corners
        canvas.drawRect(planL, planT, planL + headW, planT + headW, fillPaint(CONCRETE))
        canvas.drawRect(planL + planW - headW, planT, planL + planW, planT + headW, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT + planH - headW, planL + headW, planT + planH, fillPaint(CONCRETE))
        canvas.drawRect(planL + planW - headW, planT + planH - headW, planL + planW, planT + planH, fillPaint(CONCRETE))

        // Re-draw outline on top
        canvas.drawRect(planL, planT, planL + planW, planT + planH, outlineP)

        // Dimensions
        canvas.drawHDim(planL, planL + planW, planT + planH + 25f, "${SlabDrawingUnits.mmLabel(spanX)} (Lx)", offset = 25f)
        canvas.drawVDim(planT, planT + planH, planL - 25f, "${SlabDrawingUnits.mmLabel(spanY)} (Ly)", offset = 25f)
        canvas.drawTextCentered("WAFFLE SLAB PLAN — TWO-WAY RIBS", planL + planW / 2f, planT - 35f, textPaint(DIM_TEXT, 22f, true))

        // Legend
        val legX = planL + 10f; val legY = planT + 10f
        canvas.drawRect(legX, legY, legX + 18f, legY + 12f, fillPaint(CONCRETE))
        canvas.drawBilingualText("Rib", legX + 24f, legY + 10f, DIM_TEXT, 13f)
        canvas.drawRect(legX, legY + 18f, legX + 18f, legY + 30f, fillPaint(Color.parseColor("#1F1F2E")))
        canvas.drawBilingualText("Void", legX + 24f, legY + 28f, DIM_TEXT, 13f)

        // ===== CROSS SECTION =====
        val secL = W * 0.55f; val secT = 100f
        val secViewW = planW * 0.75f
        val secH = maxOf(thickness.toFloat() * 0.3f, 60f)
        val blockH = secH * 0.55f

        // Top flange
        canvas.drawRect(secL, secT, secL + secViewW, secT + (secH - blockH), fillPaint(CONCRETE))
        canvas.drawRect(secL, secT, secL + secViewW, secT + (secH - blockH), outlineP)

        // Ribs + voids (alternating)
        val numRibs = 6
        val ribSecW = secViewW / (numRibs * 2 - 1) * 0.6f
        val blockSecW = secViewW / (numRibs * 2 - 1) * 1.4f
        var sx = secL
        for (i in 0 until numRibs) {
            canvas.drawRect(sx, secT, sx + ribSecW, secT + secH, fillPaint(CONCRETE))
            canvas.drawRect(sx, secT, sx + ribSecW, secT + secH, outlineP)
            canvas.drawRebar(sx + ribSecW / 2f, secT + secH - 8f, 4f, REBAR_BLUE)
            sx += ribSecW
            if (i < numRibs - 1) {
                canvas.drawRect(sx, secT + (secH - blockH), sx + blockSecW, secT + secH, fillPaint(Color.parseColor("#1F1F2E")))
                canvas.drawRect(sx, secT + (secH - blockH), sx + blockSecW, secT + secH, createPaint(Color.parseColor("#888888"), 0.8f))
                sx += blockSecW
            }
        }

        // Dimensions
        canvas.drawHDim(secL, secL + secViewW, secT + secH + 20f, "${SlabDrawingUnits.mmLabel(spanX)}")
        canvas.drawVDim(secT, secT + secH, secL + secViewW + 20f, "t=${thickness.toInt()}mm", offset = 25f)
        canvas.drawTextCentered("SECTION A-A — WAFFLE", secL + secViewW / 2f, secT - 20f, textPaint(DIM_TEXT, 18f, true))

        // ===== TABLE =====
        drawRebarTable(canvas,
            x = 80f, y = H * 0.6f,
            data = listOf(
                listOf("Mark", "Dia", "Direction", "Spacing", "Layer"),
                listOf("RX", "${mainDia.toInt()}", "X-direction", "ribs @ ${ribSpacing.toInt()} mm", "Bottom"),
                listOf("RY", "${mainDia.toInt()}", "Y-direction", "ribs @ ${ribSpacing.toInt()} mm", "Bottom"),
                listOf("T", if (distDia > 0.0) "${distDia.toInt()}" else "-", "Top flange", if (distDia > 0.0) "@ ${distSpacing.toInt()} mm" else "not designed", "Top")
            )
        )
        drawTitleBlock(canvas, W - 320f, H - 70f, 320f, 70f, "Waffle Slab Detail")
        canvas.drawBilingualText("Scale: Not to scale", 80f, H - 20f, DIM_TEXT, 12f)
        return bitmap
    }

    // ---- POST-TENSIONED SLAB ----
    private fun generatePostTensionSlabDrawing(
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double
    ): Bitmap {
        val W = 1400; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)

        // ===== PLAN VIEW =====
        val planL = 80f; val planT = 80f
        val maxPlanW = 550f; val maxPlanH = 420f
        val scale = min(maxPlanW / spanX.toFloat(), maxPlanH / spanY.toFloat()) * 0.85f
        val planW = spanX.toFloat() * scale
        val planH = spanY.toFloat() * scale

        // Slab body
        canvas.drawRect(planL, planT, planL + planW, planT + planH, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + planW, planT + planH, outlineP)
        canvas.drawHatch(planL, planT, planW, planH, 22f)

        // Post-tensioning tendons (parabolic profile in plan view shown as banded groups)
        val tendonP = createPaint(SECONDARY_RED, 2.5f)
        val tendonSpacingPx = maxOf(80f, planH / 6f)
        val tendonHalfWidth = planW * 0.45f

        var ty = planT + tendonSpacingPx / 2f
        var tCount = 0
        while (ty < planT + planH - tendonSpacingPx / 2f && tCount < 8) {
            // Banded tendon group (3 lines close together)
            // Float ranges don't support `step` in Kotlin — use explicit list
            for (offset in listOf(-4f, 0f, 4f)) {
                // Parabolic curve approximation (draped tendons)
                val path = Path()
                path.moveTo(planL + planW * 0.05f, ty + offset)
                path.cubicTo(
                    planL + planW * 0.3f, ty + offset - 15f,
                    planL + planW * 0.7f, ty + offset - 15f,
                    planL + planW * 0.95f, ty + offset
                )
                canvas.drawPath(path, tendonP)
            }
            ty += tendonSpacingPx
            tCount++
        }

        // Anchorages at left and right edges (small rectangles)
        val anchorP = fillPaint(Color.parseColor("#FFD700"))
        ty = planT + tendonSpacingPx / 2f
        tCount = 0
        while (ty < planT + planH - tendonSpacingPx / 2f && tCount < 8) {
            canvas.drawRect(planL - 8f, ty - 6f, planL + 4f, ty + 6f, anchorP)
            canvas.drawRect(planL + planW - 4f, ty - 6f, planL + planW + 8f, ty + 6f, anchorP)
            ty += tendonSpacingPx
            tCount++
        }

        // Dimensions
        canvas.drawHDim(planL, planL + planW, planT + planH + 25f, "${(spanX * 1000).toInt()} mm (Lx)", offset = 25f)
        canvas.drawVDim(planT, planT + planH, planL - 25f, "${(spanY * 1000).toInt()} mm (Ly)", offset = 25f)
        canvas.drawTextCentered("POST-TENSION SLAB PLAN — TENDON LAYOUT", planL + planW / 2f, planT - 35f, textPaint(DIM_TEXT, 22f, true))

        // Legend
        val legX = planL + 10f; val legY = planT + planH - 55f
        canvas.drawLine(legX, legY, legX + 25f, legY, tendonP)
        canvas.drawBilingualText("Tendons (parabolic profile)", legX + 30f, legY + 5f, DIM_TEXT, 13f)
        canvas.drawRect(legX, legY + 16f, legX + 18f, legY + 28f, anchorP)
        canvas.drawBilingualText("Anchorage", legX + 24f, legY + 26f, DIM_TEXT, 13f)

        // ===== CROSS SECTION (showing parabolic tendon profile) =====
        val secL = W * 0.55f; val secT = 100f
        val secViewW = planW * 0.75f
        val secH = maxOf(thickness.toFloat() * 0.3f, 60f)

        // Slab body
        canvas.drawRect(secL, secT, secL + secViewW, secT + secH, fillPaint(CONCRETE))
        canvas.drawRect(secL, secT, secL + secViewW, secT + secH, outlineP)

        // Parabolic tendons (draped profile)
        val tendonColor = SECONDARY_RED
        val numTendons = 4
        for (i in 0 until numTendons) {
            val tx = secL + secViewW * (i + 0.5f) / numTendons
            // Parabolic curve: high at supports, low at midspan
            val path = Path()
            path.moveTo(secL, secT + 10f)
            path.cubicTo(
                secL + secViewW * 0.3f, secT + secH - 12f,
                secL + secViewW * 0.7f, secT + secH - 12f,
                secL + secViewW, secT + 10f
            )
            canvas.drawPath(path, createPaint(tendonColor, 1.5f))

            // Tendon dots at midspan
            canvas.drawCircle(tx, secT + secH - 8f, 3f, fillPaint(tendonColor))
        }

        // Dimensions
        canvas.drawHDim(secL, secL + secViewW, secT + secH + 20f, "${(spanX * 1000).toInt()} mm")
        canvas.drawVDim(secT, secT + secH, secL + secViewW + 20f, "t=${thickness.toInt()}mm", offset = 25f)
        canvas.drawTextCentered("SECTION A-A — TENDON PROFILE", secL + secViewW / 2f, secT - 20f, textPaint(DIM_TEXT, 18f, true))

        // ===== TABLE =====
        drawRebarTable(canvas,
            x = 80f, y = H * 0.6f,
            data = listOf(
                listOf("Mark", "Type", "Direction", "Spacing", "Dia"),
                // No tendon design reaches this generator (SlabInputs and generateSlabDrawingByType carry
                // no tendon field; mainDia/mainSpacing are the mild-steel main bar values), and the plan's
                // X-direction tendon banding is a fixed drawing convention, not a designed layout, so the
                // whole PT1 tendon spec honestly reads "not designed" until PT design data is piped through.
                listOf("PT1", "Tendon", "not designed", "not designed", "not designed"),
                listOf("R1", "Mild steel", "Y-direction", "@ ${distSpacing.toInt()} mm", "Ø${distDia.toInt()}mm")
            )
        )
        drawTitleBlock(canvas, W - 320f, H - 70f, 320f, 70f, "Post-Tension Slab Detail")
        canvas.drawBilingualText("Scale: Not to scale", 80f, H - 20f, DIM_TEXT, 12f)
        return bitmap
    }

    // ========== GENERATE FOOTING DRAWING ==========
    fun generateFootingDrawing(
        footingLX: Double, footingLY: Double, footingThickness: Double,
        colW: Double, colD: Double,
        rebarXCount: Int, rebarXDia: Double, rebarXSpacing: Double,
        rebarYCount: Int, rebarYDia: Double, rebarYSpatial: Double,
        footingType: String = "Isolated",
        cover: Double = 70.0,
        soilPressureMax: Double = 0.0,
        soilPressureMin: Double = 0.0
    ): Bitmap {
        val W = 1200; val H = 700
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 1.5f)

        // Plan view
        val scale = min(450f / footingLX.toFloat(), 300f / footingLY.toFloat()) * 0.7f
        val planL = 80f; val planT = 80f
        val fW = footingLX.toFloat() * scale; val fH = footingLY.toFloat() * scale
        val cW = colW.toFloat() * scale; val cH = colD.toFloat() * scale

        canvas.drawRect(planL, planT, planL + fW, planT + fH, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + fW, planT + fH, outlineP)
        canvas.drawHatch(planL, planT, fW, fH)

        // Column outline in center
        val colL = planL + (fW - cW) / 2f; val colT = planT + (fH - cH) / 2f
        canvas.drawRect(colL, colT, colL + cW, colT + cH, fillPaint(CONCRETE_SIDE))
        canvas.drawRect(colL, colT, colL + cW, colT + cH, outlineP)

        // X-direction bars (vertical blue)
        val barP = createPaint(REBAR_BLUE, 2f)
        for (i in 0 until rebarXCount.coerceAtMost(10)) {
            val bx = planL + 30f + i * (fW - 60f) / maxOf(rebarXCount - 1, 1)
            canvas.drawLine(bx, planT + 5f, bx, planT + fH - 5f, barP)
        }

        // Y-direction bars (horizontal light blue)
        val barP2 = createPaint(TOP_REBAR, 1.5f)
        for (i in 0 until rebarYCount.coerceAtMost(8)) {
            val by = planT + 30f + i * (fH - 60f) / maxOf(rebarYCount - 1, 1)
            canvas.drawLine(planL + 5f, by, planL + fW - 5f, by, barP2)
        }

        // Dimensions
        canvas.drawHDim(planL, planL + fW, planT + fH + 15f, "${footingLX.toInt()} mm (Lx)")
        canvas.drawVDim(planT, planT + fH, planL + fW + 15f, "${footingLY.toInt()} mm (Ly)")

        val titleP = textPaint(Color.WHITE, 22f, true)
        canvas.drawTextCentered("FOOTING PLAN — ${footingType.uppercase()}", planL + fW / 2f, planT - 20f, titleP)

        // Section (right side)
        val secL = W * 0.52f; val secT = 80f
        val secW2 = fW * 0.7f; val secH2 = footingThickness.toFloat() * scale * 1.5f

        // Soil
        canvas.drawRect(secL - 20f, secT + secH2, secL + secW2 + 20f, secT + secH2 + 30f, fillPaint(Color.parseColor("#8B4513")))
        // Concrete
        canvas.drawRect(secL, secT, secL + secW2, secT + secH2, fillPaint(CONCRETE))
        canvas.drawRect(secL, secT, secL + secW2, secT + secH2, outlineP)
        // Column above
        val colW2 = cW * 0.8f
        canvas.drawRect(secL + (secW2 - colW2) / 2f, secT - 40f, secL + (secW2 + colW2) / 2f, secT, fillPaint(CONCRETE_TOP))
        canvas.drawRect(secL + (secW2 - colW2) / 2f, secT - 40f, secL + (secW2 + colW2) / 2f, secT, outlineP)

        // Bottom bars in section
        val bR = maxOf(rebarXDia.toFloat() * 0.3f, 3f)
        for (i in 0 until rebarXCount.coerceAtMost(8)) {
            val bx = secL + 15f + i * (secW2 - 30f) / maxOf(rebarXCount - 1, 1)
            canvas.drawRebar(bx, secT + secH2 - 12f, bR, REBAR_BLUE)
        }

        canvas.drawTextCentered("SECTION A-A", secL + secW2 / 2f, secT - 55f, textPaint(DIM_TEXT, 18f, true))

        // Table
        drawRebarTable(canvas,
            x = 80f, y = H * 0.55f,
            data = listOf(
                listOf("Mark", "Dia", "No.", "Spacing", "Dir"),
                listOf("X1", "${rebarXDia.toInt()}mm", "$rebarXCount", "${rebarXSpacing.toInt()}mm", "X"),
                listOf("Y1", "${rebarYDia.toInt()}mm", "$rebarYCount", "${rebarYSpatial.toInt()}mm", "Y")
            )
        )

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Footing Detail — ${footingType.uppercase()}")
        return bitmap
    }

    // ========== GENERATE COMBINED FOOTING DRAWING ==========
    /** Draws a combined footing plan + section showing two columns. */
    fun generateCombinedFootingDrawing(
        footingLength: Double, footingWidth: Double, footingThickness: Double,
        col1W: Double, col1D: Double, col2W: Double, col2D: Double,
        distanceBetweenColumns: Double,
        longBarCount: Int, longBarDia: Double, longBarSpacing: Double,
        transBarCount: Int, transBarDia: Double, transBarSpacing: Double,
        cover: Double = 75.0,
        soilPressureMax: Double = 0.0,
        topBarCount: Int = 0, topBarDia: Double = 0.0   // engine's top (hogging) mat across the width; 0 = none. Its length is not assessed, so it is not drawn in plan
    ): Bitmap {
        val W = 1200; val H = 750
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 1.5f)

        // ── Plan View ──
        val scale = min(500f / footingLength.toFloat(), 300f / footingWidth.toFloat()) * 0.65f
        val planL = 80f; val planT = 100f
        val fL = footingLength.toFloat() * scale; val fW = footingWidth.toFloat() * scale
        val c1W = col1W.toFloat() * scale; val c1D = col1D.toFloat() * scale
        val c2W = col2W.toFloat() * scale; val c2D = col2D.toFloat() * scale

        // Footing rectangle
        canvas.drawRect(planL, planT, planL + fL, planT + fW, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + fL, planT + fW, outlineP)
        canvas.drawHatch(planL, planT, fL, fW)

        // Column 1 (left side, centered in width)
        val col1Lx = planL + fL * 0.15f
        val col1Ty = planT + (fW - c1D) / 2f
        canvas.drawRect(col1Lx, col1Ty, col1Lx + c1W, col1Ty + c1D, fillPaint(CONCRETE_SIDE))
        canvas.drawRect(col1Lx, col1Ty, col1Lx + c1W, col1Ty + c1D, outlineP)

        // Column 2 (right side, at distanceBetweenColumns from col1)
        val distScaled = distanceBetweenColumns.toFloat() * scale
        val col2Lx = col1Lx + distScaled
        val col2Ty = planT + (fW - c2D) / 2f
        canvas.drawRect(col2Lx, col2Ty, col2Lx + c2W, col2Ty + c2D, fillPaint(CONCRETE_SIDE))
        canvas.drawRect(col2Lx, col2Ty, col2Lx + c2W, col2Ty + c2D, outlineP)

        // Longitudinal bars (along length)
        val barP = createPaint(REBAR_BLUE, 2f)
        for (i in 0 until longBarCount) {   // the engine's count, no clamp
            val by = planT + 20f + i * (fW - 40f) / maxOf(longBarCount - 1, 1)
            canvas.drawLine(planL + 5f, by, planL + fL - 5f, by, barP)
        }

        // Transverse bars (along width) — near each column
        val barP2 = createPaint(TOP_REBAR, 1.5f)
        for (i in 0 until transBarCount.coerceAtMost(8)) {
            // Near col1
            val bx1 = col1Lx - 30f + i * (c1W + 60f) / maxOf(transBarCount - 1, 1)
            canvas.drawLine(bx1, planT + 5f, bx1, planT + fW - 5f, barP2)
        }

        // Dimensions
        canvas.drawHDim(planL, planL + fL, planT + fW + 15f, "${footingLength.toInt()} mm (L)")
        canvas.drawVDim(planT, planT + fW, planL + fL + 15f, "${footingWidth.toInt()} mm (B)")
        canvas.drawHDim(col1Lx + c1W / 2f, col2Lx + c2W / 2f, planT - 25f, "${distanceBetweenColumns.toInt()} mm")

        // Labels
        val titleP = textPaint(Color.WHITE, 20f, true)
        canvas.drawTextCentered("COMBINED FOOTING PLAN", planL + fL / 2f, planT - 50f, titleP)
        val labelP = textPaint(DIM_TEXT, 14f, true)
        canvas.drawTextCentered("Col 1", col1Lx + c1W / 2f, col1Ty + c1D + 15f, labelP)
        canvas.drawTextCentered("Col 2", col2Lx + c2W / 2f, col2Ty + c2D + 15f, labelP)

        // ── Section View (right side) ──
        val secL = W * 0.55f; val secT = 100f
        val secW = fL * 0.5f; val secH = footingThickness.toFloat() * scale * 2f

        // Soil layer
        canvas.drawRect(secL - 10f, secT + secH, secL + secW + 10f, secT + secH + 25f, fillPaint(Color.parseColor("#8B4513")))
        // Concrete section
        canvas.drawRect(secL, secT, secL + secW, secT + secH, fillPaint(CONCRETE))
        canvas.drawRect(secL, secT, secL + secW, secT + secH, outlineP)

        // Column 1 stub
        val col1StubW = c1W * 0.5f
        val col1StubX = secL + secW * 0.2f
        canvas.drawRect(col1StubX - col1StubW / 2f, secT - 35f, col1StubX + col1StubW / 2f, secT, fillPaint(CONCRETE_TOP))
        canvas.drawRect(col1StubX - col1StubW / 2f, secT - 35f, col1StubX + col1StubW / 2f, secT, outlineP)

        // Column 2 stub
        val col2StubW = c2W * 0.5f
        val col2StubX = secL + secW * 0.8f
        canvas.drawRect(col2StubX - col2StubW / 2f, secT - 35f, col2StubX + col2StubW / 2f, secT, fillPaint(CONCRETE_TOP))
        canvas.drawRect(col2StubX - col2StubW / 2f, secT - 35f, col2StubX + col2StubW / 2f, secT, outlineP)

        // Bottom bars
        val bR = maxOf(longBarDia.toFloat() * 0.3f, 3f)
        for (i in 0 until longBarCount) {
            val bx = secL + 12f + i * (secW - 24f) / maxOf(longBarCount - 1, 1)
            canvas.drawRebar(bx, secT + secH - 12f, bR, REBAR_BLUE)
        }
        // Top mat (mark 3) with the engine's count and diameter, same as the screen section
        if (topBarCount > 0) {
            val tR = maxOf(topBarDia.toFloat() * 0.3f, 3f)
            for (i in 0 until topBarCount) {
                val bx = if (topBarCount > 1) secL + 12f + i * (secW - 24f) / (topBarCount - 1) else secL + secW / 2f
                canvas.drawRebar(bx, secT + 12f, tR, Color.parseColor("#4CAF50"))
            }
        }

        canvas.drawTextCentered("SECTION A-A", secL + secW / 2f, secT - 50f, textPaint(DIM_TEXT, 18f, true))

        // ── Rebar Table ──
        drawRebarTable(canvas,
            x = 80f, y = H * 0.58f,
            data = listOf(
                listOf("Mark", "Dia", "No.", "Spacing", "Dir"),
                listOf("L1", "${longBarDia.toInt()}mm", "$longBarCount", "${longBarSpacing.toInt()}mm", "Long"),
                listOf("T1", "${transBarDia.toInt()}mm", "$transBarCount", "${transBarSpacing.toInt()}mm", "Trans")
            ) + (if (topBarCount > 0) listOf(listOf("L3", "${topBarDia.toInt()}mm", "$topBarCount",
                "${if (topBarCount > 1) ((footingWidth - 2 * cover) / (topBarCount - 1)).toInt() else footingWidth.toInt()}mm", "Top, ${com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(footingLength, cover).toInt()}" +
                    com.civileg.app.domain.calculations.utils.CombinedTopBar.hookMm(topBarDia, footingThickness, cover).let { if (it > 0.0) "+${it.toInt()} hk" else "" })) else emptyList())
        )
        if (topBarCount > 0) canvas.drawText("Top bars L3: length in mm, cover to cover + one 90 deg hook (12 phi), no cut-off. " + com.civileg.app.domain.calculations.utils.CombinedTopBar.SHORT + ". " + com.civileg.app.domain.calculations.utils.CombinedTopBar.BEND_NOTE, 80f, H * 0.58f + 32f + 3 * 28f + 24f, textPaint(DIM_TEXT, 13f, false))

        // Soil pressure info
        if (soilPressureMax > 0) {
            val infoP = textPaint(DIM_TEXT, 13f, false)
            canvas.drawText("q_max = ${"%.1f".format(soilPressureMax)} kN/m²", 80f, H * 0.58f - 15f, infoP)
        }

        drawTitleBlock(canvas, W - 300f, H - 60f, 300f, 60f, "Combined Footing Detail")
        return bitmap
    }

    // ========== GENERATE STAIR DRAWING ==========
    fun generateStairDrawing(
        totalHeight: Double, totalLength: Double, stairWidth: Double,
        riserHeight: Double, treadWidth: Double, slabThickness: Double,
        mainDia: Double, mainSpacing: Double, distDia: Double = 8.0, distSpacing: Double = 200.0,
        cover: Double = 25.0
    ): Bitmap {
        val W = 1200; val H = 700
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 1.5f)

        val nRisers = (totalHeight / riserHeight).toInt().coerceAtLeast(3)
        val nTreads = nRisers - 1
        val angle = atan2(totalHeight.toFloat(), totalLength.toFloat())

        // Elevation
        val elevL = 80f; val elevT = 80f
        val scale = min(500f / totalLength.toFloat(), 350f / totalHeight.toFloat()) * 0.8f
        val drawL = totalLength.toFloat() * scale; val drawH = totalHeight.toFloat() * scale
        val treadH = riserHeight.toFloat() * scale; val treadW = treadWidth.toFloat() * scale

        // Stair outline
        val path = Path()
        path.moveTo(elevL, elevT + drawH) // bottom-left
        for (i in 0 until nRisers) {
            path.lineTo(elevL + i * treadW, elevT + drawH - (i + 1) * treadH)
            if (i < nTreads) path.lineTo(elevL + (i + 1) * treadW, elevT + drawH - (i + 1) * treadH)
        }
        // Soffit line
        val soffitOffset = slabThickness.toFloat() * scale
        path.lineTo(elevL + drawL + soffitOffset * sin(angle), elevT + drawH - drawH - soffitOffset * cos(angle))
        path.lineTo(elevL - soffitOffset * sin(angle), elevT + drawH - soffitOffset)
        path.close()

        canvas.drawPath(path, fillPaint(CONCRETE))
        canvas.drawPath(path, outlineP)

        // Main reinforcement (following slope) — offset by cover
        val rebarP = createPaint(REBAR_BLUE, 2f)
        val nBars = 4
        val coverOffset = cover.toFloat() * scale
        for (i in 0 until nBars) {
            val offset = coverOffset + (i + 1) * (soffitOffset - coverOffset) / (nBars + 1)
            val yOff = offset * cos(angle)
            val xOff = offset * sin(angle)
            canvas.drawLine(
                elevL + xOff + 15f, elevT + drawH - yOff - 15f,
                elevL + drawL - xOff - 15f, elevT + drawH - drawH + yOff + 15f, rebarP
            )
        }

        canvas.drawHDim(elevL, elevL + drawL, elevT + drawH + 20f, "${totalLength.toInt()} mm")
        canvas.drawVDim(elevT, elevT + drawH, elevL - 25f, "${totalHeight.toInt()} mm")

        val titleP = textPaint(Color.WHITE, 22f, true)
        canvas.drawTextCentered("STAIRCASE ELEVATION", elevL + drawL / 2f, elevT - 25f, titleP)
        
        // [AUDIT: PRECISION] Add slope label
        val slopeText = "Slope: 1:${String.format(java.util.Locale.US, "%.1f", treadWidth / riserHeight)}"
        canvas.drawText(slopeText, elevL + drawL * 0.7f, elevT + 20f, textPaint(Color.YELLOW, 14f, true))

        // Section (right side)
        val secL = W * 0.55f; val secT = 100f
        val secW2 = 250f; val secH2 = slabThickness.toFloat() * scale * 3f
        canvas.drawRect(secL, secT, secL + secW2, secT + secH2, fillPaint(CONCRETE))
        canvas.drawRect(secL, secT, secL + secW2, secT + secH2, outlineP)

        val bR = maxOf(mainDia.toFloat() * 0.3f, 3f)
        for (i in 0 until 5) {
            canvas.drawRebar(secL + 30f + i * 40f, secT + secH2 - 10f, bR, REBAR_BLUE)
        }

        canvas.drawTextCentered("SECTION A-A", secL + secW2 / 2f, secT - 15f, textPaint(DIM_TEXT, 18f, true))

        // Table
        drawRebarTable(canvas,
            x = 80f, y = H * 0.58f,
            data = listOf(
                listOf("Mark", "Dia", "Spacing", "Length"),
                listOf("B1", "${mainDia.toInt()}mm", "${mainSpacing.toInt()}mm c/c", "-"),
                listOf("D1", "${distDia.toInt()}mm", "${distSpacing.toInt()}mm c/c", "-")
            )
        )

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Stair Detail")
        return bitmap
    }

    // ========== HELPER: Table ==========
    private fun drawRebarTable(canvas: Canvas, x: Float, y: Float, data: List<List<String>>) {
        if (data.isEmpty()) return
        val cols = data[0].size
        val colW = 130f
        val rowH = 28f
        val headerH = 32f
        val totalW = cols * colW
        val totalH = headerH + (data.size - 1) * rowH

        // Background
        canvas.drawRect(x, y, x + totalW, y + totalH, fillPaint(Color.parseColor("#11FFFFFF")))
        // Header
        canvas.drawRect(x, y, x + totalW, y + headerH, fillPaint(TABLE_HEADER))

        val tp = textPaint(DIM_TEXT, 16f)
        val boldTp = textPaint(DIM_TEXT, 16f, true)

        // Headers
        for (c in 0 until cols) {
            canvas.drawTextCentered(data[0][c], x + c * colW + colW / 2f, y + headerH / 2f + 5f, boldTp)
        }

        // Rows
        for (r in 1 until data.size) {
            val ry = y + headerH + (r - 1) * rowH
            if (r % 2 == 0) canvas.drawRect(x, ry, x + totalW, ry + rowH, fillPaint(TABLE_ALT))
            for (c in 0 until cols) {
                canvas.drawTextCentered(data[r][c], x + c * colW + colW / 2f, ry + rowH / 2f + 5f, tp)
            }
        }

        // Border
        canvas.drawRect(x, y, x + totalW, y + totalH, createPaint(Color.parseColor("#66FFFFFF"), 1.5f))
    }

    // ========== HELPER: Title Block ==========
    private fun drawTitleBlock(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, title: String) {
        canvas.drawRect(x, y, x + w, y + h, fillPaint(Color.parseColor("#11FFFFFF")))
        canvas.drawRect(x, y, x + w, y + h, createPaint(DIM_LINE, 1.5f))
        canvas.drawLine(x, y + h * 0.33f, x + w, y + h * 0.33f, createPaint(DIM_LINE, 1f))
        canvas.drawLine(x, y + h * 0.66f, x + w, y + h * 0.66f, createPaint(DIM_LINE, 1f))
        canvas.drawLine(x + w * 0.4f, y, x + w * 0.4f, y + h, createPaint(DIM_LINE, 1f))

        canvas.drawText("Project: CivilEG", x + 8f, y + h * 0.22f, textPaint(DIM_TEXT, 14f))
        canvas.drawText(title, x + w * 0.4f + 8f, y + h * 0.22f, textPaint(DIM_TEXT, 14f, true))
        canvas.drawText("Scale: NTS", x + 8f, y + h * 0.55f, textPaint(DIM_TEXT, 13f))
        canvas.drawText("Generated by Civil EG Pro", x + w * 0.4f + 8f, y + h * 0.55f, textPaint(DIM_TEXT, 13f))
        canvas.drawText("Sheet: 1/1", x + 8f, y + h * 0.88f, textPaint(DIM_TEXT, 13f))
    }

    // ========== HELPER: Circle numbers ==========
    private fun getCircleNumber(n: Int): String {
        // Return numbers 1-20 as circled: ①②③④⑤⑥⑦⑧⑨⑩...
        return when (n) {
            1 -> "\u2460"; 2 -> "\u2461"; 3 -> "\u2462"; 4 -> "\u2463"; 5 -> "\u2464"
            6 -> "\u2465"; 7 -> "\u2466"; 8 -> "\u2467"; 9 -> "\u2468"; 10 -> "\u2469"
            else -> n.toString()
        }
    }

    // ========== GENERATE PILE FOUNDATION DRAWING ==========
    fun generatePileDrawing(
        pileDiameter: Double,
        pileLength: Double,
        numberOfPiles: Int,
        pileSpacing: Double,
        pattern: String,
        capWidth: Double,
        capLength: Double,
        capThickness: Double,
        columnWidth: Double,
        columnLength: Double,
        longitBars: Int,
        longitDia: Int,
        tiesDia: Int,
        tiesSpacing: Int,
        capRebarDia: Int,
        capRebarCount: Int,
        soilType: String
    ): Bitmap {
        val W = 1200; val H = 750
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 1.5f)
        val titleP = textPaint(Color.WHITE, 24f, true)

        canvas.drawTextCentered(
            "PILE FOUNDATION DETAIL — $pattern (${numberOfPiles} piles) | L=${pileLength.toInt()}m",
            W / 2f, 40f, titleP
        )

        val nCols = runCatching {
            val parts = pattern.lowercase().split("x")
            if (parts.size == 2) maxOf(parts[0].trim().toInt(), 1) else when {
                numberOfPiles <= 1 -> 1
                numberOfPiles <= 4 -> 2
                numberOfPiles <= 6 -> 3
                numberOfPiles <= 9 -> 3
                else -> 4
            }
        }.getOrDefault(2)
        val nRows = runCatching {
            val parts = pattern.lowercase().split("x")
            if (parts.size == 2) maxOf(parts[1].trim().toInt(), 1) else when {
                numberOfPiles <= 1 -> 1
                numberOfPiles <= 4 -> 2
                numberOfPiles <= 6 -> 2
                numberOfPiles <= 9 -> 3
                else -> 4
            }
        }.getOrDefault(2)

        val safeCapW = capWidth.coerceAtLeast(300.0).toFloat()
        val safeCapL = capLength.coerceAtLeast(300.0).toFloat()
        val safeSpacing = pileSpacing.coerceAtLeast(200.0).toFloat()
        val safeDia = pileDiameter.coerceAtLeast(100.0).toFloat()

        // ── PLAN VIEW (left) ──
        val planScale = min(420f / safeCapL, 360f / safeCapW)
        val planL = 90f
        val planT = 105f
        val capPxW = safeCapW * planScale
        val capPxL = safeCapL * planScale

        canvas.drawRect(planL, planT, planL + capPxL, planT + capPxW, fillPaint(CONCRETE))
        canvas.drawRect(planL, planT, planL + capPxL, planT + capPxW, outlineP)
        canvas.drawHatch(planL, planT, capPxL, capPxW)

        // Piles in grid
        val pileR = maxOf(safeDia * planScale / 2f, 8f)
        val pileDrawR = minOf(pileR, safeSpacing * planScale / 2f - 4f)
        val px0 = planL + safeCapL * 0.5f * planScale  // column center x
        val py0 = planT + safeCapW * 0.5f * planScale  // column center y
        for (r in 0 until nRows) {
            for (c in 0 until nCols) {
                val xOff = (c - (nCols - 1) / 2f) * safeSpacing * planScale
                val yOff = (r - (nRows - 1) / 2f) * safeSpacing * planScale
                canvas.drawCircle(px0 + xOff, py0 + yOff, pileDrawR, createPaint(Color.parseColor("#9E9E9E"), 2f))
                canvas.drawRect(px0 + xOff - pileDrawR * 0.5f, py0 + yOff - pileDrawR * 0.5f,
                    px0 + xOff + pileDrawR * 0.5f, py0 + yOff + pileDrawR * 0.5f, createPaint(REBAR_BLUE, 1.5f))
            }
        }

        // Column in center
        val colPxW = columnWidth.coerceAtLeast(100.0).toFloat() * planScale
        val colPxL = columnLength.coerceAtLeast(100.0).toFloat() * planScale
        canvas.drawRect(px0 - colPxL / 2f, py0 - colPxW / 2f, px0 + colPxL / 2f, py0 + colPxW / 2f, fillPaint(CONCRETE_SIDE))
        canvas.drawRect(px0 - colPxL / 2f, py0 - colPxW / 2f, px0 + colPxL / 2f, py0 + colPxW / 2f, outlineP)
        canvas.drawTextCentered("COLUMN", px0, py0 + 5f, textPaint(DIM_TEXT, 16f, true))

        canvas.drawHDim(planL, planL + capPxL, planT + capPxW + 8f, "${capLength.toInt()} mm (L)")
        canvas.drawVDim(planT, planT + capPxW, planL + capPxL + 12f, "${capWidth.toInt()} mm (W)")
        // Spacing dim
        if (nCols > 1) {
            val x1 = px0 + (0 - (nCols - 1) / 2f) * safeSpacing * planScale
            val x2 = px0 + (1 - (nCols - 1) / 2f) * safeSpacing * planScale
            canvas.drawHDim(x1, x2, planT - 40f, "S=${pileSpacing.toInt()}", 0f)
        }

        // ── SECTION VIEW (right) ──
        val secL = W * 0.5f; val secT = 105f
        val secW = W * 0.45f
        val soilH = 300f
        val pileDrawH = (pileLength * 1000f) * 0.12f + 150f  // ~pile embedment visual
        val capT = capThickness.coerceAtLeast(200.0).toFloat() * 0.4f
        val secScale = min(secW / (safeCapL * 0.8f), (soilH + capT) / 420f)
        val secCapL = safeCapL * secScale
        val secCapT = capT.coerceAtLeast(40f)

        // Soil region
        canvas.drawRect(secL, secT + secCapT, secL + secCapL, secT + secCapT + soilH, fillPaint(SOIL_BROWN))
        canvas.drawHatch(secL, secT + secCapT, secCapL, soilH, spacing = 16f)

        // Piles embedded in soil
        for (i in 0 until nCols) {
            val px = secL + (i + 0.5f) * secCapL / nCols
            canvas.drawRect(px - 22f, secT + secCapT + 6f, px + 22f, secT + secCapT + soilH, fillPaint(CONCRETE))
            canvas.drawRect(px - 22f, secT + secCapT + 6f, px + 22f, secT + secCapT + soilH, outlineP)
            // Longitudinal bars
            for (b in 0 until 4) {
                val bx = px - 14f + b * 9f
                canvas.drawLine(bx, secT + secCapT + 8f, bx, secT + secCapT + soilH - 10f, createPaint(REBAR_BLUE, 1.5f))
            }
        }

        // Cap above soil
        val capBottomY = secT + secCapT
        canvas.drawRect(secL, secT, secL + secCapL, capBottomY, fillPaint(CONCRETE_TOP))
        canvas.drawRect(secL, secT, secL + secCapL, capBottomY, outlineP)
        canvas.drawHatch(secL, secT, secCapL, capBottomY - secT, spacing = 10f)
        // Cap bottom rebar
        for (i in 0 until capRebarCount.coerceAtMost(10)) {
            val bx = secL + 20f + i * (secCapL - 40f) / maxOf(capRebarCount - 1, 1)
            canvas.drawRebar(bx, capBottomY - 12f, 4f, REBAR_BLUE)
        }

        // Column above cap
        val colSecW = columnLength.coerceAtLeast(100.0).toFloat() * secScale / 2f
        canvas.drawRect(secL + secCapL / 2f - colSecW / 2f, secT - 50f, secL + secCapL / 2f + colSecW / 2f, secT, fillPaint(CONCRETE_SIDE))
        canvas.drawRect(secL + secCapL / 2f - colSecW / 2f, secT - 50f, secL + secCapL / 2f + colSecW / 2f, secT, outlineP)

        canvas.drawVDim(secT, capBottomY, secL + secCapL + 18f, "t=${capThickness.toInt()} mm", 0f)
        canvas.drawTextCentered("SECTION A-A", secL + secCapL / 2f, secT - 12f, textPaint(DIM_TEXT, 20f, true))

        // Soil type label
        canvas.drawTextCentered("SOIL: $soilType", secL + secCapL / 2f, secT + secCapT + soilH + 20f, textPaint(DIM_TEXT, 16f))

        // ── Rebar table ──
        drawRebarTable(canvas,
            x = 80f, y = H * 0.72f,
            data = listOf(
                listOf("Mark", "Dia", "No.", "Details"),
                listOf("P1", "Ø$longitDia", "$longitBars", "Longitudinal L=${pileLength.toInt()}m"),
                listOf("T1", "Ø$tiesDia", "@$tiesSpacing", "Ties / Spiral"),
                listOf("C1", "Ø$capRebarDia", "$capRebarCount", "Cap Bottom")
            )
        )

        drawTitleBlock(canvas, W - 300f, H - 70f, 280f, 60f, "Pile Foundation — $pattern")
        return bitmap
    }

    // ========== GENERATE TANK DRAWING ==========
    fun generateTankDrawing(
        tankType: String,
        length: Double, width: Double, height: Double,
        wallThickness: Double, baseThickness: Double,
        verticalRebarDia: Double, verticalRebarSpacing: Double,
        horizontalRebarDia: Double, horizontalRebarSpacing: Double,
        waterLevel: Double = 0.0,
        foundationDepth: Double = 0.0,
        // ── Expansion: tapered stem + shear key + GWT + base extension (additive, defaults preserve old drawing) ──
        wallTopThickness: Double = 0.0,
        baseExtension: Double = 0.0,
        hasShearKey: Boolean = false,
        shearKeyDepth: Double = 150.0,
        groundWaterDepth: Double = 0.0
    ): Bitmap {
        val W = 1200; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 1.5f)
        val titleP = textPaint(Color.WHITE, 22f, true)

        // === LEFT SIDE: Cross-Section View ===
        val csLeft = 80f; val csTop = 80f
        val totalW = width + 2 * wallThickness
        val totalH = height + baseThickness
        val scale = min(420f / totalW.toFloat(), 350f / totalH.toFloat()) * 0.7f

        val drawW = totalW.toFloat() * scale
        val drawH = totalH.toFloat() * scale
        // Tapered stem: wallTopThickness < wallThickness => top narrower
        val wtBottom = wallThickness
        val wtTopEff = if (wallTopThickness > 0 && wallTopThickness < wallThickness) wallTopThickness else wallThickness
        val isTapered = wtTopEff < wtBottom - 0.5
        val wtBottomPx = wallThickness.toFloat() * scale
        val wtTopPx = wtTopEff.toFloat() * scale
        val btPx = baseThickness.toFloat() * scale
        val hPx = height.toFloat() * scale
        val extPx = baseExtension.toFloat() * scale

        val baseBottom = csTop + drawH
        val baseTop = baseBottom - btPx
        val wallTop = baseTop - hPx
        // Base extension: base slab extends beyond outer walls by baseExtension on each side
        val baseLeft = csLeft - extPx
        val baseRight = csLeft + drawW + extPx
        val baseDrawW = drawW + 2 * extPx
        // Wall geometry (inner vertical, outer sloped when tapered)
        val leftWallBottomOuter = csLeft
        val leftWallBottomInner = csLeft + wtBottomPx
        val leftWallTopOuter = csLeft + (wtBottomPx - wtTopPx)
        val leftWallTopInner = leftWallBottomInner
        val leftWallRight = leftWallBottomInner // inner face for water
        val rightWallBottomOuter = csLeft + drawW
        val rightWallBottomInner = csLeft + drawW - wtBottomPx
        val rightWallTopOuter = csLeft + drawW - (wtBottomPx - wtTopPx)
        val rightWallTopInner = rightWallBottomInner
        val rightWallLeft = rightWallBottomInner

        // Soil outside/below (respect base extension)
        canvas.drawRect(baseLeft - 40f, wallTop - 10f, leftWallBottomOuter, baseBottom, fillPaint(SOIL_BROWN))
        canvas.drawRect(rightWallBottomOuter, wallTop - 10f, baseRight + 40f, baseBottom, fillPaint(SOIL_BROWN))
        if (foundationDepth > 0) {
            val fdPx = foundationDepth.toFloat() * scale
            canvas.drawRect(baseLeft - 40f, baseBottom, baseRight + 40f, baseBottom + fdPx, fillPaint(SOIL_BROWN))
        }

        // Base slab concrete (with extension)
        canvas.drawRect(baseLeft, baseTop, baseRight, baseBottom, fillPaint(CONCRETE))
        canvas.drawRect(baseLeft, baseTop, baseRight, baseBottom, outlineP)
        canvas.drawHatch(baseLeft, baseTop, baseDrawW, btPx, 10f)
        // Base extension hint
        if (extPx > 1f) {
            val extP = createPaint(DIM_TEXT, 1f)
            canvas.drawLine(baseLeft, baseBottom + 8f, csLeft, baseBottom + 8f, extP)
            canvas.drawLine(baseRight, baseBottom + 8f, csLeft + drawW, baseBottom + 8f, extP)
        }

        // Left wall concrete (tapered if needed — preserves old rect when wtTop==wtBottom)
        if (isTapered) {
            val p = Path().apply {
                moveTo(leftWallBottomOuter, baseTop); lineTo(leftWallBottomInner, baseTop)
                lineTo(leftWallTopInner, wallTop); lineTo(leftWallTopOuter, wallTop); close()
            }
            canvas.drawPath(p, fillPaint(CONCRETE))
            canvas.drawPath(p, outlineP)
        } else {
            canvas.drawRect(csLeft, wallTop, leftWallRight, baseTop, fillPaint(CONCRETE))
            canvas.drawRect(csLeft, wallTop, leftWallRight, baseTop, outlineP)
            canvas.drawHatch(csLeft, wallTop, wtBottomPx, hPx, 10f)
        }

        // Right wall concrete
        if (isTapered) {
            val p = Path().apply {
                moveTo(rightWallBottomInner, baseTop); lineTo(rightWallBottomOuter, baseTop)
                lineTo(rightWallTopOuter, wallTop); lineTo(rightWallTopInner, wallTop); close()
            }
            canvas.drawPath(p, fillPaint(CONCRETE))
            canvas.drawPath(p, outlineP)
        } else {
            canvas.drawRect(rightWallLeft, wallTop, csLeft + drawW, baseTop, fillPaint(CONCRETE))
            canvas.drawRect(rightWallLeft, wallTop, csLeft + drawW, baseTop, outlineP)
            canvas.drawHatch(rightWallLeft, wallTop, wtBottomPx, hPx, 10f)
        }
        // Hatch for tapered walls (approximate)
        if (isTapered) {
            canvas.drawHatch(leftWallTopOuter, wallTop, wtTopPx, hPx * 0.3f, 10f)
            canvas.drawHatch(rightWallTopInner, wallTop, wtTopPx, hPx * 0.3f, 10f)
        }

        // Shear key below base (centered) — new expansion
        if (hasShearKey) {
            val keyW = 30f.coerceAtMost(baseDrawW * 0.2f)
            val keyH = shearKeyDepth.toFloat() * scale * 0.5f
            val keyHclamped = keyH.coerceIn(12f, 40f)
            val keyLeft = baseLeft + baseDrawW / 2f - keyW / 2f
            canvas.drawRect(keyLeft, baseBottom, keyLeft + keyW, baseBottom + keyHclamped, fillPaint(CONCRETE))
            canvas.drawRect(keyLeft, baseBottom, keyLeft + keyW, baseBottom + keyHclamped, outlineP)
            canvas.drawHatch(keyLeft, baseBottom, keyW, keyHclamped, 8f)
        }

        // GWT dashed line (horizontal, blue, dashed) — new expansion
        if (groundWaterDepth > 0) {
            val gwtY = wallTop + groundWaterDepth.toFloat() * scale
            if (gwtY in wallTop..baseBottom + 60f) {
                val gwtPaint = createPaint(Color.parseColor("#29B6F6"), 2f)
                gwtPaint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
                canvas.drawLine(baseLeft - 30f, gwtY, baseRight + 30f, gwtY, gwtPaint)
                gwtPaint.pathEffect = null
                val gwtLabel = textPaint(Color.parseColor("#29B6F6"), 14f, true)
                canvas.drawText("GWT", baseRight + 36f, gwtY + 5f, gwtLabel)
                canvas.drawPath(Path().apply {
                    moveTo(baseLeft - 30f, gwtY); lineTo(baseLeft - 22f, gwtY - 6f); lineTo(baseLeft - 22f, gwtY + 6f); close()
                }, fillPaint(Color.parseColor("#29B6F6")))
            }
        }

        // Water level inside
        if (waterLevel > 0) {
            val wlPx = (waterLevel / height).coerceIn(0.0, 1.0).toFloat() * hPx
            val waterTop = baseTop - wlPx
            canvas.drawRect(leftWallRight, waterTop, rightWallLeft, baseTop, fillPaint(WATER_BLUE))
        }

        // Vertical rebar circles on walls (inner and outer faces)
        val vRebarR = maxOf(verticalRebarDia.toFloat() * 0.4f, 3f)
        val coverPx = 25f
        var vy = wallTop + coverPx + vRebarR
        while (vy < baseTop - coverPx) {
            // Left wall - inner and outer face
            canvas.drawRebar(csLeft + coverPx + vRebarR, vy, vRebarR, REBAR_BLUE)
            canvas.drawRebar(leftWallRight - coverPx - vRebarR, vy, vRebarR, REBAR_BLUE)
            // Right wall - inner and outer face
            canvas.drawRebar(rightWallLeft + coverPx + vRebarR, vy, vRebarR, REBAR_BLUE)
            canvas.drawRebar(csLeft + drawW - coverPx - vRebarR, vy, vRebarR, REBAR_BLUE)
            vy += maxOf(verticalRebarSpacing.toFloat() * scale / 3f, 20f)
        }

        // Horizontal rebar lines across walls
        val hRebarP = createPaint(TOP_REBAR, 1.5f)
        var hy = wallTop + maxOf(horizontalRebarSpacing.toFloat() * scale / 3f, 20f)
        while (hy < baseTop - 10f) {
            canvas.drawLine(csLeft + coverPx, hy, leftWallRight - coverPx, hy, hRebarP)
            canvas.drawLine(rightWallLeft + coverPx, hy, csLeft + drawW - coverPx, hy, hRebarP)
            hy += maxOf(horizontalRebarSpacing.toFloat() * scale / 3f, 20f)
        }

        // Horizontal rebar circles in base slab
        var bx = csLeft + coverPx
        while (bx < csLeft + drawW - coverPx) {
            canvas.drawRebar(bx, baseTop + btPx / 2f, vRebarR, TOP_REBAR)
            bx += maxOf(horizontalRebarSpacing.toFloat() * scale / 3f, 20f)
        }

        // Cross-section dimensions
        canvas.drawHDim(csLeft, csLeft + drawW, baseBottom + 15f, "${totalW.toInt()} mm (B)")
        canvas.drawVDim(wallTop, baseBottom, csLeft - 30f, "${totalH.toInt()} mm (H)")
        canvas.drawHDim(csLeft, leftWallRight, wallTop - 15f, "tw=${wallThickness.toInt()}", 20f)
        canvas.drawVDim(baseTop, baseBottom, csLeft + drawW + 15f, "tb=${baseThickness.toInt()}", 20f)

        canvas.drawTextCentered("TANK CROSS-SECTION", csLeft + drawW / 2f, csTop - 25f, titleP)

        // === RIGHT SIDE: Plan View ===
        val planLeft = W * 0.52f; val planTop = 80f
        val planScale = min(400f / length.toFloat(), 280f / width.toFloat()) * 0.7f
        val pW = length.toFloat() * planScale
        val pH = width.toFloat() * planScale
        val pwt = wallThickness.toFloat() * planScale

        // A circular tank's plan is a circle. [tankType] was passed in and never read, so every tank was drawn on a
        // rectangular plan with two straight bar grids - on a circular tank that contradicts the design it is printed
        // for, whose bars are hoop rings and radial wall bars, not a mesh. The side the engine is handed for a circular
        // tank is the DIAMETER, so the plan is one circle of it and the wall is the ring inside its face.
        val circularPlan = tankType.contains("CIRCULAR", ignoreCase = true)
        if (circularPlan) {
            val cx = planLeft + pW / 2f
            val cy = planTop + pH / 2f
            val rOuter = min(pW, pH) / 2f
            val rInner = (rOuter - pwt).coerceAtLeast(1f)
            canvas.drawCircle(cx, cy, rOuter, fillPaint(CONCRETE))
            canvas.drawCircle(cx, cy, rOuter, outlineP)
            canvas.drawCircle(cx, cy, rInner, fillPaint(Color.parseColor("#11224466")))
            canvas.drawCircle(cx, cy, rInner, outlineP)
            // Hoop bars: concentric rings in the wall, at the hoop spacing the design chose.
            val hoopP = createPaint(REBAR_BLUE, 1.5f)
            val hoopStepPx = maxOf(horizontalRebarSpacing.toFloat() * planScale, 8f)
            var rr = rInner + hoopStepPx
            while (rr < rOuter - 1f) {
                canvas.drawCircle(cx, cy, rr, hoopP)
                rr += hoopStepPx
            }
            // Vertical wall bars: radial ticks across the wall ring, one per bar the spacing gives round the
            // circumference (pi x D / spacing), capped so a fine spacing cannot ink the ring solid. 48 is where the
            // ticks still read as bars at the plan's scale; the count the schedule uses is the engine's, not this one.
            val radialP = createPaint(TOP_REBAR, 1.2f)
            val radialCount = (PI * length / maxOf(verticalRebarSpacing, 1.0)).toInt().coerceIn(8, 48)
            for (i in 0 until radialCount) {
                val a = 2.0 * PI * i / radialCount
                canvas.drawLine(
                    cx + (rInner * cos(a)).toFloat(), cy + (rInner * sin(a)).toFloat(),
                    cx + (rOuter * cos(a)).toFloat(), cy + (rOuter * sin(a)).toFloat(),
                    radialP
                )
            }
            // One dimension, the diameter: a circle has no second side to dimension.
            canvas.drawHDim(planLeft, planLeft + pW, planTop + pH + 15f, "\u00d8${length.toInt()} mm")
            canvas.drawTextCentered("PLAN VIEW", planLeft + pW / 2f, planTop - 25f, titleP)
        } else {
            // Outer wall outline
            canvas.drawRect(planLeft, planTop, planLeft + pW, planTop + pH, fillPaint(CONCRETE))
            canvas.drawRect(planLeft, planTop, planLeft + pW, planTop + pH, outlineP)
            canvas.drawHatch(planLeft, planTop, pW, pH, 15f)

            // Inner opening (water area)
            canvas.drawRect(planLeft + pwt, planTop + pwt, planLeft + pW - pwt, planTop + pH - pwt, fillPaint(Color.parseColor("#11224466")))

            // Reinforcement pattern along X (vertical blue lines)
            val rebarP = createPaint(REBAR_BLUE, 1.5f)
            var rx = planLeft + pwt + 15f
            while (rx < planLeft + pW - pwt - 5f) {
                canvas.drawLine(rx, planTop + 5f, rx, planTop + pH - 5f, rebarP)
                rx += maxOf(verticalRebarSpacing.toFloat() * planScale / 4f, 15f)
            }

            // Reinforcement pattern along Y (horizontal light blue lines)
            val rebarP2 = createPaint(TOP_REBAR, 1.2f)
            var ry = planTop + pwt + 15f
            while (ry < planTop + pH - pwt - 5f) {
                canvas.drawLine(planLeft + 5f, ry, planLeft + pW - 5f, ry, rebarP2)
                ry += maxOf(horizontalRebarSpacing.toFloat() * planScale / 4f, 15f)
            }

            canvas.drawHDim(planLeft, planLeft + pW, planTop + pH + 15f, "${length.toInt()} mm")
            canvas.drawVDim(planTop, planTop + pH, planLeft + pW + 15f, "${width.toInt()} mm")

            canvas.drawTextCentered("PLAN VIEW", planLeft + pW / 2f, planTop - 25f, titleP)
        }

        // === Rebar Schedule Table ===
        drawRebarTable(canvas,
            x = 80f, y = H * 0.58f,
            data = listOf(
                listOf("Mark", "Dia", "Direction", "Spacing"),
                listOf("V1", "${verticalRebarDia.toInt()}mm", "Vertical", "${verticalRebarSpacing.toInt()}mm c/c"),
                listOf("H1", "${horizontalRebarDia.toInt()}mm", "Horizontal", "${horizontalRebarSpacing.toInt()}mm c/c")
            )
        )

        // Title block
        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Tank Detail")

        return bitmap
    }

    // ========== GENERATE RETAINING WALL DRAWING ==========
    fun generateRetainingWallDrawing(
        wallHeight: Double,
        wallTopThickness: Double, wallBottomThickness: Double,
        baseWidth: Double, baseThickness: Double,
        toeLength: Double, heelLength: Double,
        mainRebarDia: Double, mainRebarSpacing: Double,
        distRebarDia: Double, distRebarSpacing: Double,
        baseRebarDia: Double, baseRebarSpacing: Double,
        cover: Double = 50.0,
        backfillAngle: Double = 0.3,
        hasKey: Boolean = false, keyDepth: Double = 150.0,
        fsOverturning: Double = 2.0,
        fsSliding: Double = 1.5,
        maxBearingPressure: Double = 0.0,
        // ── Expansion: base extension + GWT dashed (additive, defaults preserve old drawing) ──
        baseExtension: Double = 0.0,
        groundWaterDepth: Double = 0.0
    ): Bitmap {
        val W = 1200; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 1.5f)
        val titleP = textPaint(Color.WHITE, 22f, true)

        val marginL = 100f; val marginT = 70f
        val totalH = wallHeight + baseThickness
        val scale = min(500f / baseWidth.toFloat(), 500f / totalH.toFloat()) * 0.65f

        val extPx = baseExtension.toFloat() * scale
        val bwPx = baseWidth.toFloat() * scale + extPx
        val bhPx = baseThickness.toFloat() * scale
        val whPx = wallHeight.toFloat() * scale
        val wttPx = wallTopThickness.toFloat() * scale
        val wbtPx = wallBottomThickness.toFloat() * scale
        val toePx = toeLength.toFloat() * scale
        val heelPx = (heelLength.toFloat() * scale + extPx)

        // Base slab position (with base extension: extra length on heel side)
        val baseLeft = marginL
        val baseTop = marginT + whPx
        val baseRight = baseLeft + bwPx
        val baseBottom = baseTop + bhPx

        // Wall position (stem sits on base; back face at toe-heel boundary)
        val wallBottomRight = baseLeft + toePx
        val wallBottomLeft = wallBottomRight - wbtPx
        val wallTopY = marginT

        // Stem top width centered on bottom
        val wallTopLeft = wallBottomLeft + (wbtPx - wttPx) / 2f
        val wallTopRight = wallTopLeft + wttPx

        // Ground line
        val groundY = baseTop
        val groundRight = baseRight + 80f

        // Soil/backfill (right side, behind wall)
        canvas.drawRect(wallBottomRight, wallTopY - 10f, groundRight, groundY, fillPaint(SOIL_BROWN))
        canvas.drawHatch(wallBottomRight, maxOf(wallTopY, groundY - whPx - 30f), groundRight - wallBottomRight, groundY - maxOf(wallTopY, groundY - whPx - 30f), 12f)

        // Soil pressure triangle (active earth pressure)
        val pressureP = fillPaint(Color.parseColor("#FF5722"))
        canvas.drawPath(Path().apply {
            moveTo(wallBottomRight, groundY)
            lineTo(wallBottomRight, wallTopY)
            lineTo(wallBottomRight + (groundY - wallTopY) * tan(backfillAngle.toFloat()), groundY)
            close()
        }, pressureP)

        // Ground line
        canvas.drawLine(baseLeft - 30f, groundY, groundRight, groundY, createPaint(SUPPORT, 2f))

        // Soil below base
        canvas.drawRect(baseLeft - 30f, baseBottom, baseRight + 30f, baseBottom + 40f, fillPaint(SOIL_BROWN))

        // Base slab (with extension: bwPx already includes extPx)
        canvas.drawRect(baseLeft, baseTop, baseRight, baseBottom, fillPaint(CONCRETE))
        canvas.drawRect(baseLeft, baseTop, baseRight, baseBottom, outlineP)
        canvas.drawHatch(baseLeft, baseTop, bwPx, bhPx, 10f)

        // Shear key — tapered stem + shear key already drawn; keep old + enhanced depth
        if (hasKey) {
            val keyW = 30f
            val keyPx = min(keyDepth.toFloat() * scale * 0.5f, 40f)
            val keyX = wallBottomRight - keyW / 2f
            canvas.drawRect(keyX, baseBottom, keyX + keyW, baseBottom + keyPx, fillPaint(CONCRETE))
            canvas.drawRect(keyX, baseBottom, keyX + keyW, baseBottom + keyPx, outlineP)
            canvas.drawHatch(keyX, baseBottom, keyW, keyPx, 8f)
        }

        // GWT dashed line (new expansion) — behind retained soil
        if (groundWaterDepth > 0) {
            val gwtY = groundY + groundWaterDepth.toFloat() * scale * 0.6f
            if (gwtY in wallTopY..groundY + whPx * 1.2f) {
                val gwtPaint = createPaint(Color.parseColor("#29B6F6"), 2f)
                gwtPaint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
                canvas.drawLine(wallBottomRight, gwtY, groundRight, gwtY, gwtPaint)
                gwtPaint.pathEffect = null
                val gwtLabel = textPaint(Color.parseColor("#29B6F6"), 13f, true)
                canvas.drawText("GWT", groundRight - 30f, gwtY - 6f, gwtLabel)
            }
        }
        // Base extension annotation
        if (extPx > 1f) {
            val extP = createPaint(DIM_TEXT, 1f)
            canvas.drawLine(baseRight - extPx, baseBottom + 12f, baseRight, baseBottom + 12f, extP)
            canvas.drawText("ext=${baseExtension.toInt()}", baseRight - extPx/2f - 18f, baseBottom + 28f, textPaint(DIM_TEXT, 12f))
        }

        // Trapezoidal stem
        canvas.drawPath(Path().apply {
            moveTo(wallBottomLeft, baseTop)
            lineTo(wallBottomRight, baseTop)
            lineTo(wallTopRight, wallTopY)
            lineTo(wallTopLeft, wallTopY)
            close()
        }, fillPaint(CONCRETE))
        canvas.drawPath(Path().apply {
            moveTo(wallBottomLeft, baseTop)
            lineTo(wallBottomRight, baseTop)
            lineTo(wallTopRight, wallTopY)
            lineTo(wallTopLeft, wallTopY)
            close()
        }, outlineP)
        canvas.drawHatch(wallTopLeft, wallTopY, wttPx, whPx, 10f)

        // Main rebar on tension side (inside face = right side of stem)
        val mRebarR = maxOf(mainRebarDia.toFloat() * 0.4f, 3f)
        val coverPx = cover.toFloat() * scale * 0.3f
        var my = wallTopY + coverPx + mRebarR
        while (my < baseTop - coverPx) {
            val t = (my - wallTopY) / whPx
            val faceX = wallTopRight + t * (wallBottomRight - wallTopRight) - coverPx - mRebarR
            canvas.drawRebar(faceX, my, mRebarR, REBAR_BLUE)
            my += maxOf(mainRebarSpacing.toFloat() * scale / 3f, 18f)
        }

        // Distribution rebar (outside face = left side of stem)
        val dRebarR = maxOf(distRebarDia.toFloat() * 0.35f, 2.5f)
        my = wallTopY + coverPx + dRebarR
        while (my < baseTop - coverPx) {
            val t = (my - wallTopY) / whPx
            val faceX = wallTopLeft + t * (wallBottomLeft - wallTopLeft) + coverPx + dRebarR
            canvas.drawRebar(faceX, my, dRebarR, SECONDARY_RED)
            my += maxOf(distRebarSpacing.toFloat() * scale / 3f, 18f)
        }

        // Base reinforcement (bottom bars)
        val bRebarR = maxOf(baseRebarDia.toFloat() * 0.35f, 2.5f)
        var bx = baseLeft + coverPx
        while (bx < baseRight - coverPx) {
            canvas.drawRebar(bx, baseBottom - coverPx - bRebarR, bRebarR, REBAR_BLUE)
            bx += maxOf(baseRebarSpacing.toFloat() * scale / 3f, 18f)
        }

        // Dimensions
        canvas.drawVDim(wallTopY, baseBottom, wallTopLeft - 35f, "H=${totalH.toInt()} mm")
        canvas.drawHDim(baseLeft, baseRight, baseBottom + 20f, "B=${baseWidth.toInt()} mm")
        canvas.drawHDim(baseLeft, baseLeft + toePx, baseBottom + 50f, "Toe: ${toeLength.toInt()}")
        canvas.drawHDim(baseRight - heelPx, baseRight, baseBottom + 50f, "Heel: ${heelLength.toInt()}")
        canvas.drawVDim(wallTopY, wallTopY + whPx, wallTopRight + 25f, "ts=${wallTopThickness.toInt()}")

        canvas.drawTextCentered("RETAINING WALL SECTION", (baseLeft + baseRight) / 2f, marginT - 25f, titleP)
        
        // [AUDIT: PRECISION] Add soil friction angle label
        val soilP = textPaint(Color.WHITE, 13f, true)
        canvas.drawText("Soil: \u03D5=${(backfillAngle * 180.0 / PI).toInt()}\u00B0", baseRight + 20f, marginT + 30f, soilP)

        // Rebar table
        drawRebarTable(canvas,
            x = 80f, y = H * 0.70f,
            data = listOf(
                listOf("Mark", "Dia", "Spacing", "Location"),
                listOf("M1", "${mainRebarDia.toInt()}mm", "${mainRebarSpacing.toInt()}mm c/c", "Stem (inside face)"),
                listOf("D1", "${distRebarDia.toInt()}mm", "${distRebarSpacing.toInt()}mm c/c", "Stem (outside face)"),
                listOf("B1", "${baseRebarDia.toInt()}mm", "${baseRebarSpacing.toInt()}mm c/c", "Base (bottom)")
            )
        )

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Retaining Wall Detail")

        return bitmap
    }

    // ========== GENERATE STEEL MEMBER DRAWING ===========
    // 2026-08-04 v3 — Fully rewritten to match ProfessionalSteelDrawing (Compose Canvas)
    // 4-zone layout: Elevation (top) | Cross-Section (bottom-left) | Connection (bottom-right) | Properties Table (bottom strip)
    // Supports: I-Beam, HSS/RHS, Channel, Angle section types
    fun generateSteelDrawing(
        sectionName: String,
        sectionHeight: Double, flangeWidth: Double,
        webThickness: Double, flangeThickness: Double,
        memberLength: Double,
        isSafe: Boolean,
        utilizationRatio: Double = 0.0,
        // New parameters to match on-screen drawing
        sectionType: String = "I-BEAM",
        radius: Double = 0.0,
        area: Double = 0.0,
        ix: Double = 0.0,
        sx: Double = 0.0,
        zx: Double = 0.0,
        weightPerMeter: Double = 0.0,
        boltDia: Double = 20.0,
        boltCount: Int = 4,
        boltGauge: Double = 90.0,
        boltPitch: Double = 75.0,
        // No default: a caller that omits this parameter draws a plate nobody designed, which is how a designed
        // 20 mm plate came to print at 12. Every caller states the plate it means.
        endPlateThickness: Double,
        hasStiffener: Boolean = false,
        weldSize: Double = 6.0,
        isColumn: Boolean = false
    ): Bitmap {
        val W = 1400; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)

        // Steel color palette (matching ProfessionalSteelDrawing.kt)
        val steelGray = Color.parseColor("#7F8C8D")
        val steelDarkGray = Color.parseColor("#2C3E50")
        val sectionFill = Color.parseColor("#3D3D3D")
        val boltOrange = Color.parseColor("#F39C12")
        val weldRed = Color.parseColor("#E74C3C")
        val plateGray = Color.parseColor("#95A5A6")
        val dimWhite = Color.WHITE
        val extGray = Color.parseColor("#AAAAAA")
        val tblHeaderBg = Color.parseColor("#33FFFFFF")
        val tblRowAlt = Color.parseColor("#1AFFFFFF")

        val outlineP = createPaint(dimWhite, 1.2f)
        val thinP = createPaint(extGray, 0.8f)
        val dimP = createPaint(extGray, 1f)
        val titleP = textPaint(dimWhite, 22f, true)
        val labelP = textPaint(dimWhite, 16f, true)
        val smallP = textPaint(extGray, 14f)
        val tinyP = textPaint(extGray, 12f)

        // Section type detection
        val isIBeam = sectionType.contains("I-BEAM", true) || sectionType.contains("W-SECTION", true) ||
            sectionType.contains("IPE", true) || sectionType.contains("HEA", true) || sectionType.contains("HEB", true) ||
            sectionType.contains("I/H", true) || sectionType.contains("Plate Girder", true)
        val isHSS = sectionType.contains("HSS", true) || sectionType.contains("RHS", true) ||
            sectionType.contains("SHS", true) || sectionType.contains("Circular Hollow", true) ||
            sectionType.contains("Pipe", true)
        val isChannel = sectionType.contains("CHANNEL", true) || sectionType.contains("UPN", true) || sectionType.contains("C Channel", true)
        val isAngle = sectionType.contains("ANGLE", true) || sectionType.contains("L ", true) || sectionType.contains("L Angle", true)

        // ── Layout zones (matching ProfessionalSteelDrawing) ──
        val margin = 40f
        val tableHeight = 110f
        val tableTop = H - tableHeight - margin

        // Elevation view (top half)
        val elevLeft = margin + 60f
        val elevRight = W - margin - 60f
        val elevTop = margin + 50f
        val elevBottom = H * 0.42f

        // Cross-section (bottom-left)
        val sectLeft = margin + 30f
        val sectRight = W * 0.46f
        val sectTop = elevBottom + 50f
        val sectBottom = tableTop - 15f

        // Connection detail (bottom-right)
        val connLeft = W * 0.54f
        val connRight = W - margin - 30f
        val connTop = sectTop
        val connBottom = sectBottom

        // ════════════════════════════════════════════════════════
        //  1. ELEVATION VIEW
        // ════════════════════════════════════════════════════════
        val viewW = elevRight - elevLeft
        val viewH = elevBottom - elevTop
        val scaleX = viewW / memberLength.toFloat()
        val scaleY = (viewH * 0.4f) / sectionHeight.toFloat()
        val scale = minOf(scaleX, scaleY)

        val sLen = memberLength.toFloat() * scale
        val sDep = sectionHeight.toFloat() * scale
        val sTf = flangeThickness.toFloat() * scale
        val sEp = endPlateThickness.toFloat() * scale * 3f  // Slightly exaggerated for visibility

        val cx = (elevLeft + elevRight) / 2f
        val cy = (elevTop + elevBottom) / 2f
        val mLeft = cx - sLen / 2f
        val mRight = cx + sLen / 2f
        val mTop = cy - sDep / 2f
        val mBot = cy + sDep / 2f

        // Main body rectangle
        canvas.drawRect(mLeft, mTop, mRight, mBot, fillPaint(steelGray))
        canvas.drawRect(mLeft, mTop, mRight, mBot, createPaint(Color.argb(128, 255, 255, 255), 1.2f))

        // Flange lines for I-Beam / Channel
        if (isIBeam || isChannel) {
            canvas.drawLine(mLeft, mTop + sTf, mRight, mTop + sTf, createPaint(steelDarkGray, 1f))
            canvas.drawLine(mLeft, mBot - sTf, mRight, mBot - sTf, createPaint(steelDarkGray, 1f))
        }

        // End plates (left and right)
        canvas.drawRect(mLeft - sEp, mTop - 8f, mLeft, mBot + 8f, fillPaint(plateGray))
        canvas.drawRect(mLeft - sEp, mTop - 8f, mLeft, mBot + 8f, outlineP)
        canvas.drawRect(mRight, mTop - 8f, mRight + sEp, mBot + 8f, fillPaint(plateGray))
        canvas.drawRect(mRight, mTop - 8f, mRight + sEp, mBot + 8f, outlineP)

        // Dimensions
        canvas.drawHDim(mLeft, mRight, mBot + 10f, "${memberLength.toInt()} mm")
        canvas.drawVDim(mTop, mBot, mRight + sEp + 15f, "d=${sectionHeight.toInt()}")

        // Section name label
        canvas.drawTextCentered(sectionName, cx, mTop - 12f, textPaint(Color.parseColor("#00BCD4"), 16f, true))

        // ELEVATION label
        canvas.drawTextCentered("ELEVATION", (elevLeft + elevRight) / 2f, elevTop - 20f, labelP)

        // ════════════════════════════════════════════════════════
        //  2. CROSS-SECTION VIEW (Section A-A)
        // ════════════════════════════════════════════════════════
        val secCx = (sectLeft + sectRight) / 2f
        val secCy = (sectTop + sectBottom) / 2f
        val secScale = minOf((sectRight - sectLeft) * 0.6f / flangeWidth.toFloat(), (sectBottom - sectTop) * 0.6f / sectionHeight.toFloat())
        val sW = flangeWidth.toFloat() * secScale
        val sH = sectionHeight.toFloat() * secScale
        val sFT = flangeThickness.toFloat() * secScale
        val sWT = webThickness.toFloat() * secScale

        val scx = secCx - sW / 2f
        val scy = secCy - sH / 2f

        // Outer rectangle (filled)
        canvas.drawRect(scx, scy, scx + sW, scy + sH, fillPaint(sectionFill))
        canvas.drawRect(scx, scy, scx + sW, scy + sH, createPaint(steelGray, 1.5f))

        // I-beam internal web lines
        if (isIBeam) {
            val halfTw = sWT / 2f
            canvas.drawLine(secCx - halfTw, scy + sFT, secCx - halfTw, scy + sH - sFT, createPaint(steelGray, 1f))
            canvas.drawLine(secCx + halfTw, scy + sFT, secCx + halfTw, scy + sH - sFT, createPaint(steelGray, 1f))
        }

        // Channel: web lines offset to one side
        if (isChannel) {
            val halfTw = sWT / 2f
            canvas.drawLine(scx + sW * 0.3f - halfTw, scy + sFT, scx + sW * 0.3f - halfTw, scy + sH - sFT, createPaint(steelGray, 1f))
            canvas.drawLine(scx + sW * 0.3f + halfTw, scy + sFT, scx + sW * 0.3f + halfTw, scy + sH - sFT, createPaint(steelGray, 1f))
        }

        // HSS/Pipe: inner rectangle (hollow section)
        if (isHSS) {
            val innerW = sW - 2 * sWT
            val innerH = sH - 2 * sWT
            if (innerW > 0 && innerH > 0) {
                canvas.drawRect(scx + sWT, scy + sWT, scx + sWT + innerW, scy + sWT + innerH, createPaint(BG_COLOR, 0.5f))
                canvas.drawRect(scx + sWT, scy + sWT, scx + sWT + innerW, scy + sWT + innerH, thinP)
            }
        }

        // Cross-section dimensions
        canvas.drawTextCentered("b=$flangeWidth", secCx, scy + sH + 18f, smallP)
        // Vertical label "d=xxx" drawn rotated via text
        canvas.drawText("d=$sectionHeight", scx - 18f, secCy + 5f, smallP)

        // SECTION A-A label
        canvas.drawTextCentered("SECTION A-A", secCx, sectTop - 20f, labelP)

        // ════════════════════════════════════════════════════════
        //  3. CONNECTION DETAIL (Bolts on End Plate)
        // ════════════════════════════════════════════════════════
        val connCx = (connLeft + connRight) / 2f
        val connCy = (connTop + connBottom) / 2f
        val connScale = minOf((connRight - connLeft) * 0.7f / flangeWidth.toFloat(), (connBottom - connTop) * 0.7f / sectionHeight.toFloat())
        val cW = flangeWidth.toFloat() * connScale
        val cH = sectionHeight.toFloat() * connScale

        val epx = connCx - cW / 2f
        val epy = connCy - cH / 2f

        // End plate rectangle (transparent fill)
        canvas.drawRect(epx, epy, epx + cW, epy + cH, fillPaint(Color.argb(80, 149, 165, 166)))
        canvas.drawRect(epx, epy, epx + cW, epy + cH, createPaint(plateGray, 1.2f))

        // Center lines (dashed)
        val dashP = createPaint(extGray, 0.8f).apply {
            pathEffect = DashPathEffect(floatArrayOf(8f, 4f), 0f)
        }
        canvas.drawLine(connCx, epy - 15f, connCx, epy + cH + 15f, dashP)
        canvas.drawLine(epx - 15f, connCy, epx + cW + 15f, connCy, dashP)

        // Bolts (2 per row, arranged vertically)
        val boltR = 6f
        val safeBoltCount = maxOf(boltCount, 1)
        for (i in 0 until safeBoltCount) {
            val by = epy + 20f + i * (cH - 40f) / maxOf(safeBoltCount - 1, 1)
            // Left bolt
            canvas.drawCircle(connCx - cW * 0.25f, by, boltR, fillPaint(boltOrange))
            canvas.drawCircle(connCx - cW * 0.25f, by, boltR, createPaint(Color.argb(180, 255, 255, 255), 1f))
            // Right bolt
            canvas.drawCircle(connCx + cW * 0.25f, by, boltR, fillPaint(boltOrange))
            canvas.drawCircle(connCx + cW * 0.25f, by, boltR, createPaint(Color.argb(180, 255, 255, 255), 1f))
        }

        // Weld symbol (if weldSize > 0)
        if (weldSize > 0) {
            val weldLabel = "weld=${weldSize.toInt()}mm"
            canvas.drawTextCentered(weldLabel, connCx, epy + cH + 20f, tinyP)
        }

        // Bolt label
        if (boltCount > 0) {
            val boltLabel = "${boltCount}x\u00D8${boltDia.toInt()}"
            canvas.drawTextCentered(boltLabel, connCx, epy - 8f, smallP)
        }

        // CONNECTION label
        canvas.drawTextCentered("CONNECTION", connCx, connTop - 20f, labelP)

        // ════════════════════════════════════════════════════════
        //  4. PROPERTIES TABLE (bottom strip, matching on-screen)
        // ════════════════════════════════════════════════════════
        val tblX = margin
        val tblW = W - margin * 2f

        // Table header background
        canvas.drawRect(tblX, tableTop, tblX + tblW, tableTop + 28f, fillPaint(tblHeaderBg))
        canvas.drawTextCentered("STEEL PROPERTIES: $sectionName", tblX + tblW / 2f, tableTop + 20f, textPaint(dimWhite, 14f, true))

        // Table data rows in 2 columns
        val rowY1 = tableTop + 48f
        val rowY2 = tableTop + 70f
        val colX1 = tblX + 20f
        val colX2 = tblX + tblW / 2f + 20f

        // Convert from mm² to cm² and mm⁴ to cm⁴ for display
        val areaStr = if (area > 0) "%.1f".format(area / 100.0) else "--"
        val ixStr = if (ix > 0) "%.0f".format(ix / 1e8) else "--"
        val wStr = if (weightPerMeter > 0) "%.1f".format(weightPerMeter) else "--"

        canvas.drawText("Area: $areaStr cm\u00B2", colX1, rowY1, smallP)
        canvas.drawText("Inertia Ix: $ixStr cm\u2074", colX2, rowY1, smallP)
        canvas.drawText("Weight: $wStr kg/m", colX1, rowY2, smallP)
        canvas.drawText("Length: ${memberLength.toInt()} mm", colX2, rowY2, smallP)

        // Table border
        canvas.drawRect(tblX, tableTop, tblX + tblW, tableTop + tableHeight, createPaint(Color.argb(50, 170, 170, 170), 1f))

        // ── Title Block ──
        drawTitleBlock(canvas, W - 300f, H - 55f, 300f, 55f, "Steel Detail")

        // ── SAFE/UNSAFE badge ──
        val badgeX = W - 150f
        val badgeY = margin + 10f
        if (isSafe) {
            canvas.drawText("\u2713", badgeX, badgeY + 20f, textPaint(Color.parseColor("#2ECC71"), 36f, true))
            canvas.drawText("SAFE", badgeX + 30f, badgeY + 20f, textPaint(Color.parseColor("#2ECC71"), 18f, true))
        } else {
            canvas.drawText("\u2717", badgeX, badgeY + 20f, textPaint(SECONDARY_RED, 36f, true))
            canvas.drawText("UNSAFE", badgeX + 30f, badgeY + 20f, textPaint(SECONDARY_RED, 18f, true))
        }

        return bitmap
    }

    // ========== GENERATE ADVANCED BEAM DRAWING WITH BMD/SFD ==========
    fun generateBeamDrawingWithDiagrams(
        beamWidth: Double, beamDepth: Double, span: Double,
        mainRebarDia: Double, mainRebarCount: Int,
        stirrupDia: Double, stirrupSpacing: Double,
        cover: Double = 50.0,
        hasTopSteel: Boolean = false, topRebarDia: Double = 0.0, topRebarCount: Int = 0,
        momentPoints: List<Pair<Double, Double>> = emptyList(),
        shearPoints: List<Pair<Double, Double>> = emptyList(),
        maxMoment: Double = 0.0,
        maxShear: Double = 0.0,
        isSafe: Boolean = true
    ): Bitmap {
        val W = 1200; val H = 1400
        val (bitmap, canvas) = createCanvas(W, H)

        val outlineP = createPaint(Color.WHITE, 1.5f)
        val titleP = textPaint(Color.WHITE, 22f, true)
        val subtitleP = textPaint(DIM_TEXT, 16f, true)

        // ============ PART 1: BEAM ELEVATION (top half) ============
        canvas.drawTextCentered("BEAM REINFORCEMENT DETAIL", W / 2f, 30f, titleP)

        val marginL = 80f; val marginR = 80f; val marginT = 60f
        val mainBottom = 420f
        val availW = W - marginL - marginR - 60f
        val availH = mainBottom - marginT - 40f
        val scaleW = availW / span.toFloat()
        val scaleH = availH / beamDepth.toFloat()
        val scale = min(scaleW, scaleH) * 0.75f

        val bDrawW = span.toFloat() * scale
        val bDrawH = beamDepth.toFloat() * scale
        val bDrawD = beamWidth.toFloat() * scale * 0.3f
        val bLeft = marginL + 40f
        val bTop = marginT + 30f
        val bRight = bLeft + bDrawW
        val bBottom = bTop + bDrawH

        // 3D beam body
        canvas.drawRect(bLeft, bTop, bRight, bBottom, fillPaint(CONCRETE))
        canvas.drawPath(Path().apply {
            moveTo(bLeft, bTop); lineTo(bLeft + bDrawD * 0.3f, bTop - bDrawD * 0.2f)
            lineTo(bRight + bDrawD * 0.3f, bTop - bDrawD * 0.2f); lineTo(bRight, bTop); close()
        }, fillPaint(CONCRETE_TOP))
        canvas.drawPath(Path().apply {
            moveTo(bRight, bTop); lineTo(bRight + bDrawD * 0.3f, bTop - bDrawD * 0.2f)
            lineTo(bRight + bDrawD * 0.3f, bBottom - bDrawD * 0.2f); lineTo(bRight, bBottom); close()
        }, fillPaint(CONCRETE_SIDE))
        canvas.drawRect(bLeft, bTop, bRight, bBottom, outlineP)

        // Supports
        val supportSize = 20f
        canvas.drawPath(Path().apply {
            moveTo(bLeft - supportSize/2, bBottom); lineTo(bLeft + supportSize/2, bBottom)
            lineTo(bLeft, bBottom + supportSize); close()
        }, fillPaint(SUPPORT))
        canvas.drawLine(bLeft - supportSize, bBottom + supportSize, bLeft + supportSize, bBottom + supportSize, outlineP)
        canvas.drawPath(Path().apply {
            moveTo(bRight - supportSize/2, bBottom); lineTo(bRight + supportSize/2, bBottom)
            lineTo(bRight, bBottom + supportSize * 0.7f); close()
        }, fillPaint(SUPPORT))
        canvas.drawCircle(bRight - 6f, bBottom + supportSize * 0.7f + 4f, 3f, fillPaint(SUPPORT))
        canvas.drawCircle(bRight + 6f, bBottom + supportSize * 0.7f + 4f, 3f, fillPaint(SUPPORT))
        canvas.drawLine(bRight - supportSize, bBottom + supportSize, bRight + supportSize, bBottom + supportSize, outlineP)

        // Support labels
        canvas.drawTextCentered("Pin", bLeft, bBottom + supportSize + 16f, textPaint(DIM_TEXT, 14f))
        canvas.drawTextCentered("Roller", bRight, bBottom + supportSize + 16f, textPaint(DIM_TEXT, 14f))

        // Load arrows (distributed)
        val arrowP = createPaint(SECONDARY_RED, 1.2f)
        val numArrows = 12
        for (i in 0..numArrows) {
            val ax = bLeft + i * bDrawW / numArrows
            canvas.drawLine(ax, bTop - 25f, ax, bTop - 2f, arrowP)
            // Arrowhead
            canvas.drawPath(Path().apply {
                moveTo(ax, bTop - 2f); lineTo(ax - 3f, bTop - 8f); lineTo(ax + 3f, bTop - 8f); close()
            }, fillPaint(SECONDARY_RED))
        }
        canvas.drawLine(bLeft, bTop - 25f, bRight, bTop - 25f, arrowP)
        canvas.drawTextCentered("w (UDL)", (bLeft + bRight) / 2f, bTop - 32f, textPaint(SECONDARY_RED, 16f, true))

        // Main reinforcement (bottom)
        val rebarR = maxOf(mainRebarDia.toFloat() / 2f * scale * 0.5f, 3f)
        val rebarY = bBottom - cover.toFloat() * scale - rebarR
        val spacing = (bDrawW - 2 * cover.toFloat() * scale) / maxOf(mainRebarCount - 1, 1)
        for (i in 0 until mainRebarCount) {
            val rx = bLeft + cover.toFloat() * scale + i * spacing
            canvas.drawRebar(rx, rebarY, rebarR, REBAR_BLUE)
        }

        // Stirrups with spacing annotation
        val stirrupP = createPaint(STIRRUP, 1.5f)
        val stirrupY1 = bTop + cover.toFloat() * scale
        val stirrupY2 = bBottom - cover.toFloat() * scale
        val stirrupSpacingPx = stirrupSpacing.toFloat() * scale
        var sx = bLeft + stirrupSpacingPx
        var stirrupCount = 0
        while (sx < bRight - stirrupSpacingPx) {
            canvas.drawRect(sx - 2f, stirrupY1, sx + 2f, stirrupY2, stirrupP)
            sx += stirrupSpacingPx
            stirrupCount++
        }

        // Stirrup spacing dimension
        if (stirrupCount > 1) {
            val dimY = bTop - 5f
            canvas.drawHDim(
                bLeft + stirrupSpacingPx, bLeft + stirrupSpacingPx * 2,
                dimY, "@${stirrupSpacing.toInt()}", -18f, createPaint(STIRRUP, 1f)
            )
        }

        // Top reinforcement
        if (hasTopSteel && topRebarCount > 0) {
            val topR = maxOf(topRebarDia.toFloat() / 2f * scale * 0.5f, 3f)
            val topY = bTop + cover.toFloat() * scale + topR
            val topSpacing = (bDrawW - 2 * cover.toFloat() * scale) / maxOf(topRebarCount - 1, 1)
            // Draw top bars at support zones only (L/3 each end)
            val supportZone = bDrawW / 3f
            for (i in 0 until topRebarCount) {
                val rx = bLeft + cover.toFloat() * scale + i * topSpacing
                // Left support zone
                if (rx < bLeft + supportZone) canvas.drawRebar(rx, topY, topR, TOP_REBAR)
                // Right support zone
                if (rx > bRight - supportZone) canvas.drawRebar(rx, topY, topR, TOP_REBAR)
            }
            // Label
            canvas.drawTextCentered("Top bars (L/3 zones)", (bLeft + bLeft + supportZone) / 2f, topY - rebarR - 8f, textPaint(TOP_REBAR, 13f))
        }

        // Dimensions
        canvas.drawHDim(bLeft, bRight, bBottom + supportSize + 28f, "L = ${span.toInt()} mm")
        canvas.drawVDim(bTop, bBottom, bLeft - 25f, "h=${beamDepth.toInt()}")
        canvas.drawVDim(bTop, bTop + cover.toFloat() * scale, bRight + 25f, "c=${cover.toInt()}")

        // Cross-section inset
        val csX = 80f; val csY = 480f; val csScale = 0.45f
        val csW = beamWidth.toFloat() * scale * csScale
        val csH = beamDepth.toFloat() * scale * csScale

        canvas.drawRect(csX, csY, csX + csW, csY + csH, fillPaint(CONCRETE))
        canvas.drawRect(csX, csY, csX + csW, csY + csH, outlineP)

        val csCover = cover.toFloat() * scale * csScale
        canvas.drawRect(csX + csCover, csY + csCover, csX + csW - csCover, csY + csH - csCover, createPaint(STIRRUP, 1.5f))

        val csRebarR = maxOf(mainRebarDia.toFloat() * csScale * 0.3f, 3f)
        val csBarY = csY + csH - csCover - csRebarR
        for (i in 0 until minOf(mainRebarCount, 6)) {
            val rx = if (mainRebarCount <= 2) {
                csX + csW / 2f
            } else {
                csX + csCover + csRebarR + i * (csW - 2 * csCover - 2 * csRebarR) / maxOf(mainRebarCount - 1, 1)
            }
            canvas.drawRebar(rx, csBarY, csRebarR, REBAR_BLUE)
        }
        if (hasTopSteel && topRebarCount > 0) {
            val topR2 = maxOf(topRebarDia.toFloat() * csScale * 0.3f, 3f)
            val topY2 = csY + csCover + topR2
            for (i in 0 until minOf(topRebarCount, 4)) {
                val rx = if (topRebarCount <= 2) {
                    csX + csW / 2f
                } else {
                    csX + csCover + topR2 + i * (csW - 2 * csCover - 2 * topR2) / maxOf(topRebarCount - 1, 1)
                }
                canvas.drawRebar(rx, topY2, topR2, TOP_REBAR)
            }
        }

        canvas.drawTextCentered("Section A-A", csX + csW / 2f, csY - 10f, textPaint(DIM_TEXT, 15f, true))
        canvas.drawVDim(csY, csY + csH, csX + csW + 15f, "b=${beamWidth.toInt()}")
        canvas.drawVDim(csY, csY + csH, csX - 20f, "h=${beamDepth.toInt()}")

        // Reinforcement schedule table
        drawRebarTable(canvas,
            x = W * 0.35f, y = 470f,
            data = listOf(
                listOf("Mark", "Dia", "No.", "Spacing", "Length", "Type"),
                listOf("B1", "${mainRebarDia.toInt()}", "$mainRebarCount", "-", "${span.toInt()} mm", "Main"),
                listOf("S1", "${stirrupDia.toInt()}", "$stirrupCount", "@${stirrupSpacing.toInt()}", "-", "Stirrup")
            ) + if (hasTopSteel && topRebarCount > 0)
                listOf(listOf("T1", "${topRebarDia.toInt()}", "$topRebarCount", "-", "${(span/3).toInt()} mm", "Top"))
            else emptyList()
        )

        // Status badge
        val statusColor = if (isSafe) Color.parseColor("#546E7A") else SECONDARY_RED
        // The fallback drawing only knows the beam design's pass flag (BeamViewModel passes res.isSafe), and it draws the
        // design's moment and shear diagrams and its bars. It runs no check of its own and draws none for bar layout,
        // anchorage, deflection or cracking, so it must not claim SAFE.
        //
        // The stamp stays one word: 160 px from the right edge at 20f holds "PRELIMINARY" and nothing longer. The basis is
        // drawn from the left margin, where the 1200 px width is, in two lines of at most 110 characters each at 14f -
        // about 850 px at the widest, so it ends well inside the sheet - and 18 px apart, clear of the BMD at 580.
        val statusText = if (isSafe) "PRELIMINARY" else "CHECK FAILED"
        canvas.drawText(statusText, W - 160f, 480f, textPaint(statusColor, 20f, true))
        canvas.drawText("Not for construction", W - 160f, 500f, textPaint(DIM_TEXT, 14f))
        canvas.drawText(
            "The stamp is the beam design's own verdict. This sheet draws its moment and shear diagrams and its bars;",
            80f, 518f, textPaint(DIM_TEXT, 14f)
        )
        canvas.drawText(
            "bar layout, anchorage, deflection and cracking are neither checked nor drawn here.",
            80f, 536f, textPaint(DIM_TEXT, 14f)
        )

        // ============ PART 2: BENDING MOMENT DIAGRAM ============
        val bmdTop = 580f
        val bmdHeight = 180f
        val bmdLeft = marginL + 40f
        val bmdWidth = bDrawW

        // BMD background
        canvas.drawRect(bmdLeft - 10f, bmdTop - 10f, bmdLeft + bmdWidth + 10f, bmdTop + bmdHeight + 10f,
            fillPaint(Color.parseColor("#0D1117")))
        canvas.drawRect(bmdLeft - 10f, bmdTop - 10f, bmdLeft + bmdWidth + 10f, bmdTop + bmdHeight + 10f,
            createPaint(Color.parseColor("#333333"), 0.5f))

        canvas.drawText("BENDING MOMENT DIAGRAM (BMD)", bmdLeft + bmdWidth / 2f, bmdTop - 2f,
            textPaint(Color.parseColor("#4A90D9"), 14f, true))

        // Baseline
        canvas.drawLine(bmdLeft, bmdTop + bmdHeight, bmdLeft + bmdWidth, bmdTop + bmdHeight,
            createPaint(DIM_LINE, 0.5f))

        if (momentPoints.isNotEmpty()) {
            val maxM = momentPoints.maxOfOrNull { it.second } ?: 1.0
            val bmdScale = (bmdHeight - 30f) / maxM.toFloat()

            // Filled area
            val bmdFill = fillPaint(Color.parseColor("#1A3A5C"))
            val bmdLine = createPaint(Color.parseColor("#4A90D9"), 2f)
            val bmdPath = Path()
            bmdPath.moveTo(bmdLeft, bmdTop + bmdHeight)

            for (pt in momentPoints) {
                val px = bmdLeft + pt.first.toFloat() / span.toFloat() * bmdWidth
                val py = bmdTop + bmdHeight - pt.second.toFloat() * bmdScale
                bmdPath.lineTo(px, py)
            }
            bmdPath.lineTo(bmdLeft + bmdWidth, bmdTop + bmdHeight)
            bmdPath.close()
            canvas.drawPath(bmdPath, bmdFill)

            // Line
            val linePath = Path()
            for ((i, pt) in momentPoints.withIndex()) {
                val px = bmdLeft + pt.first.toFloat() / span.toFloat() * bmdWidth
                val py = bmdTop + bmdHeight - pt.second.toFloat() * bmdScale
                if (i == 0) linePath.moveTo(px, py) else linePath.lineTo(px, py)
            }
            canvas.drawPath(linePath, bmdLine)

            // Max moment annotation
            val maxPt = momentPoints.maxByOrNull { it.second }
            if (maxPt != null) {
                val px = bmdLeft + maxPt.first.toFloat() / span.toFloat() * bmdWidth
                val py = bmdTop + bmdHeight - maxPt.second.toFloat() * bmdScale
                canvas.drawText("M_max = ${"%.1f".format(maxPt.second)} kN.m", px + 10f, py - 5f,
                    textPaint(Color.parseColor("#4A90D9"), 14f, true))
                // Dashed line from peak to baseline
                canvas.drawLine(px, py, px, bmdTop + bmdHeight,
                    createPaint(Color.parseColor("#4A90D9"), 0.8f).apply {
                        pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
                    })
            }
        }

        // ============ PART 3: SHEAR FORCE DIAGRAM ============
        val sfdTop = bmdTop + bmdHeight + 40f
        val sfdHeight = 180f

        canvas.drawRect(bmdLeft - 10f, sfdTop - 10f, bmdLeft + bmdWidth + 10f, sfdTop + sfdHeight + 10f,
            fillPaint(Color.parseColor("#0D1117")))
        canvas.drawRect(bmdLeft - 10f, sfdTop - 10f, bmdLeft + bmdWidth + 10f, sfdTop + sfdHeight + 10f,
            createPaint(Color.parseColor("#333333"), 0.5f))

        canvas.drawText("SHEAR FORCE DIAGRAM (SFD)", bmdLeft + bmdWidth / 2f, sfdTop - 2f,
            textPaint(Color.parseColor("#E74C3C"), 14f, true))

        // Center line (zero line)
        val sfdCenterY = sfdTop + sfdHeight / 2f
        canvas.drawLine(bmdLeft, sfdCenterY, bmdLeft + bmdWidth, sfdCenterY,
            createPaint(DIM_LINE, 0.5f).apply { pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f) })

        if (shearPoints.isNotEmpty()) {
            val maxV = maxOf(
                shearPoints.maxOfOrNull { kotlin.math.abs(it.second) } ?: 1.0,
                1.0
            )
            val sfdScale = (sfdHeight / 2f - 20f) / maxV.toFloat()

            // Positive area (fill above center line)
            val sfdPosPath = Path()
            sfdPosPath.moveTo(bmdLeft, sfdCenterY)
            for (pt in shearPoints) {
                val px = bmdLeft + pt.first.toFloat() / span.toFloat() * bmdWidth
                val py = sfdCenterY - pt.second.toFloat() * sfdScale
                sfdPosPath.lineTo(px, py.coerceIn(sfdTop + 5f, sfdTop + sfdHeight - 5f))
            }
            sfdPosPath.lineTo(bmdLeft + bmdWidth, sfdCenterY)
            sfdPosPath.close()
            canvas.drawPath(sfdPosPath, fillPaint(Color.parseColor("#3D1111")))

            // Line
            val sfdLine = createPaint(Color.parseColor("#E74C3C"), 2f)
            val sfdPath = Path()
            for ((i, pt) in shearPoints.withIndex()) {
                val px = bmdLeft + pt.first.toFloat() / span.toFloat() * bmdWidth
                val py = sfdCenterY - pt.second.toFloat() * sfdScale
                if (i == 0) sfdPath.moveTo(px, py.coerceIn(sfdTop + 5f, sfdTop + sfdHeight - 5f))
                else sfdPath.lineTo(px, py.coerceIn(sfdTop + 5f, sfdTop + sfdHeight - 5f))
            }
            canvas.drawPath(sfdPath, sfdLine)

            // Max shear annotations
            val maxVPt = shearPoints.maxByOrNull { kotlin.math.abs(it.second) }
            if (maxVPt != null) {
                val px = bmdLeft + maxVPt.first.toFloat() / span.toFloat() * bmdWidth
                val py = sfdCenterY - maxVPt.second.toFloat() * sfdScale
                canvas.drawText("V_max = ${"%.1f".format(maxVPt.second)} kN", px + 10f,
                    py.coerceIn(sfdTop + 15f, sfdTop + sfdHeight - 5f),
                    textPaint(Color.parseColor("#E74C3C"), 14f, true))
            }
        }

        // Labels: + and - sides
        canvas.drawText("+V", bmdLeft - 25f, sfdTop + 20f, textPaint(SECONDARY_RED, 14f, true))
        canvas.drawText("-V", bmdLeft - 25f, sfdTop + sfdHeight - 5f, textPaint(SECONDARY_RED, 14f, true))

        // ============ PART 4: SUMMARY BOX ============
        val sumY = sfdTop + sfdHeight + 30f
        canvas.drawRect(marginL, sumY, W - marginR, sumY + 90f, fillPaint(Color.parseColor("#0D1117")))
        canvas.drawRect(marginL, sumY, W - marginR, sumY + 90f, createPaint(Color.parseColor("#444444"), 0.5f))

        canvas.drawText("STRUCTURAL ANALYSIS SUMMARY", marginL + 20f, sumY + 20f,
            textPaint(Color.WHITE, 16f, true))

        val infoP = textPaint(DIM_TEXT, 14f)
        canvas.drawText("Span: ${span.toInt()} mm  |  b x h: ${beamWidth.toInt()} x ${beamDepth.toInt()} mm",
            marginL + 20f, sumY + 42f, infoP)
        canvas.drawText("M_max: ${"%.1f".format(maxMoment)} kN.m  |  V_max: ${"%.1f".format(maxShear)} kN",
            marginL + 20f, sumY + 60f, infoP)
        canvas.drawText("Main: ${mainRebarCount}\u00D8${mainRebarDia.toInt()}  |  Stirrups: \u00D8${stirrupDia.toInt()} @ ${stirrupSpacing.toInt()} mm",
            marginL + 20f, sumY + 78f, infoP)

        // Status badge
        canvas.drawText(statusText, W - marginR - 80f, sumY + 50f, textPaint(statusColor, 28f, true))

        drawTitleBlock(canvas, W - 280f, H - 55f, 280f, 55f, "Beam Analysis")
        return bitmap
    }

    // ========== GENERATE SEISMIC DRAWING ==========
    // Renders a seismic design summary drawing with:
    //   - Building elevation with floor forces (arrows)
    //   - Force distribution chart (force per floor)
    //   - Response spectrum (Sa vs T)
    fun generateSeismicDrawing(
        totalHeight: Double,
        numFloors: Int,
        floorForces: List<com.civileg.app.domain.calculations.base.SeismicForceDistribution>,
        spectrumValues: List<com.civileg.app.domain.calculations.base.SpectrumValue>,
        baseShear: Double,
        fundamentalPeriod: Double,
        spectralAccel: Double,
        isSafe: Boolean
    ): Bitmap {
        val W = 1400; val H = 900
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 1.5f)

        // ===== PART 1: BUILDING ELEVATION WITH FLOOR FORCES (left) =====
        val elevL = 80f; val elevT = 100f
        val elevW = 280f; val elevH = 540f
        val baseY = elevT + elevH

        // Ground line
        val groundP = createPaint(SOIL_BROWN, 2f)
        canvas.drawLine(elevL - 30f, baseY, elevL + elevW + 30f, baseY, groundP)
        // Soil hatch
        for (i in 0..15) {
            val sx = elevL - 30f + i * 24f
            canvas.drawLine(sx, baseY, sx + 10f, baseY + 14f, createPaint(SOIL_BROWN, 1f))
        }

        // Building outline
        val bldgP = createPaint(CONCRETE_TOP, 2f)
        canvas.drawRect(elevL, elevT, elevL + elevW, baseY, fillPaint(Color.parseColor("#3A3A4E")))
        canvas.drawRect(elevL, elevT, elevL + elevW, baseY, bldgP)

        // Floor lines + force arrows
        if (floorForces.isNotEmpty()) {
            val maxH = floorForces.maxOfOrNull { it.floorHeight } ?: totalHeight
            val totalDrawH = elevH - 20f
            val forceColor = SECONDARY_RED
            val maxForce = floorForces.maxOfOrNull { kotlin.math.abs(it.lateralForce) } ?: 1.0

            // Floor levels + force arrows
            floorForces.forEachIndexed { idx, ff ->
                val yRatio = (ff.floorHeight / maxH.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
                val floorY = baseY - yRatio * totalDrawH

                // Floor slab line
                canvas.drawLine(elevL - 5f, floorY, elevL + elevW + 5f, floorY, createPaint(DIM_LINE, 1.5f))

                // Force arrow (pointing right, magnitude proportional)
                val arrowLen = (ff.lateralForce / maxForce).toFloat() * 80f
                val arrowY = floorY - 12f
                val arrowStartX = elevL + elevW + 10f
                val arrowEndX = arrowStartX + arrowLen
                canvas.drawLine(arrowStartX, arrowY, arrowEndX, arrowY, createPaint(forceColor, 2.5f))
                // Arrowhead
                canvas.drawPath(android.graphics.Path().apply {
                    moveTo(arrowEndX, arrowY)
                    lineTo(arrowEndX - 8f, arrowY - 4f)
                    lineTo(arrowEndX - 8f, arrowY + 4f)
                    close()
                }, fillPaint(forceColor))

                // Floor label
                canvas.drawBilingualText(
                    "F${ff.floorIndex}: ${"%.1f".format(java.util.Locale.US, ff.lateralForce)} kN",
                    arrowEndX + 8f, arrowY + 5f,
                    DIM_TEXT, 13f
                )
            }
        } else {
            // No floor forces — draw floor lines based on numFloors
            val floorH = elevH / numFloors.coerceAtLeast(1)
            for (i in 1 until numFloors) {
                val fy = baseY - i * floorH
                canvas.drawLine(elevL, fy, elevL + elevW, fy, createPaint(DIM_LINE, 1f))
            }
        }

        // Base shear arrow (at ground level, pointing into building)
        val bsArrowLen = 100f
        val bsStartX = elevL - bsArrowLen - 10f
        val bsEndX = elevL - 10f
        canvas.drawLine(bsStartX, baseY - 20f, bsEndX, baseY - 20f, createPaint(SECONDARY_RED, 3f))
        canvas.drawPath(android.graphics.Path().apply {
            moveTo(bsEndX, baseY - 20f)
            lineTo(bsEndX - 12f, baseY - 26f)
            lineTo(bsEndX - 12f, baseY - 14f)
            close()
        }, fillPaint(SECONDARY_RED))
        canvas.drawBilingualText(
            t("V = ${"%.1f".format(java.util.Locale.US, baseShear)} kN", "V = ${"%.1f".format(java.util.Locale.US, baseShear)} kN"),
            bsStartX - 5f, baseY - 30f,
            SECONDARY_RED, 16f, true
        )

        // Elevation dimensions
        canvas.drawVDim(elevT, baseY, elevL + elevW + 25f, "H = ${"%.1f".format(java.util.Locale.US, totalHeight)} m", offset = 25f)

        // Title
        canvas.drawTextCentered(
            "BUILDING ELEVATION & FORCE DISTRIBUTION",
            elevL + elevW / 2f, elevT - 30f,
            textPaint(DIM_TEXT, 18f, true)
        )

        // ===== PART 2: FORCE DISTRIBUTION CHART (right top) =====
        val chartL = 460f; val chartT = 100f
        val chartW = 880f; val chartH = 360f

        // Chart background
        canvas.drawRect(chartL, chartT, chartL + chartW, chartT + chartH, fillPaint(Color.parseColor("#0D1117")))
        canvas.drawRect(chartL, chartT, chartL + chartW, chartT + chartH, createPaint(Color.parseColor("#444444"), 0.5f))

        // Axes
        val axisP = createPaint(DIM_LINE, 1f)
        val axisOriginX = chartL + 60f
        val axisOriginY = chartT + chartH - 40f
        val axisMaxX = chartL + chartW - 20f
        val axisMaxY = chartT + 30f

        // Y axis (force)
        canvas.drawLine(axisOriginX, axisOriginY, axisOriginX, axisMaxY, axisP)
        // X axis (floor)
        canvas.drawLine(axisOriginX, axisOriginY, axisMaxX, axisOriginY, axisP)

        // Axis labels
        canvas.drawTextCentered(
            "Lateral Force (kN)",
            chartL + 30f, chartT + chartH / 2f,
            textPaint(DIM_TEXT, 13f, true)
        )
        // Rotate Y label by drawing it vertically
        canvas.drawTextCentered(
            "Floor",
            chartL + chartW / 2f, chartT + chartH - 10f,
            textPaint(DIM_TEXT, 13f, true)
        )

        if (floorForces.isNotEmpty()) {
            val maxF = floorForces.maxOfOrNull { kotlin.math.abs(it.lateralForce) } ?: 1.0
            val chartDrawW = axisMaxX - axisOriginX
            val chartDrawH = axisOriginY - axisMaxY

            // Bar chart: one bar per floor
            val barCount = floorForces.size
            val barW = chartDrawW / (barCount * 1.5f)
            val barGap = barW * 0.5f

            floorForces.forEachIndexed { idx, ff ->
                val barX = axisOriginX + idx * (barW + barGap) + barGap / 2f
                val barH = (ff.lateralForce / maxF).toFloat() * chartDrawH
                val barTop = axisOriginY - barH

                // Bar
                val barColor = if (ff.lateralForce > 0) REBAR_BLUE else SECONDARY_RED
                canvas.drawRect(barX, barTop, barX + barW, axisOriginY, fillPaint(barColor))
                canvas.drawRect(barX, barTop, barX + barW, axisOriginY, outlineP)

                // Value label above bar
                canvas.drawBilingualText(
                    "${"%.0f".format(java.util.Locale.US, ff.lateralForce)}",
                    barX + barW / 2f, barTop - 8f,
                    DIM_TEXT, 12f, true,
                    align = android.graphics.Paint.Align.CENTER
                )

                // Floor label below bar
                canvas.drawBilingualText(
                    "F${ff.floorIndex}",
                    barX + barW / 2f, axisOriginY + 18f,
                    DIM_TEXT, 12f,
                    align = android.graphics.Paint.Align.CENTER
                )
            }

            // Y-axis max value
            canvas.drawText("${"%.0f".format(java.util.Locale.US, maxF)}", axisOriginX - 30f, axisMaxY + 8f, textPaint(DIM_TEXT, 12f))
            canvas.drawText("0", axisOriginX - 20f, axisOriginY + 5f, textPaint(DIM_TEXT, 12f))
        } else {
            // Empty state
            canvas.drawBilingualText(
                "No force data",
                chartL + chartW / 2f, chartT + chartH / 2f,
                DIM_TEXT, 16f
            )
        }

        // Chart title
        canvas.drawTextCentered(
            "FLOOR FORCE DISTRIBUTION",
            chartL + chartW / 2f, chartT - 12f,
            textPaint(REBAR_BLUE, 16f, true)
        )

        // ===== PART 3: RESPONSE SPECTRUM (right bottom) =====
        val specL = 460f; val specT = 500f
        val specW = 880f; val specH = 360f

        // Background
        canvas.drawRect(specL, specT, specL + specW, specT + specH, fillPaint(Color.parseColor("#0D1117")))
        canvas.drawRect(specL, specT, specL + specW, specT + specH, createPaint(Color.parseColor("#444444"), 0.5f))

        // Axes
        val spOriginX = specL + 60f
        val spOriginY = specT + specH - 40f
        val spMaxX = specL + specW - 20f
        val spMaxY = specT + 30f

        canvas.drawLine(spOriginX, spOriginY, spOriginX, spMaxY, axisP)
        canvas.drawLine(spOriginX, spOriginY, spMaxX, spOriginY, axisP)

        canvas.drawTextCentered(
            "Spectral Accel Sa (g)",
            specL + 30f, specT + specH / 2f,
            textPaint(DIM_TEXT, 13f, true)
        )
        canvas.drawTextCentered(
            "Period T (sec)",
            specL + specW / 2f, specT + specH - 10f,
            textPaint(DIM_TEXT, 13f, true)
        )

        if (spectrumValues.isNotEmpty()) {
            val maxT = spectrumValues.maxOfOrNull { it.period } ?: 1.0
            val maxSa = spectrumValues.maxOfOrNull { it.spectralAcceleration } ?: 1.0

            val spDrawW = spMaxX - spOriginX
            val spDrawH = spOriginY - spMaxY

            // Draw spectrum curve
            val curveP = createPaint(SECONDARY_RED, 2.5f)
            val fillP = fillPaint(Color.parseColor("#1A3A5C"))
            val path = android.graphics.Path()
            val fillPath = android.graphics.Path()
            fillPath.moveTo(spOriginX, spOriginY)

            spectrumValues.forEachIndexed { idx, sv ->
                val px = spOriginX + (sv.period / maxT).toFloat() * spDrawW
                val py = spOriginY - (sv.spectralAcceleration / maxSa).toFloat() * spDrawH
                if (idx == 0) {
                    path.moveTo(px, py)
                    fillPath.lineTo(px, py)
                } else {
                    path.lineTo(px, py)
                    fillPath.lineTo(px, py)
                }
            }
            fillPath.lineTo(spMaxX, spOriginY)
            fillPath.close()
            canvas.drawPath(fillPath, fillP)
            canvas.drawPath(path, curveP)

            // Mark fundamental period
            val tPx = spOriginX + (fundamentalPeriod / maxT).toFloat() * spDrawW
            val dashP = createPaint(DIM_LINE, 1f).apply {
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 4f), 0f)
            }
            canvas.drawLine(tPx, spOriginY, tPx, spMaxY, dashP)
            canvas.drawBilingualText(
                "T₁ = ${"%.3f".format(java.util.Locale.US, fundamentalPeriod)} s",
                tPx + 5f, spMaxY + 15f,
                DIM_LINE, 12f
            )

            // Mark spectral accel at fundamental period
            val saY = spOriginY - (spectralAccel / maxSa).toFloat() * spDrawH
            canvas.drawCircle(tPx, saY, 5f, fillPaint(SECONDARY_RED))
            canvas.drawBilingualText(
                "Sa = ${"%.3f".format(java.util.Locale.US, spectralAccel)} g",
                tPx + 8f, saY - 8f,
                SECONDARY_RED, 12f, true
            )

            // Axis labels
            canvas.drawText("0", spOriginX - 15f, spOriginY + 5f, textPaint(DIM_TEXT, 12f))
            canvas.drawText("${"%.2f".format(java.util.Locale.US, maxT)}", spMaxX - 25f, spOriginY + 18f, textPaint(DIM_TEXT, 12f))
            canvas.drawText("${"%.2f".format(java.util.Locale.US, maxSa)}", spOriginX - 35f, spMaxY + 8f, textPaint(DIM_TEXT, 12f))
            canvas.drawText("0", spOriginX - 15f, spOriginY + 5f, textPaint(DIM_TEXT, 12f))
        }

        // Spectrum chart title
        canvas.drawTextCentered(
            "RESPONSE SPECTRUM",
            specL + specW / 2f, specT - 12f,
            textPaint(SECONDARY_RED, 16f, true)
        )

        // ===== STATUS BADGE =====
        val statusColor = if (isSafe) Color.parseColor("#546E7A") else SECONDARY_RED
        // The drawing only knows one flag - SeismicScreen passes res.sbcElf?.heightLimitOk == true, the SBC ELF height
        // limit of Table 12-1 for the selected SDC, where null means the table gives no limit for that SDC and is not a
        // pass. It must not claim the building is SAFE, and the line below must not say the flag is about something else.
        //
        // The stamp holds the word: 190 px at 28f holds "PRELIMINARY" and nothing longer. The basis is drawn from the left
        // margin in two lines of at most 110 characters at 14f, 18 px apart, where the 1400 px width is.
        val statusText = if (isSafe) "PRELIMINARY" else "REVIEW"
        canvas.drawText(statusText, W - 190f, 50f, textPaint(statusColor, 28f, true))
        canvas.drawText(
            "The stamp is the SBC ELF height-limit check of Table 12-1 for the selected SDC.",
            80f, 74f, textPaint(DIM_TEXT, 14f)
        )
        canvas.drawText(
            "The rest of the seismic review is not on this sheet.",
            80f, 92f, textPaint(DIM_TEXT, 14f)
        )

        // ===== TITLE BLOCK =====
        drawTitleBlock(canvas, W - 320f, H - 70f, 320f, 70f, "Seismic Analysis")
        canvas.drawBilingualText(
            "Scale: Not to scale - For reference only",
            80f, H - 20f, DIM_TEXT, 12f
        )
        return bitmap
    }

    // ========== GENERATE ACCURATE STEEL SECTION DRAWING ==========
    fun generateAccurateSteelSection(
        sectionName: String,
        sectionTypeName: String,
        h: Double, bf: Double, tw: Double, tf: Double,
        gradeName: String, fy: Double, fu: Double,
        area: Double, ix: Double, sx: Double, zx: Double,
        weight: Double,
        rootR: Double = 0.0,
        outerDia: Double = 0.0,
        rhsW: Double = 0.0, rhsH: Double = 0.0, rhsT: Double = 0.0,
        legA: Double = 0.0, legB: Double = 0.0, angleThk: Double = 0.0,
        bfTop: Double = 0.0, bfBot: Double = 0.0, tfTop: Double = 0.0, tfBot: Double = 0.0
    ): Bitmap {
        val W = 800; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)
        val paint = createPaint(Color.WHITE, 2f)
        val fillP = fillPaint(Color.parseColor("#3D3D3D"))
        val textP = textPaint(Color.WHITE, 16f, true)

        val cx = W / 2f; val cy = H / 2f
        val scale = minOf(W * 0.6f / maxOf(h, bf, outerDia, rhsW, rhsH, legA, legB, 10.0).toFloat(), 5f)

        val sh = h.toFloat() * scale
        val sw = bf.toFloat() * scale
        val stw = tw.toFloat() * scale
        val stf = tf.toFloat() * scale

        when {
            sectionTypeName.contains("CHS", true) || sectionTypeName.contains("Pipe", true) -> {
                val r = (outerDia.toFloat() * scale) / 2f
                canvas.drawCircle(cx, cy, r, fillP)
                canvas.drawCircle(cx, cy, r, paint)
                if (r - stw > 0) {
                    canvas.drawCircle(cx, cy, r - stw, fillPaint(BG_COLOR))
                    canvas.drawCircle(cx, cy, r - stw, paint)
                }
            }
            sectionTypeName.contains("RHS", true) || sectionTypeName.contains("SHS", true) -> {
                val rw = rhsW.toFloat() * scale
                val rh = rhsH.toFloat() * scale
                val rt = rhsT.toFloat() * scale
                canvas.drawRect(cx - rw/2, cy - rh/2, cx + rw/2, cy + rh/2, fillP)
                canvas.drawRect(cx - rw/2, cy - rh/2, cx + rw/2, cy + rh/2, paint)
                if (rw - 2*rt > 0 && rh - 2*rt > 0) {
                    canvas.drawRect(cx - rw/2 + rt, cy - rh/2 + rt, cx + rw/2 - rt, cy + rh/2 - rt, fillPaint(BG_COLOR))
                    canvas.drawRect(cx - rw/2 + rt, cy - rh/2 + rt, cx + rw/2 - rt, cy + rh/2 - rt, paint)
                }
            }
            sectionTypeName.contains("Angle", true) || sectionTypeName.contains("L-Section", true) -> {
                val sa = legA.toFloat() * scale
                val sb = legB.toFloat() * scale
                val t = angleThk.toFloat() * scale
                val path = Path().apply {
                    moveTo(cx - sb/2, cy - sa/2)
                    lineTo(cx - sb/2 + t, cy - sa/2)
                    lineTo(cx - sb/2 + t, cy + sa/2 - t)
                    lineTo(cx + sb/2, cy + sa/2 - t)
                    lineTo(cx + sb/2, cy + sa/2)
                    lineTo(cx - sb/2, cy + sa/2)
                    close()
                }
                canvas.drawPath(path, fillP)
                canvas.drawPath(path, paint)
            }
            else -> {
                // I-Beam / C-Section / T-Section / Plate Girder (Default to I-profile)
                canvas.drawRect(cx - sw/2, cy - sh/2, cx + sw/2, cy - sh/2 + stf, fillP)
                canvas.drawRect(cx - sw/2, cy - sh/2, cx + sw/2, cy - sh/2 + stf, paint)
                canvas.drawRect(cx - stw/2, cy - sh/2 + stf, cx + stw/2, cy + sh/2 - stf, fillP)
                canvas.drawRect(cx - stw/2, cy - sh/2 + stf, cx + stw/2, cy + sh/2 - stf, paint)
                canvas.drawRect(cx - sw/2, cy + sh/2 - stf, cx + sw/2, cy + sh/2, fillP)
                canvas.drawRect(cx - sw/2, cy + sh/2 - stf, cx + sw/2, cy + sh/2, paint)
            }
        }

        canvas.drawTextCentered(sectionName, cx, 50f, textPaint(Color.CYAN, 20f, true))
        canvas.drawText("Area: ${"%.1f".format(area/100)} cm2", 50f, H - 100f, textP)
        canvas.drawText("Weight: ${"%.1f".format(weight)} kg/m", 50f, H - 70f, textP)
        canvas.drawText("Grade: $gradeName", 50f, H - 40f, textP)

        return bitmap
    }

    // ========== GENERATE WALL OPENING DRAWING ==========
    // Every element is driven by the calc result: opening position (offset input), lintel depth, bottom bars,
    // stirrups and wall mesh. A row is drawn only when the engine supplied it (value > 0); nothing is invented.
    // Views: 1) Wall elevation to scale  2) Lintel section A-A to scale  3) Schedule from the engine values.
    fun generateWallOpeningDrawing(
        wallHeight: Double,
        wallThickness: Double,
        openingWidth: Double,
        openingHeight: Double,
        openingFromBase: Double,
        wallLength: Double,
        fcu: Double,
        fy: Double,
        isSafe: Boolean,
        /** Single page verdict. Defaults derive from [isSafe]; callers pass the tri-state text. */
        verdict: String = if (isSafe) "Result: PASS" else "Result: FAIL (see warnings in the app)",
        openingOffsetLeft: Double? = null,
        cover: Double = 25.0,
        lintelDepth: Double = 0.0,
        lintelBarDia: Double = 0.0,
        lintelBarCount: Int = 0,
        stirrupDia: Double = 0.0,
        stirrupLegs: Int = 0,
        stirrupSpacing: Double = 0.0,
        /** Opening trim bars the engine reports (diameter, count per side); 0 means none were reported. */
        trimBarDia: Double = 0.0,
        trimBarCount: Int = 0,
        vMeshDia: Double = 0.0,
        vMeshSpacing: Double = 0.0,
        hMeshDia: Double = 0.0,
        hMeshSpacing: Double = 0.0,
        spanToDepth: Double = 0.0,
        codeLabel: String = "ECP 203",
        /** Strength label for the schedule: "fcu" on ECP (cube, no prime), "f'c" on ACI/SBC (cylinder). */
        fcLabel: String = "fcu"
    ): Bitmap {
        val W = 800; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)
        val fillConc = fillPaint(CONCRETE)
        val rebarP = createPaint(REBAR_BLUE, 3f)
        val stirrupP = createPaint(STIRRUP, 1.5f)
        val titleP = textPaint(Color.CYAN, 18f, true)
        val textP = textPaint(Color.WHITE, 14f, false)

        // Title and the single verdict for the page.
        // Vertical budget: title baseline 34 (18f -> bottom ~39), verdict baseline 62 (16f -> bottom ~66),
        // view-1 label baseline 96 (18f -> top ~78, bottom ~100), wall box top 112: nothing touches.
        canvas.drawText("Wall Opening Detail  |  $codeLabel", 40f, 34f, titleP)
        val verdictColor = when {
            verdict.contains("PASS") -> Color.parseColor("#2ECC71")
            verdict.contains("FAIL") -> Color.parseColor("#E74C3C")
            else -> Color.parseColor("#546E7A") // NOT ASSESSED: neutral grey, never a pass green and never a fail red
        }
        val verdictP = textPaint(verdictColor, 16f, true)
        canvas.drawText(verdict, 40f, 62f, verdictP)

        // ── View 1: elevation to scale ─────────────────────────────────────
        val boxL = 60f; val boxT = 112f; val boxW = 560f; val boxH = 238f
        val sc = minOf(boxW / wallLength, boxH / wallHeight).toFloat()
        val wW = (wallLength * sc).toFloat(); val wH = (wallHeight * sc).toFloat()
        val wL = boxL + (boxW - wW) / 2f; val wT = boxT
        canvas.drawRect(wL, wT, wL + wW, wT + wH, fillConc)
        val offset = openingOffsetLeft ?: ((wallLength - openingWidth) / 2.0)
        val oL = wL + (offset * sc).toFloat()
        val oW = (openingWidth * sc).toFloat()
        val oH = (openingHeight * sc).toFloat()
        val oT = wT + wH - ((openingFromBase + openingHeight) * sc).toFloat()
        canvas.drawRect(oL, oT, oL + oW, oT + oH, fillPaint(BG_COLOR))
        canvas.drawRect(oL, oT, oL + oW, oT + oH, createPaint(Color.YELLOW, 2f))
        canvas.drawRect(wL, wT, wL + wW, wT + wH, outlineP)

        // Lintel zone: the wall strip above the opening, from the opening head to the wall top
        val lintelH = if (lintelDepth > 0.0) lintelDepth else (wallHeight - openingFromBase - openingHeight)
        if (lintelBarCount > 0 && lintelBarDia > 0.0) {
            val barY = oT - ((cover + maxOf(stirrupDia, 0.0) + lintelBarDia / 2.0) * sc).toFloat().coerceAtLeast(0f)
            // stirrups at the engine spacing over the opening width
            if (stirrupSpacing > 0.0) {
                val step = (stirrupSpacing * sc).toFloat().coerceAtLeast(3f)
                var x = oL + (cover * sc).toFloat()
                val top = wT + (cover * sc).toFloat()
                while (x <= oL + oW - (cover * sc).toFloat() + 0.1f) {
                    canvas.drawLine(x, top, x, oT - (cover * sc).toFloat(), stirrupP)
                    x += step
                }
            }
            canvas.drawLine(oL, barY, oL + oW, barY, rebarP)
        }

        // Opening trim bars: the engine's count and diameter, one closed line per bar around the opening, with
        // the corner anchorage legs drawn to a graphic size (no dimension is claimed on the sheet).
        if (trimBarCount > 0 && trimBarDia > 0.0) {
            val trimP = createPaint(REBAR_BLUE, 2f)
            val barPx = (trimBarDia * sc).toFloat().coerceAtLeast(1.5f)
            val cvT = (cover * sc).toFloat()
            for (i in 0 until trimBarCount) {
                val inset = cvT + barPx * (i + 0.5f)
                canvas.drawRect(oL - inset, oT - inset, oL + oW + inset, oT + oH + inset, trimP)
            }
            val hook = barPx * 4f
            val ci = cvT + barPx * 0.5f
            for (sx in listOf(-1f, 1f)) {
                for (sy in listOf(-1f, 1f)) {
                    val cx = if (sx < 0f) oL - ci else oL + oW + ci
                    val cy = if (sy < 0f) oT - ci else oT + oH + ci
                    canvas.drawLine(cx, cy, cx + sx * hook, cy, trimP)
                    canvas.drawLine(cx, cy, cx, cy + sy * hook, trimP)
                }
            }
            canvas.drawText("${trimBarCount}T${trimBarDia.toInt()} trim", oL + 6f, oT + oH * 0.72f, trimP)
        }

        // Dimensions: two rows below the wall (offset, then overall length); sizes inside/right so nothing overprints
        if (oL - wL > 60f) canvas.drawHDim(wL, oL, wT + wH, "${offset.toInt()}", 18f)
        canvas.drawHDim(wL, wL + wW, wT + wH, "L = ${wallLength.toInt()} mm", 70f)
        canvas.drawVDim(wT, wT + wH, wL + wW, "H = ${wallHeight.toInt()} mm", 30f)
        if (oW > 120f && oH > 40f) {
            canvas.drawText("${openingWidth.toInt()} x ${openingHeight.toInt()}", oL + 8f, oT + oH / 2f, textP)
        }
        canvas.drawText("View 1: Wall Elevation (opening offset ${offset.toInt()} mm from left end)", 60f, 96f, titleP)

        // ── View 2: lintel section to scale ───────────────────────────────
        val secL = 70f; val secT = 480f; val secBoxW = 260f; val secBoxH = 230f
        canvas.drawText("View 2: Lintel Section", secL, secT - 14f, titleP)
        val sc2 = minOf(secBoxW / wallThickness, secBoxH / lintelH).toFloat()
        val bW2 = (wallThickness * sc2).toFloat(); val hH2 = (lintelH * sc2).toFloat()
        val bx = secL + (secBoxW - bW2) / 2f
        canvas.drawRect(bx, secT, bx + bW2, secT + hH2, fillConc)
        canvas.drawRect(bx, secT, bx + bW2, secT + hH2, outlineP)
        val cv = (cover * sc2).toFloat()
        if (stirrupDia > 0.0) {
            canvas.drawRect(bx + cv, secT + cv, bx + bW2 - cv, secT + hH2 - cv, createPaint(STIRRUP, 2f))
        }
        if (lintelBarCount > 0 && lintelBarDia > 0.0) {
            val r = (lintelBarDia / 2.0 * sc2).toFloat().coerceAtLeast(3f)
            val inset = cv + (stirrupDia * sc2).toFloat() + r
            val y = secT + hH2 - inset
            val x0 = bx + inset; val x1 = bx + bW2 - inset
            for (i in 0 until lintelBarCount) {
                val x = if (lintelBarCount == 1) (x0 + x1) / 2f else x0 + (x1 - x0) * i / (lintelBarCount - 1)
                canvas.drawRebar(x, y, r, REBAR_BLUE)
            }
        }
        canvas.drawHDim(bx, bx + bW2, secT + hH2, "b = ${wallThickness.toInt()}", 16f)
        canvas.drawVDim(secT, secT + hH2, bx + bW2, "h = ${lintelH.toInt()}", 12f)

        // ── View 3: schedule (engine values only) ─────────────────────────
        val tx = 430f; var ty = secT + 6f
        canvas.drawText("View 3: Schedule", tx, secT - 14f, titleP)
        fun row(text: String) { canvas.drawText(text, tx, ty, textP); ty += 22f }
        row("$fcLabel = ${"%.0f".format(fcu)} MPa,  fy = ${"%.0f".format(fy)} MPa")
        if (cover > 0.0) row("Clear cover = ${cover.toInt()} mm")
        if (spanToDepth > 0.0) row("L/d = ${"%.2f".format(spanToDepth)}")
        if (lintelBarCount > 0) row("Lintel bottom: ${lintelBarCount}T${lintelBarDia.toInt()}")
        if (stirrupDia > 0.0 && stirrupSpacing > 0.0) row("Stirrups: T${stirrupDia.toInt()} x $stirrupLegs legs @ ${stirrupSpacing.toInt()}")
        if (trimBarCount > 0) row("Opening trim: ${trimBarCount}T${trimBarDia.toInt()} each side")
        if (vMeshDia > 0.0) row("Wall vertical: T${vMeshDia.toInt()} @ ${vMeshSpacing.toInt()} each face")
        if (hMeshDia > 0.0) row("Wall horizontal: T${hMeshDia.toInt()} @ ${hMeshSpacing.toInt()} each face")

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Wall Opening Detail")
        return bitmap
    }

    // ========== GENERATE WIND LOAD DRAWING ==========
    // 3 Views: 1) Building Elevation & Wind Vector  2) Pressure Distribution Diagram  3) Roof Pressure Detail
    fun generateWindLoadDrawing(
        basicSpeed: Double,
        height: Double,
        width: Double,
        depth: Double,
        qzMax: Double,
        baseShear: Double
    ): Bitmap {
        val W = 800; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)
        val windP = createPaint(Color.CYAN, 2.5f)
        val titleP = textPaint(Color.CYAN, 18f, true)
        val labelP = textPaint(Color.WHITE, 13f, false)

        // View 1: Building Elevation (Top Left)
        val bL = 80f; val bT = 80f; val bW = 280f; val bH = 340f
        canvas.drawRect(bL, bT, bL + bW, bT + bH, fillPaint(CONCRETE))
        canvas.drawRect(bL, bT, bL + bW, bT + bH, outlineP)

        // Wind arrows on windward face
        for (i in 0..5) {
            val ay = bT + 40f + i * 50f
            canvas.drawLine(bL - 50f, ay, bL - 5f, ay, windP)
            canvas.drawLine(bL - 15f, ay - 8f, bL - 5f, ay, windP)
            canvas.drawLine(bL - 15f, ay + 8f, bL - 5f, ay, windP)
        }
        canvas.drawText("View 1: Building Elevation", bL - 40f, bT - 20f, titleP)
        canvas.drawText("V = $basicSpeed m/s", bL - 50f, bT + bH + 25f, labelP)

        // View 2: Wind Pressure Diagram (Top Right)
        val pL = 440f; val pT = 80f; val pW = 280f; val pH = 340f
        val path = Path().apply {
            moveTo(pL, pT + pH)
            lineTo(pL + 160f, pT + 40f)
            lineTo(pL + 200f, pT)
            lineTo(pL, pT)
            close()
        }
        canvas.drawPath(path, fillPaint(Color.argb(100, 0, 200, 255)))
        canvas.drawPath(path, createPaint(Color.CYAN, 2f))
        canvas.drawText("View 2: Wind Pressure q(z)", pL, pT - 20f, titleP)
        canvas.drawText("q_max = ${"%.2f".format(qzMax)} kN/m²", pL + 40f, pT + 30f, labelP)
        canvas.drawText("Base Shear = ${"%.1f".format(baseShear)} kN", pL + 40f, pT + pH - 20f, labelP)

        // View 3: Roof Wind Pressure Zone (Bottom Left)
        val rL = 80f; val rT = 480f; val rW = 640f; val rH = 240f
        canvas.drawRect(rL, rT, rL + rW, rT + rH, fillPaint(BG_COLOR))
        canvas.drawRect(rL, rT, rL + rW, rT + rH, outlineP)
        // Roof slope / flat line
        canvas.drawLine(rL + 40f, rT + 180f, rL + rW / 2f, rT + 60f, createPaint(Color.WHITE, 3f))
        canvas.drawLine(rL + rW / 2f, rT + 60f, rL + rW - 40f, rT + 180f, createPaint(Color.WHITE, 3f))
        // Suction arrows on roof
        canvas.drawLine(rL + 200f, rT + 100f, rL + 200f, rT + 40f, windP)
        canvas.drawLine(rL + 440f, rT + 100f, rL + 440f, rT + 40f, windP)
        canvas.drawText("View 3: Roof Pressure Distribution & Suction Zones", rL, rT - 15f, titleP)

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Wind Analysis Detail")
        return bitmap
    }

    // ========== GENERATE SOIL BEARING DRAWING ==========
    // 3 Views: 1) Foundation Plan View  2) Subsurface Soil Stratum & GWT  3) Contact Pressure Distribution
    fun generateSoilBearingDrawing(
        width: Double,
        length: Double,
        depth: Double,
        cohesion: Double,
        phi: Double,
        qUlt: Double,
        qAllow: Double,
        qMin: Double = Double.NaN,
        gwt: Double,
        isSafe: Boolean
    ): Bitmap {
        val W = 800; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)
        val titleP = textPaint(Color.CYAN, 18f, true)
        val labelP = textPaint(Color.WHITE, 13f, false)

        // View 1: Foundation Plan View (Top Left)
        // Same convention as the in-app sheet (ProfessionalSoilStructureDrawing): L horizontal, B vertical,
        // rectangle scaled to the real L:B proportions inside the 320px box, column block centred.
        val pL = 60f; val pT = 60f; val pW = 320f; val pH = 320f
        val safeL = if (length > 0.0) length else 1.0
        val safeB = if (width > 0.0) width else 1.0
        val planScale = pW / maxOf(safeL, safeB).toFloat()
        val drawL = (safeL * planScale).toFloat()
        val drawB = (safeB * planScale).toFloat()
        val planX = pL + (pW - drawL) / 2f
        val planY = pT + (pH - drawB) / 2f
        canvas.drawRect(planX, planY, planX + drawL, planY + drawB, fillPaint(CONCRETE))
        canvas.drawRect(planX, planY, planX + drawL, planY + drawB, outlineP)
        val colW = minOf(120f, drawL * 0.4f); val colH = minOf(120f, drawB * 0.4f)
        canvas.drawRect(planX + (drawL - colW) / 2f, planY + (drawB - colH) / 2f,
            planX + (drawL + colW) / 2f, planY + (drawB + colH) / 2f, fillPaint(CONCRETE_SIDE))
        canvas.drawHDim(planX, planX + drawL, pT + pH + 20f, "L = ${"%.2f".format(length)} m")
        canvas.drawVDim(pL - 20f, planY, planY + drawB, "B = ${"%.2f".format(width)} m")
        canvas.drawText("View 1: Foundation Plan", pL, pT - 20f, titleP)

        // View 2: Soil Profile & Water Table (Top Right)
        val sL = 440f; val sT = 60f; val sW = 320f; val sH = 320f
        canvas.drawRect(sL, sT, sL + sW, sT + sH, fillPaint(SOIL_BROWN))
        canvas.drawHatch(sL, sT, sW, sH, spacing = 18f)
        // Foundation block embedded
        canvas.drawRect(sL + 80f, sT + 80f, sL + 240f, sT + 160f, fillPaint(CONCRETE))
        canvas.drawRect(sL + 80f, sT + 80f, sL + 240f, sT + 160f, outlineP)
        // Water Table Line - drawn only when the caller supplies a depth (NaN/blank: omitted, never invented).
        // Placed by the gwt argument against the embedment depth: the foundation block spans ground (sT+80) to base (sT+160) over `depth` metres.
        if (!gwt.isNaN() && gwt > 0.0 && depth > 0.0) {
            val gwtY = sT + 80f + (gwt / depth).toFloat() * 80f
            if (gwtY in sT + 10f..sT + sH - 10f) {
                canvas.drawLine(sL, gwtY, sL + sW, gwtY, createPaint(WATER_BLUE, 3f))
                canvas.drawText("▼ GWT = ${"%.1f".format(gwt)} m", sL + 20f, gwtY - 10f, textPaint(Color.CYAN, 14f, true))
            }
        }
        canvas.drawText("View 2: Soil Profile & GWT", sL, sT - 20f, titleP)

        // View 3: Contact Pressure Diagram (Bottom)
        val qL = 60f; val qT = 460f; val qW = 700f; val qH = 260f
        canvas.drawRect(qL, qT, qL + qW, qT + qH, fillPaint(BG_COLOR))
        canvas.drawRect(qL, qT, qL + qW, qT + qH, outlineP)
        canvas.drawText("View 3: Contact Pressure & Capacity", qL, qT - 15f, titleP)
        // Scaled pressure diagram: heights are proportional to the pressures. q_allow is the
        // reference line at 100px above the baseline; q_max/q_min scale against it. The engine
        // reports a maximum contact pressure, not an ultimate capacity: labels read q_max/q_min.
        // q_min < 0 (uplift) dips below the baseline - drawn as computed, never clamped.
        val baseY = qT + 200f
        val diagL = qL + 100f; val diagR = qL + 600f
        canvas.drawLine(diagL - 20f, baseY, diagR + 20f, baseY, createPaint(Color.WHITE, 2f))
        val hasAllow = !qAllow.isNaN() && qAllow > 0.0
        val pxPerKpa = if (hasAllow) (100f / qAllow).toFloat() else (100f / maxOf(qUlt, 1.0)).toFloat()
        val qMinVal = if (qMin.isNaN()) qUlt else qMin
        if (hasAllow) {
            val allowY = baseY - 100f
            val dashP = createPaint(Color.YELLOW, 2f)
            dashP.pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)
            canvas.drawLine(diagL - 20f, allowY, diagR + 20f, allowY, dashP)
        }
        val yMax = baseY - (qUlt * pxPerKpa).toFloat()
        val yMin = baseY - (qMinVal * pxPerKpa).toFloat()
        val qPath = Path().apply {
            moveTo(diagL, baseY)
            lineTo(diagR, baseY)
            lineTo(diagR, yMax)
            lineTo(diagL, yMin)
            close()
        }
        canvas.drawPath(qPath, fillPaint(Color.argb(120, 74, 144, 217)))
        canvas.drawPath(qPath, createPaint(REBAR_BLUE, 2.5f))
        canvas.drawText("q_max = ${"%.1f".format(qUlt)} kN/m²", diagR + 10f, yMax + 5f, labelP)
        if (!qMin.isNaN()) canvas.drawText("q_min = ${"%.1f".format(qMinVal)} kN/m²", qL + 10f, yMin + 5f, labelP)
        if (hasAllow) canvas.drawText("q_allow = ${"%.1f".format(qAllow)} kN/m²", diagR + 10f, baseY - 100f - 6f, labelP)
        else canvas.drawText("q_allow not entered", diagR + 10f, baseY - 100f, labelP)

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Soil Bearing Detail")
        return bitmap
    }

    // ========== GENERATE CONCRETE MIX DRAWING ==========
    // 3 Views: 1) Mix Proportions Bar Chart  2) Volumetric Breakdown  3) Target Strength Profile
    fun generateConcreteMixDrawing(
        targetFc: Double,
        cement: Double,
        water: Double,
        fineAgg: Double,
        coarseAgg: Double,
        wcRatio: Double,
        slump: Double
    ): Bitmap {
        val W = 800; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)
        val titleP = textPaint(Color.CYAN, 18f, true)
        val labelP = textPaint(Color.WHITE, 12f, false)

        // View 1: Mix Proportions Bar Chart (Top Left)
        val bL = 60f; val bT = 60f; val bW = 340f; val bH = 340f
        canvas.drawRect(bL, bT, bL + bW, bT + bH, fillPaint(BG_COLOR))
        canvas.drawRect(bL, bT, bL + bW, bT + bH, outlineP)

        val maxKg = maxOf(cement, water, fineAgg, coarseAgg, 100.0).toFloat()
        val bars = listOf(
            "Cement" to (cement.toFloat() / maxKg * (bH - 80f)),
            "Water" to (water.toFloat() / maxKg * (bH - 80f)),
            "Sand" to (fineAgg.toFloat() / maxKg * (bH - 80f)),
            "Gravel" to (coarseAgg.toFloat() / maxKg * (bH - 80f))
        )
        val colors = listOf(Color.GRAY, Color.CYAN, Color.YELLOW, Color.LTGRAY)
        bars.forEachIndexed { i, (name, h) ->
            val x = bL + 30f + i * 75f
            val y = bT + bH - 30f - h
            canvas.drawRect(x, y, x + 50f, bT + bH - 30f, fillPaint(colors[i]))
            canvas.drawText(name, x, bT + bH - 10f, labelP)
        }
        canvas.drawText("View 1: Mix Weights (kg/m³)", bL, bT - 20f, titleP)

        // View 2: Volumetric Breakdown Circle (Top Right)
        val cL = 440f; val cT = 60f; val cW = 320f; val cH = 340f
        canvas.drawRect(cL, cT, cL + cW, cT + cH, fillPaint(BG_COLOR))
        canvas.drawRect(cL, cT, cL + cW, cT + cH, outlineP)
        val cx = cL + cW / 2f; val cy = cT + cH / 2f
        canvas.drawCircle(cx, cy, 100f, fillPaint(CONCRETE))
        canvas.drawCircle(cx, cy, 100f, outlineP)
        canvas.drawText("W/C Ratio = ${"%.2f".format(wcRatio)}", cL + 40f, cT + 40f, labelP)
        canvas.drawText("Slump = ${"%.0f".format(slump)} mm", cL + 40f, cT + 70f, labelP)
        canvas.drawText("View 2: Volumetric Proportions", cL, cT - 20f, titleP)

        // View 3: Target Strength Curve (Bottom)
        val sL = 60f; val sT = 460f; val sW = 700f; val sH = 260f
        canvas.drawRect(sL, sT, sL + sW, sT + sH, fillPaint(BG_COLOR))
        canvas.drawRect(sL, sT, sL + sW, sT + sH, outlineP)
        canvas.drawText("Target Strength f_cr = ${"%.1f".format(targetFc)} MPa", sL + 40f, sT + 50f, labelP)
        canvas.drawText("View 3: Strength Gain & Quality Control Curve", sL, sT - 15f, titleP)

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Concrete Mix Detail")
        return bitmap
    }

    // ========== GENERATE REBAR TOOL DRAWING ==========
    // 3 Views: 1) Bar Geometry & Hook Detail  2) Development Length Anchorage  3) Lap Splice Detail
    fun generateRebarToolDrawing(
        barDia: Double,
        // Null when the page did not compute that length. The sheet used to take 0.0 for both, so a lap computed on
        // its own drew a development length of 0 mm beside a real lap.
        devLength: Double?,
        lapLength: Double?,
        weightPerM: Double,
        // Null when neither result carried a code: the sheet names no code rather than one it did not apply.
        codeName: String?,
        // True when weightPerM is the standard d^2/162 derived from the diameter, not a value off a weight result.
        weightDerived: Boolean = false
    ): Bitmap {
        val W = 800; val H = 800
        val (bitmap, canvas) = createCanvas(W, H)
        val outlineP = createPaint(Color.WHITE, 2f)
        val rebarP = createPaint(REBAR_BLUE, 3.5f)
        val titleP = textPaint(Color.CYAN, 18f, true)
        val labelP = textPaint(Color.WHITE, 13f, false)

        // View 1: Bar Geometry & Standard 90° Hook (Top Left)
        val bL = 60f; val bT = 60f; val bW = 340f; val bH = 320f
        canvas.drawRect(bL, bT, bL + bW, bT + bH, fillPaint(BG_COLOR))
        canvas.drawRect(bL, bT, bL + bW, bT + bH, outlineP)
        // Rebar with hook
        val path = Path().apply {
            moveTo(bL + 40f, bT + 160f)
            lineTo(bL + 240f, bT + 160f)
            lineTo(bL + 240f, bT + 80f)
        }
        canvas.drawPath(path, rebarP)
        canvas.drawText("Ø${"%.0f".format(barDia)} mm Hook", bL + 60f, bT + 140f, labelP)
        canvas.drawText("View 1: Bar Hook Geometry", bL, bT - 20f, titleP)

        // View 2: Development Length L_d (Top Right)
        val dL = 440f; val dT = 60f; val dW = 320f; val dH = 320f
        canvas.drawRect(dL, dT, dL + dW, dT + dH, fillPaint(BG_COLOR))
        canvas.drawRect(dL, dT, dL + dW, dT + dH, outlineP)
        if (devLength != null) {
            canvas.drawLine(dL + 30f, dT + 160f, dL + dW - 30f, dT + 160f, rebarP)
            canvas.drawHDim(dL + 30f, dL + dW - 30f, dT + 190f, "L_d = ${"%.0f".format(devLength)} mm")
        } else {
            canvas.drawText("L_d not calculated", dL + 30f, dT + 190f, labelP)
        }
        canvas.drawText("View 2: Development Length (L_d)", dL, dT - 20f, titleP)

        // View 3: Lap Splice L_s (Bottom)
        val sL = 60f; val sT = 440f; val sW = 700f; val sH = 280f
        canvas.drawRect(sL, sT, sL + sW, sT + sH, fillPaint(BG_COLOR))
        canvas.drawRect(sL, sT, sL + sW, sT + sH, outlineP)
        // Two overlapping bars
        if (lapLength != null) {
            canvas.drawLine(sL + 60f, sT + 120f, sL + 450f, sT + 120f, rebarP)
            canvas.drawLine(sL + 250f, sT + 150f, sL + 640f, sT + 150f, createPaint(TOP_REBAR, 3.5f))
            canvas.drawHDim(sL + 250f, sL + 450f, sT + 190f, "L_s = ${"%.0f".format(lapLength)} mm")
        } else {
            canvas.drawText("L_s not calculated", sL + 60f, sT + 190f, labelP)
        }
        canvas.drawText(
            "Weight = ${"%.3f".format(weightPerM)} kg/m" +
                (if (weightDerived) " (from d^2/162)" else "") +
                (codeName?.let { " - $it" } ?: ""),
            sL + 60f, sT + 240f, labelP
        )
        canvas.drawText("View 3: Lap Splice Detail (L_s)", sL, sT - 15f, titleP)

        drawTitleBlock(canvas, W - 280f, H - 60f, 280f, 60f, "Rebar Tool Detail")
        return bitmap
    }
}