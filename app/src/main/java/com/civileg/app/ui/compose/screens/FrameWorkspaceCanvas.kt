package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.theme.FrameCanvasColors
import com.civileg.app.ui.theme.FrameCanvasType
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.domain.entities.FrameAnalysisResult
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.typedName
import com.civileg.app.domain.entities.MemberDiagram
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.MemberLoadType
import com.civileg.app.domain.entities.NodalLoad
import com.civileg.app.domain.entities.SupportType
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The frames workspace canvas: one surface that holds the drawn model and the solved results.
 *
 * It replaces nothing on its own - the model, the loads and every number come from the page's view model and the
 * analysis engine. This file only draws what those hold and turns a tap into a hit on a joint or a member.
 *
 * Decluttering rule (Ahmed's bar, 12 Dec): at 1:1 the canvas carries the grid, the axes and the levels with one
 * per-storey maximum callout; member values are written only once the user has zoomed far enough that the pills do not
 * collide. Nothing is hidden behind a setting and nothing is invented: a member with no computed diagram gets no pill.
 */

/** The tool the canvas applies on the next tap. */
enum class FrameCanvasTool { Select, Pan, Move, Member, Support, Hinge, Section, Load, Erase }

/** What the canvas paints for the solved frame. */
enum class FrameDiagramMode { Moment, Shear, Axial, Deflection }

/** One tap resolved against the model. */
data class FrameCanvasTap(
    val worldX: Double,
    val worldY: Double,
    val nodeId: Int? = null,
    val memberId: Int? = null,
    val memberEndIsI: Boolean? = null
)

/** Distinct axis and level lines of the drawn model, and its extent. */
data class FrameGeometry(
    val minX: Double,
    val maxX: Double,
    val minY: Double,
    val maxY: Double,
    val axes: List<Double>,
    val levels: List<Double>
) {
    val widthM: Double get() = (maxX - minX).coerceAtLeast(1e-6)
    val heightM: Double get() = (maxY - minY).coerceAtLeast(1e-6)
}

private fun snapCoord(v: Double): Double = Math.round(v * 1000.0) / 1000.0

fun frameGeometryOf(nodes: List<FrameNode>): FrameGeometry {
    if (nodes.isEmpty()) return FrameGeometry(0.0, 1.0, 0.0, 1.0, emptyList(), emptyList())
    val xs = nodes.map { it.x }
    val ys = nodes.map { it.y }
    return FrameGeometry(
        minX = xs.min(),
        maxX = xs.max(),
        minY = ys.min(),
        maxY = ys.max(),
        axes = xs.map { snapCoord(it) }.distinct().sorted(),
        levels = ys.map { snapCoord(it) }.distinct().sorted()
    )
}

/** A, B, ... Z, AA, AB: the axis name of one distinct x line. */
fun axisName(index: Int): String {
    if (index < 0) return ""
    var n = index
    val sb = StringBuilder()
    while (n >= 0) {
        sb.append(('A'.code + n % 26).toChar())
        n = n / 26 - 1
    }
    return sb.reverse().toString()
}

/** The storey a member or joint sits on: 1 at the lowest level of the drawn model. */
fun storeyIndex(y: Double, levels: List<Double>): Int {
    if (levels.isEmpty()) return 1
    var best = 0
    var bestDelta = Double.MAX_VALUE
    for (i in levels.indices) {
        val delta = abs(levels[i] - y)
        if (delta < bestDelta) {
            bestDelta = delta
            best = i
        }
    }
    return best + 1
}

/** The smallest model extent that can be fitted, in metres. Below this the model is one point, not a frame. */
const val MIN_MODEL_EXTENT_M = 1e-3

/** Viewport that fits the whole model inside the canvas with room for the axis and level bubbles. */
fun fitFrameViewport(
    nodes: List<FrameNode>,
    widthPx: Float,
    heightPx: Float,
    paddingPx: Float = 110f
): ModelerViewport {
    if (nodes.isEmpty() || widthPx <= 1f || heightPx <= 1f) return ModelerViewport()
    val g = frameGeometryOf(nodes)
    // A model with no extent cannot be fitted. Dividing by its zero width is what put this page at 30000 px per metre,
    // where the whole canvas spans 36 mm and every later tap snaps into the same quarter metre, so one joint became
    // twelve at one coordinate. The default viewport is the honest answer here, and the canvas says the model has no
    // extent instead of drawing a frame that is not there.
    if (g.maxX - g.minX < MIN_MODEL_EXTENT_M || g.maxY - g.minY < MIN_MODEL_EXTENT_M) return ModelerViewport()
    val usableW = (widthPx - paddingPx * 2f).coerceAtLeast(40f)
    val usableH = (heightPx - paddingPx * 2f).coerceAtLeast(40f)
    val scale = min(usableW / g.widthM.toFloat(), usableH / g.heightM.toFloat()).coerceIn(2f, 30000f)
    val cx = (g.minX + g.maxX) / 2.0
    val cy = (g.minY + g.maxY) / 2.0
    return ModelerViewport(
        scale = scale,
        panX = widthPx / 2f - (cx * scale).toFloat(),
        panY = heightPx / 2f + (cy * scale).toFloat()
    )
}

/**
 * Viewport that opens the drawing at the canvas's full width.
 *
 * The whole-model fit below takes the smaller of the width fit and the height fit, and on a phone the height is the
 * one that binds: a two-storey portal is taller than the canvas is tall, so fitting all of it drew a 6 m frame about
 * 460 px wide on a 1080 px canvas and the page read as empty. A drawing is read at the width it is given, so this fit
 * uses the width and lets the height run past the bottom edge, which the engineer pans to. The model is aligned under
 * the top margin rather than centred, so the top of the frame is where the page starts.
 */
fun fitFrameViewportToWidth(
    nodes: List<FrameNode>,
    widthPx: Float,
    heightPx: Float,
    paddingPx: Float = 40f
): ModelerViewport {
    if (nodes.isEmpty() || widthPx <= 1f || heightPx <= 1f) return ModelerViewport()
    val g = frameGeometryOf(nodes)
    // Same rule as [fitFrameViewport]: a model that is one point keeps the default scale, so the drawing cannot be
    // thrown to a scale at which every tap lands in the same quarter metre.
    if (g.maxX - g.minX < MIN_MODEL_EXTENT_M || g.maxY - g.minY < MIN_MODEL_EXTENT_M) return ModelerViewport()
    val usableW = (widthPx - paddingPx * 2f).coerceAtLeast(40f)
    val scale = (usableW / g.widthM.toFloat()).coerceIn(2f, 30000f)
    val cx = (g.minX + g.maxX) / 2.0
    return ModelerViewport(
        scale = scale,
        panX = widthPx / 2f - (cx * scale).toFloat(),
        panY = paddingPx + (g.maxY * scale).toFloat()
    )
}

// ---------------------------------------------------------------------------------------------
// Palette
// ---------------------------------------------------------------------------------------------
private val CanvasBackground = FrameCanvasColors.canvas
private val GridMinor = FrameCanvasColors.gridMinor
private val GridMajor = FrameCanvasColors.line
private val AxisLine = FrameCanvasColors.axis
private val BubbleFill = FrameCanvasColors.raisedStrong
private val BubbleStroke = FrameCanvasColors.bubbleStroke
private val BubbleText = FrameCanvasColors.textOnDark
private val MemberConcrete = FrameCanvasColors.memberConcrete
private val MemberSteel = FrameCanvasColors.memberSteel
private val MemberSelected = FrameCanvasColors.amber
private val DiagramMoment = FrameCanvasColors.diagramMoment
private val DiagramShear = FrameCanvasColors.diagramShear
private val DiagramAxial = FrameCanvasColors.diagramAxial
private val DiagramDeflection = FrameCanvasColors.diagramDeflection
private val MaxCallout = FrameCanvasColors.amber
private val LabelPill = FrameCanvasColors.labelPill
private val SupportColor = FrameCanvasColors.textMutedOnDark
private val LoadColor = FrameCanvasColors.load
private val HintText = FrameCanvasColors.hint

/**
 * The narrowest model the canvas will frame by width.
 *
 * frameGeometryOf floors widthM at 1e-6 so the division in fitFrameViewportToWidth cannot be infinite, which means a
 * model with no width - a single joint, or a column whose two joints share an x - still produces a scale: millions of
 * pixels per metre, capped at 30000. Framing that is not framing anything, and it leaves the user drawing on a canvas
 * where a joint is 30 px wide. Below this width the canvas keeps the view it has.
 */
private const val MIN_FITTABLE_WIDTH_M = 0.001

@Composable
fun FrameWorkspaceCanvas(
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    nodalLoads: List<NodalLoad>,
    memberLoads: List<MemberLoad>,
    result: FrameAnalysisResult?,
    diagramMode: FrameDiagramMode,
    selectedMemberId: Int?,
    selectedNodeIds: Set<Int>,
    tool: FrameCanvasTool,
    pendingNodeId: Int?,
    viewport: ModelerViewport,
    onViewportChange: (ModelerViewport) -> Unit,
    onTap: (FrameCanvasTap) -> Unit,
    fitRequest: Int,
    /** Said on the canvas when every joint sits at one point, so an empty drawing is explained where it is seen. */
    noExtentHint: String = "",
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val context = LocalContext.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val viewportState by rememberUpdatedState(viewport)
    val nodesState by rememberUpdatedState(nodes)
    val membersState by rememberUpdatedState(members)
    val onViewportChangeState by rememberUpdatedState(onViewportChange)
    val onTapState by rememberUpdatedState(onTap)

    val geometry = remember(nodes) { frameGeometryOf(nodes) }

    // Fit when the model is loaded or the canvas is first measured. Panning and zooming after that are the user's.
    LaunchedEffect(fitRequest, canvasSize.width, canvasSize.height, nodes.size) {
        if (canvasSize.width > 0 && canvasSize.height > 0 && nodes.isNotEmpty()) {
            // A model with no width has nothing to frame by width, and fitFrameViewportToWidth divides by
            // geometry.widthM, which frameGeometryOf floors at 1e-6: one joint, or a column whose two joints share an
            // x, asks for a scale of millions and lands on the 30000 px/m cap. The drawing then sits at 30 px per
            // millimetre, and the next joint placed on that view is a fortieth of a millimetre away in world space,
            // so snap() - a 0.25 m grid - puts it on the same point as the first. What that leaves is a zero-length
            // member drawn on top of its own joint, and a press at its midpoint is a press on a joint: the member
            // tool places a node there instead of opening the member, which is exactly what its own rule says to do.
            // Keep the view where it is until the model spans something worth framing.
            if (geometry.widthM > MIN_FITTABLE_WIDTH_M) {
                onViewportChangeState(
                    fitFrameViewportToWidth(nodes, canvasSize.width.toFloat(), canvasSize.height.toFloat())
                )
            }
        }
    }

    val solved = result?.hasResults == true
    val diagrams = if (solved) result?.memberDiagrams.orEmpty() else emptyList()
    val fitScale = remember(nodes, canvasSize) {
        if (nodes.isEmpty() || canvasSize.width == 0) 1f
        else fitFrameViewportToWidth(nodes, canvasSize.width.toFloat(), canvasSize.height.toFloat()).scale
    }
    val showMemberValues = viewport.scale >= fitScale * 1.45f

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("frame_canvas")
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    onViewportChangeState(viewportState.transformed(centroid, pan, zoom))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val vp = viewportState
                    val world = vp.screenToWorld(offset)
                    val hit = hitTest(offset, vp, nodesState, membersState, 26f)
                    onTapState(
                        FrameCanvasTap(
                            worldX = world.first,
                            worldY = world.second,
                            nodeId = hit.first,
                            memberId = hit.second,
                            memberEndIsI = hit.third
                        )
                    )
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = CanvasBackground, size = size)

            val vp = viewport
            fun sx(x: Double) = vp.worldToScreen(x, 0.0).x
            fun sy(y: Double) = vp.worldToScreen(0.0, y).y

            if (nodes.isEmpty()) {
                drawCentredHint(textMeasurer, "لا يوجد إطار مرسوم بعد", size.height / 2f)
                return@Canvas
            }

            // Every joint at one point is not an empty model: the tables count joints and the drawing has nothing to
            // show. Said on the drawing itself, because that is where the engineer is looking when the page reads as
            // broken.
            if (geometry.axes.size < 2 && geometry.levels.size < 2 && noExtentHint.isNotEmpty()) {
                drawCentredHint(textMeasurer, noExtentHint, size.height / 2f)
            }

            // ---- grid, axes, levels -------------------------------------------------------
            drawWorkspaceGrid(vp, geometry, size)
            drawAxisBubbles(vp, geometry, textMeasurer)
            drawLevelBubbles(vp, geometry, textMeasurer)

            // ---- dimensions along the base -------------------------------------------------
            val baseY = geometry.minY
            drawDimensionLine(
                from = Offset(sx(geometry.minX), sy(baseY) + 46f),
                to = Offset(sx(geometry.maxX), sy(baseY) + 46f),
                label = String.format(java.util.Locale.ROOT, "%.2f m", geometry.widthM),
                textMeasurer = textMeasurer
            )

            // ---- members ------------------------------------------------------------------
            val selected = members.firstOrNull { it.id == selectedMemberId }
            for (member in members) {
                val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
                val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
                val a = vp.worldToScreen(ni.x, ni.y)
                val b = vp.worldToScreen(nj.x, nj.y)
                val isSelected = member.id == selectedMemberId
                val color = when (member.materialType) {
                    com.civileg.app.domain.entities.FrameMaterialType.Steel -> MemberSteel
                    else -> MemberConcrete
                }
                if (isSelected) {
                    // The halo the tapped member carries at any zoom: a wide translucent band and a bright core.
                    drawLine(
                        color = MemberSelected.copy(alpha = 0.22f),
                        start = a,
                        end = b,
                        strokeWidth = 16f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = MemberSelected,
                        start = a,
                        end = b,
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
                    )
                } else {
                    drawLine(color = color, start = a, end = b, strokeWidth = 3.2f, cap = StrokeCap.Round)
                }
            }

            // ---- hinges -------------------------------------------------------------------
            for (member in members) {
                if (!member.releaseI && !member.releaseJ) continue
                val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
                val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
                val a = vp.worldToScreen(ni.x, ni.y)
                val b = vp.worldToScreen(nj.x, nj.y)
                if (member.releaseI) drawCircle(FrameCanvasColors.onDark, radius = 5f, center = a)
                if (member.releaseJ) drawCircle(FrameCanvasColors.onDark, radius = 5f, center = b)
            }

            // ---- results ------------------------------------------------------------------
            // The diagram is painted first, under the loads. A member load's arrows are drawn 26 px off the member and
            // the band reaches 34 px, so the two share a strip, and the extreme's value pill used to land on the middle
            // arrow of the very load that produced it: the picture showed the answer on top of the question. The
            // support glyph is not this case - it hangs on the opposite side of a horizontal member - and what made it
            // unreadable was its own size, which drawSupportGlyph answers.
            if (solved) {
                if (diagramMode == FrameDiagramMode.Deflection) {
                    drawDeformedShape(vp, nodes, members, result, geometry)
                } else {
                    drawMemberDiagrams(
                        vp = vp,
                        nodes = nodes,
                        members = members,
                        diagrams = diagrams,
                        mode = diagramMode,
                        textMeasurer = textMeasurer,
                        showEveryMember = showMemberValues,
                        selectedMemberId = selectedMemberId
                    )
                }
            }

            // ---- supports -----------------------------------------------------------------
            for (node in nodes) {
                if (node.support == SupportType.Free) continue
                val p = vp.worldToScreen(node.x, node.y)
                drawSupportGlyph(p, node.support)
            }

            // ---- loads --------------------------------------------------------------------
            drawNodalLoads(vp, nodes, nodalLoads, textMeasurer, context)
            drawMemberLoads(vp, nodes, members, memberLoads, textMeasurer, context)

            // ---- joints -------------------------------------------------------------------
            for (node in nodes) {
                val p = vp.worldToScreen(node.x, node.y)
                val isSelected = node.id in selectedNodeIds
                drawCircle(
                    color = if (isSelected) MemberSelected else BubbleStroke,
                    radius = if (isSelected) 7f else 4.5f,
                    center = p
                )
                if (isSelected) {
                    drawCircle(
                        color = MemberSelected.copy(alpha = 0.18f),
                        radius = 20f,
                        center = p
                    )
                }
            }

            // ---- the pending start joint of a member being drawn --------------------------
            if (pendingNodeId != null) {
                nodes.firstOrNull { it.id == pendingNodeId }?.let { node ->
                    val p = vp.worldToScreen(node.x, node.y)
                    drawCircle(
                        color = MemberSelected.copy(alpha = 0.30f),
                        radius = 16f,
                        center = p
                    )
                    drawCircle(color = MemberSelected, radius = 6f, center = p)
                }
            }

            // ---- selected member tag ------------------------------------------------------
            if (selected != null) {
                val ni = nodes.firstOrNull { it.id == selected.nodeI }
                val nj = nodes.firstOrNull { it.id == selected.nodeJ }
                if (ni != null && nj != null) {
                    val mid = Offset(
                        (vp.worldToScreen(ni.x, ni.y).x + vp.worldToScreen(nj.x, nj.y).x) / 2f,
                        (vp.worldToScreen(ni.x, ni.y).y + vp.worldToScreen(nj.x, nj.y).y) / 2f
                    )
                    drawPill(
                        textMeasurer = textMeasurer,
                        text = memberTag(selected, nodes, geometry),
                        center = mid,
                        background = MemberSelected,
                        foreground = FrameCanvasColors.onAmber,
                        fontSize = FrameCanvasType.label
                    )
                }
            }

            // ---- the tool hint on an empty canvas ----------------------------------------
            if (members.isEmpty()) {
                drawCentredHint(textMeasurer, "اختر أداة العضو وابدأ من الشبكة", size.height - 120f)
            }
        }

        // One semantics node per member, at that member's own midpoint in screen space. The members are drawn inside a
        // DrawScope, which exposes nothing: until now the drawing was invisible to a screen reader and unreachable by
        // a tag, so neither a reader nor an instrumented test could find a member on the canvas. These nodes carry no
        // pointer input, so they cannot take a gesture from the canvas; they only make each member addressable.
        if (members.isNotEmpty() && canvasSize.width > 0) {
            members.forEach { member ->
                val ni = nodes.firstOrNull { it.id == member.nodeI }
                val nj = nodes.firstOrNull { it.id == member.nodeJ }
                if (ni == null || nj == null) return@forEach
                val a = viewport.worldToScreen(ni.x, ni.y)
                val b = viewport.worldToScreen(nj.x, nj.y)
                val cx = (a.x + b.x) / 2f
                val cy = (a.y + b.y) / 2f
                if (!cx.isFinite() || !cy.isFinite()) return@forEach
                Box(
                    modifier = Modifier
                        // Read from the live viewport on every layout pass, so a pan or a zoom moves the node with the
                        // member instead of leaving a box behind where the member used to be.
                        .offset { IntOffset((cx - 12.dp.toPx()).roundToInt(), (cy - 12.dp.toPx()).roundToInt()) }
                        .size(24.dp)
                        .testTag("canvas_member_${member.id}")
                        .clearAndSetSemantics { contentDescription = frameMemberA11yLabel(member, nodes) }
                )
            }
        }
    }
}

/**
 * What a screen reader says for one member on the canvas. The drawing itself says nothing, so this sentence is the
 * whole of what a member is to a reader who cannot see it: its name, what it is, and the two joints it spans.
 */
private fun frameMemberA11yLabel(member: FrameMember, nodes: List<FrameNode>): String {
    val kind = when (member.memberType) {
        FrameMemberType.Column -> "عمود"
        FrameMemberType.Brace -> "عنصر مائل"
        else -> "كمرة"
    }
    val name = frameMemberDisplayName(member)
    val i = nodes.firstOrNull { it.id == member.nodeI }
    val j = nodes.firstOrNull { it.id == member.nodeJ }
    return if (i != null && j != null) "$name، $kind، من العقدة ${i.id} إلى العقدة ${j.id}" else "$name، $kind"
}

private fun memberTag(member: FrameMember, nodes: List<FrameNode>, geometry: FrameGeometry): String {
    val ni = nodes.firstOrNull { it.id == member.nodeI }
    val nj = nodes.firstOrNull { it.id == member.nodeJ }
    val y = listOfNotNull(ni?.y, nj?.y).minOrNull() ?: 0.0
    val storey = storeyIndex(y, geometry.levels)
    val kind = when (member.memberType) {
        FrameMemberType.Column -> "عمود"
        FrameMemberType.Brace -> "مائل"
        else -> "كمرة"
    }
    val name = frameMemberDisplayName(member)
    return "$name · $kind · طابق $storey"
}

/** The frame name a card and the selection bar share. */
fun frameMemberDisplayName(member: FrameMember): String {
    // A name this app generated is not the engineer's: it is matched out in the same place the sheet matches it, so a
    // frame created before this change reads on screen exactly as one created after it.
    member.typedName().let { if (it.isNotEmpty()) return it }
    return when (member.memberType) {
        FrameMemberType.Column -> "C${member.id}"
        FrameMemberType.Brace -> "BR${member.id}"
        else -> "B${member.id}"
    }
}

// ---------------------------------------------------------------------------------------------
// Hit testing
// ---------------------------------------------------------------------------------------------
private fun hitTest(
    tap: Offset,
    vp: ModelerViewport,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    tolerancePx: Float
): Triple<Int?, Int?, Boolean?> {
    var bestNode: Int? = null
    var bestNodeDistance = tolerancePx
    for (node in nodes) {
        val p = vp.worldToScreen(node.x, node.y)
        val d = (p - tap).getDistance()
        if (d <= bestNodeDistance) {
            bestNodeDistance = d
            bestNode = node.id
        }
    }
    if (bestNode != null) return Triple(bestNode, null, null)

    var bestMember: Int? = null
    var bestEndIsI: Boolean? = null
    var bestDistance = tolerancePx
    for (member in members) {
        val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
        val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
        val a = vp.worldToScreen(ni.x, ni.y)
        val b = vp.worldToScreen(nj.x, nj.y)
        val d = pointToSegmentDistance(tap, a, b)
        if (d <= bestDistance) {
            bestDistance = d
            bestMember = member.id
            val ab = b - a
            val len2 = ab.x * ab.x + ab.y * ab.y
            val t = if (len2 <= 1e-6f) 0.5f else (((tap - a).x * ab.x + (tap - a).y * ab.y) / len2)
            bestEndIsI = t < 0.5f
        }
    }
    return Triple(null, bestMember, bestEndIsI)
}

private fun pointToSegmentDistance(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val len2 = ab.x * ab.x + ab.y * ab.y
    if (len2 <= 1e-6f) return (p - a).getDistance()
    var t = ((p - a).x * ab.x + (p - a).y * ab.y) / len2
    t = t.coerceIn(0f, 1f)
    val proj = Offset(a.x + ab.x * t, a.y + ab.y * t)
    return (p - proj).getDistance()
}

// ---------------------------------------------------------------------------------------------
// Drawing helpers
// ---------------------------------------------------------------------------------------------
private fun DrawScope.drawWorkspaceGrid(vp: ModelerViewport, geometry: FrameGeometry, size: Size) {
    val step = gridStepMeters(vp.scale)
    val topLeft = vp.screenToWorld(Offset(0f, 0f))
    val bottomRight = vp.screenToWorld(Offset(size.width, size.height))
    val minXWorld = min(topLeft.first, bottomRight.first)
    val maxXWorld = max(topLeft.first, bottomRight.first)
    val minYWorld = min(topLeft.second, bottomRight.second)
    val maxYWorld = max(topLeft.second, bottomRight.second)

    var x = kotlin.math.floor(minXWorld / step) * step
    while (x <= maxXWorld) {
        val px = vp.worldToScreen(x, 0.0).x
        drawLine(
            color = GridMinor,
            start = Offset(px, 0f),
            end = Offset(px, size.height),
            strokeWidth = 1f
        )
        x += step
    }
    var y = kotlin.math.floor(minYWorld / step) * step
    while (y <= maxYWorld) {
        val py = vp.worldToScreen(0.0, y).y
        drawLine(
            color = GridMinor,
            start = Offset(0f, py),
            end = Offset(size.width, py),
            strokeWidth = 1f
        )
        y += step
    }

    // The structural axis lines and storey levels, drawn over the working grid.
    for (axisX in geometry.axes) {
        val px = vp.worldToScreen(axisX, 0.0).x
        drawLine(
            color = AxisLine,
            start = Offset(px, 0f),
            end = Offset(px, size.height),
            strokeWidth = 1.4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
        )
    }
    for (levelY in geometry.levels) {
        val py = vp.worldToScreen(0.0, levelY).y
        drawLine(
            color = GridMajor,
            start = Offset(0f, py),
            end = Offset(size.width, py),
            strokeWidth = 1.2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
        )
    }
}

private fun gridStepMeters(scalePxPerMetre: Float): Double {
    val targetPx = 60f
    val raw = (targetPx / scalePxPerMetre).toDouble()
    val pow = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(raw)))
    val candidates = listOf(1.0, 2.0, 5.0, 10.0)
    for (c in candidates) {
        if (pow * c >= raw) return pow * c
    }
    return pow * 10.0
}

private fun DrawScope.drawAxisBubbles(vp: ModelerViewport, geometry: FrameGeometry, textMeasurer: TextMeasurer) {
    val y = (vp.worldToScreen(0.0, geometry.maxY).y - 54f).coerceAtLeast(22f)
    geometry.axes.forEachIndexed { index, axisX ->
        val px = vp.worldToScreen(axisX, 0.0).x
        drawLine(color = AxisLine, start = Offset(px, y), end = Offset(px, y + 26f), strokeWidth = 1.2f)
        drawCircle(color = BubbleFill, radius = 15f, center = Offset(px, y))
        drawCircle(color = BubbleStroke, radius = 15f, center = Offset(px, y), style = Stroke(width = 1.4f))
        val label = axisName(index)
        val layout = textMeasurer.measure(
            text = label,
            style = TextStyle(color = BubbleText, fontSize = FrameCanvasType.body, fontWeight = FontWeight.Bold)
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(px - layout.size.width / 2f, y - layout.size.height / 2f)
        )
    }
}

private fun DrawScope.drawLevelBubbles(vp: ModelerViewport, geometry: FrameGeometry, textMeasurer: TextMeasurer) {
    val x = (vp.worldToScreen(geometry.minX, 0.0).x - 46f).coerceAtLeast(20f)
    geometry.levels.forEachIndexed { index, levelY ->
        val py = vp.worldToScreen(0.0, levelY).y
        drawLine(color = AxisLine, start = Offset(x, py), end = Offset(x + 22f, py), strokeWidth = 1.2f)
        drawCircle(color = BubbleFill, radius = 13f, center = Offset(x, py))
        drawCircle(color = BubbleStroke, radius = 13f, center = Offset(x, py), style = Stroke(width = 1.2f))
        val layout = textMeasurer.measure(
            text = "${index + 1}",
            style = TextStyle(color = BubbleText, fontSize = FrameCanvasType.label, fontWeight = FontWeight.Bold)
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(x - layout.size.width / 2f, py - layout.size.height / 2f)
        )
    }
}

private fun DrawScope.drawDimensionLine(
    from: Offset,
    to: Offset,
    label: String,
    textMeasurer: TextMeasurer
) {
    drawLine(color = AxisLine, start = from, end = to, strokeWidth = 1.2f)
    drawLine(color = AxisLine, start = from - Offset(0f, 6f), end = from + Offset(0f, 6f), strokeWidth = 1.2f)
    drawLine(color = AxisLine, start = to - Offset(0f, 6f), end = to + Offset(0f, 6f), strokeWidth = 1.2f)
    // The value sits on a clear strip of the line rather than on top of it.
    val mid = Offset((from.x + to.x) / 2f, (from.y + to.y) / 2f)
    drawRect(
        color = CanvasBackground,
        topLeft = Offset(mid.x - 34f, mid.y - 9f),
        size = Size(68f, 18f)
    )
    val layout = textMeasurer.measure(
        text = label,
        style = TextStyle(color = HintText, fontSize = FrameCanvasType.label)
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(mid.x - layout.size.width / 2f, mid.y - layout.size.height / 2f)
    )
}

/**
 * The support a joint carries, drawn large enough to be read at the zoom the page opens at.
 *
 * It was an 11 px filled triangle in the muted text colour, and at fit zoom that is a speck under a 9 px joint dot:
 * the reader looking for the boundary condition that produced the moment diagram found nothing under A or B and read
 * the page as having solved a member with no supports at all. The other view draws the same joint at 22 px half-width
 * (FrameDrawingCanvas.drawSupportLarge), so the two views now state the boundary condition at one size.
 *
 * Pinned and fixed are drawn as different objects rather than one triangle with a tick under it, because they are the
 * pair that changes the number: a hinge carries no end moment and a fixed end carries wL^2/12, and a reader who cannot
 * tell them apart cannot check the diagram against the model.
 */
private fun DrawScope.drawSupportGlyph(p: Offset, support: SupportType) {
    val half = 16f
    val height = 18f

    /** The ground the reaction goes into: a line and the hatching that says it is ground. */
    fun ground(y: Float) {
        drawLine(
            color = SupportColor,
            start = Offset(p.x - half - 6f, y),
            end = Offset(p.x + half + 6f, y),
            strokeWidth = 3f
        )
        for (i in -3..3) {
            val hx = p.x + i * (half / 3f)
            drawLine(
                color = SupportColor.copy(alpha = 0.7f),
                start = Offset(hx, y),
                end = Offset(hx - 6f, y + 8f),
                strokeWidth = 1.6f
            )
        }
    }

    /** The hinge: a triangle standing on the ground line, apex at the joint. */
    fun hinge(baseY: Float) {
        val path = Path().apply {
            moveTo(p.x, p.y)
            lineTo(p.x - half, baseY)
            lineTo(p.x + half, baseY)
            close()
        }
        drawPath(path, color = SupportColor, style = Stroke(width = 2.4f))
    }

    when (support) {
        SupportType.Pin -> {
            hinge(p.y + height)
            ground(p.y + height)
        }
        SupportType.Fixed -> {
            // No hinge: the member is built into the ground, so the hatching sits directly on the joint.
            ground(p.y + 3f)
        }
        SupportType.Roller -> {
            val baseY = p.y + height * 0.8f
            hinge(baseY)
            drawCircle(color = SupportColor, radius = 4f, center = Offset(p.x - 7f, baseY + 5f))
            drawCircle(color = SupportColor, radius = 4f, center = Offset(p.x + 7f, baseY + 5f))
            ground(baseY + 10f)
        }
        SupportType.VerticalRoller -> {
            // The reaction is horizontal, so the symbol faces the joint from the side.
            val baseX = p.x - height
            val path = Path().apply {
                moveTo(p.x, p.y)
                lineTo(baseX, p.y - half)
                lineTo(baseX, p.y + half)
                close()
            }
            drawPath(path, color = SupportColor, style = Stroke(width = 2.4f))
            drawCircle(color = SupportColor, radius = 4f, center = Offset(baseX - 6f, p.y - 6f))
            drawCircle(color = SupportColor, radius = 4f, center = Offset(baseX - 6f, p.y + 6f))
            drawLine(
                color = SupportColor,
                start = Offset(baseX - 12f, p.y - half - 6f),
                end = Offset(baseX - 12f, p.y + half + 6f),
                strokeWidth = 3f
            )
        }
        SupportType.Free -> Unit
    }
}

private fun DrawScope.drawNodalLoads(
    vp: ModelerViewport,
    nodes: List<FrameNode>,
    nodalLoads: List<NodalLoad>,
    textMeasurer: TextMeasurer,
    context: android.content.Context
) {
    for (load in nodalLoads) {
        val node = nodes.firstOrNull { it.id == load.nodeId } ?: continue
        val p = vp.worldToScreen(node.x, node.y)
        val magnitude = sqrt(load.fx * load.fx + load.fy * load.fy)
        if (magnitude < 1e-9) continue
        val len = 34f
        val ux = (load.fx / magnitude).toFloat()
        val uy = (-load.fy / magnitude).toFloat()
        val start = Offset(p.x - ux * len, p.y - uy * len)
        drawLine(color = LoadColor, start = start, end = p, strokeWidth = 2.6f)
        drawArrowHead(tip = p, direction = Offset(ux, uy), color = LoadColor)
        // The number, not only the arrow: a diagram over an unlabelled load is a result with no stated cause.
        drawLoadLabel(
            text = context.getString(R.string.frame_nodal_load_format, magnitude) + " · " + load.loadCase,
            anchor = Offset(start.x, start.y - 10f),
            textMeasurer = textMeasurer
        )
    }
}

/**
 * A load's own value and case, beside the arrow that carries it.
 *
 * Drawn with a dark pill rather than bare text because a load arrow sits over the member, over the grid and over the
 * bending moment band depending on the sign, and text with no ground of its own is unreadable over one of the three.
 */
private fun DrawScope.drawLoadLabel(text: String, anchor: Offset, textMeasurer: TextMeasurer) {
    if (text.isEmpty()) return
    val layout = textMeasurer.measure(
        text = text,
        style = TextStyle(color = LoadColor, fontSize = FrameCanvasType.caption, fontWeight = FontWeight.Bold)
    )
    val w = layout.size.width + 8f
    val h = layout.size.height + 4f
    val topLeft = Offset(anchor.x - w / 2f, anchor.y - h / 2f)
    drawRoundRect(
        color = LabelPill.copy(alpha = 0.82f),
        topLeft = topLeft,
        size = Size(w, h),
        cornerRadius = CornerRadius(h / 2f, h / 2f)
    )
    drawText(textLayoutResult = layout, topLeft = Offset(topLeft.x + 4f, topLeft.y + 2f))
}

private fun DrawScope.drawMemberLoads(
    vp: ModelerViewport,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    memberLoads: List<MemberLoad>,
    textMeasurer: TextMeasurer,
    context: android.content.Context
) {
    for (load in memberLoads) {
        val member = members.firstOrNull { it.id == load.memberId } ?: continue
        val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
        val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
        val a = vp.worldToScreen(ni.x, ni.y)
        val b = vp.worldToScreen(nj.x, nj.y)
        val len = (b - a).getDistance()
        if (len < 2f) continue
        val dir = (b - a) / len
        val normal = Offset(-dir.y, dir.x)
        when (load.loadType) {
            MemberLoadType.PointLoad -> {
                val t = if (member.getLength(nodes) > 0) (load.position / member.getLength(nodes)).toFloat() else 0.5f
                val p = a + dir * (len * t.coerceIn(0f, 1f))
                val tip = p
                val tail = p + normal * 30f
                drawLine(color = LoadColor, start = tail, end = tip, strokeWidth = 2.6f)
                drawArrowHead(tip = tip, direction = (tip - tail) / ((tip - tail).getDistance().coerceAtLeast(0.01f)), color = LoadColor)
                drawLoadLabel(
                    text = context.getString(R.string.frame_point_load_format, load.value) + " · " + load.loadCase,
                    anchor = tail + normal * 10f,
                    textMeasurer = textMeasurer
                )
            }
            MemberLoadType.Moment -> {
                val t = if (member.getLength(nodes) > 0) (load.position / member.getLength(nodes)).toFloat() else 0.5f
                val p = a + dir * (len * t.coerceIn(0f, 1f))
                drawCircle(color = LoadColor, radius = 9f, center = p, style = Stroke(width = 2.4f))
                drawLoadLabel(
                    text = context.getString(R.string.frame_moment_load_format, load.value) + " · " + load.loadCase,
                    anchor = p + normal * 20f,
                    textMeasurer = textMeasurer
                )
            }
            else -> {
                val arrows = 5
                for (i in 0..arrows) {
                    val t = 0.08f + 0.84f * (i.toFloat() / arrows)
                    val p = a + dir * (len * t)
                    val tail = p + normal * 26f
                    drawLine(color = LoadColor.copy(alpha = 0.85f), start = tail, end = p, strokeWidth = 2f)
                    drawArrowHead(
                        tip = p,
                        direction = (p - tail) / ((p - tail).getDistance().coerceAtLeast(0.01f)),
                        color = LoadColor.copy(alpha = 0.85f)
                    )
                }
                // Once for the run of arrows, not once per arrow: five copies of one number is five numbers to a
                // reader, and the value belongs to the load rather than to any one arrow.
                val mid = a + dir * (len * 0.5f)
                drawLoadLabel(
                    text = context.getString(R.string.frame_udl_format, load.value) + " · " + load.loadCase,
                    anchor = mid + normal * 40f,
                    textMeasurer = textMeasurer
                )
            }
        }
    }
}

private fun DrawScope.drawArrowHead(tip: Offset, direction: Offset, color: Color) {
    val size = 7f
    val d = direction / (direction.getDistance().coerceAtLeast(0.001f))
    val normal = Offset(-d.y, d.x)
    val p1 = tip - d * size + normal * (size * 0.5f)
    val p2 = tip - d * size - normal * (size * 0.5f)
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        close()
    }
    drawPath(path, color = color)
}

/** The value a member carries in the active mode: the extreme of its own computed diagram. */
private fun memberExtreme(diagram: MemberDiagram, mode: FrameDiagramMode): Pair<Double, Float>? {
    val points = when (mode) {
        FrameDiagramMode.Moment -> diagram.momentDiagram
        FrameDiagramMode.Shear -> diagram.shearDiagram
        FrameDiagramMode.Axial -> diagram.axialDiagram
        FrameDiagramMode.Deflection -> emptyList()
    }
    if (points.isEmpty()) return null
    var bestValue = 0.0
    var bestX = 0.0
    for (p in points) {
        if (abs(p.value) > abs(bestValue)) {
            bestValue = p.value
            bestX = p.x
        }
    }
    if (abs(bestValue) < 1e-6) return null
    val length = points.last().x.coerceAtLeast(1e-9)
    return bestValue to (bestX / length).toFloat().coerceIn(0f, 1f)
}

private fun DrawScope.drawMemberDiagrams(
    vp: ModelerViewport,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    diagrams: List<MemberDiagram>,
    mode: FrameDiagramMode,
    textMeasurer: TextMeasurer,
    showEveryMember: Boolean,
    selectedMemberId: Int?
) {
    if (diagrams.isEmpty()) return
    val color = when (mode) {
        FrameDiagramMode.Moment -> DiagramMoment
        FrameDiagramMode.Shear -> DiagramShear
        FrameDiagramMode.Axial -> DiagramAxial
        FrameDiagramMode.Deflection -> DiagramDeflection
    }
    val geometry = frameGeometryOf(nodes)

    // One scale for every member in the view, so the shapes are comparable and the numbers are not decoration.
    var globalMax = 0.0
    for (diagram in diagrams) {
        val extreme = memberExtreme(diagram, mode) ?: continue
        if (abs(extreme.first) > globalMax) globalMax = abs(extreme.first)
    }
    if (globalMax < 1e-6) return
    val amplitudePx = 34f
    val scalePx = amplitudePx / globalMax.toFloat()

    // Per storey maximum, so a 1:1 drawing still says where the governing value is.
    val storeyMax = HashMap<Int, Triple<Int, Double, Float>>()
    for (member in members) {
        val diagram = diagrams.firstOrNull { it.memberId == member.id } ?: continue
        val extreme = memberExtreme(diagram, mode) ?: continue
        val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
        val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
        val storey = storeyIndex(min(ni.y, nj.y), geometry.levels)
        val current = storeyMax[storey]
        if (current == null || abs(extreme.first) > abs(current.second)) {
            storeyMax[storey] = Triple(member.id, extreme.first, extreme.second)
        }
    }

    val drawnPills = ArrayList<Rect>()

    for (member in members) {
        val diagram = diagrams.firstOrNull { it.memberId == member.id } ?: continue
        val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
        val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
        val a = vp.worldToScreen(ni.x, ni.y)
        val b = vp.worldToScreen(nj.x, nj.y)
        val lengthPx = (b - a).getDistance()
        if (lengthPx < 12f) continue
        val dir = (b - a) / lengthPx
        val normal = Offset(-dir.y, dir.x)

        val points = when (mode) {
            FrameDiagramMode.Moment -> diagram.momentDiagram
            FrameDiagramMode.Shear -> diagram.shearDiagram
            FrameDiagramMode.Axial -> diagram.axialDiagram
            FrameDiagramMode.Deflection -> emptyList()
        }
        if (points.size < 2) continue

        val memberLength = member.getLength(nodes)
        val path = Path()
        val outline = Path()
        var first = true
        for (p in points) {
            val t = if (memberLength > 0) (p.x / memberLength).toFloat() else 0f
            val offset = (p.value * scalePx).toFloat()
            val point = a + dir * (lengthPx * t.coerceIn(0f, 1f)) + normal * offset
            if (first) {
                path.moveTo(a.x, a.y)
                path.lineTo(point.x, point.y)
                outline.moveTo(point.x, point.y)
                first = false
            } else {
                path.lineTo(point.x, point.y)
                outline.lineTo(point.x, point.y)
            }
        }
        path.lineTo(b.x, b.y)
        path.close()
        drawPath(path = path, color = color.copy(alpha = 0.22f))
        drawPath(path = outline, color = color, style = Stroke(width = 2f))

        // Values: every member once the user has zoomed in, and the storey maximum until then.
        val extreme = memberExtreme(diagram, mode) ?: continue
        val isStoreyMax = storeyMax.values.any { it.first == member.id }
        val wanted = showEveryMember || isStoreyMax || member.id == selectedMemberId
        if (!wanted) continue
        if (lengthPx < 64f && !isStoreyMax) continue

        val t = extreme.second
        val offset = (extreme.first * scalePx).toFloat()
        val anchor = a + dir * (lengthPx * t.coerceIn(0.12f, 0.88f)) + normal * offset
        val text = formatValue(extreme.first)
        val background = if (isStoreyMax && !showEveryMember) MaxCallout else LabelPill
        val foreground = if (isStoreyMax && !showEveryMember) FrameCanvasColors.onAmber else FrameCanvasColors.onDark
        val layout = textMeasurer.measure(
            text = text,
            style = TextStyle(color = foreground, fontSize = FrameCanvasType.label, fontWeight = FontWeight.Bold)
        )
        val w = layout.size.width + 12f
        val h = layout.size.height + 6f
        val rect = Rect(
            offset = Offset(anchor.x - w / 2f, anchor.y - h / 2f),
            size = Size(w, h)
        )
        if (drawnPills.any { it.overlaps(rect.inflate(2f)) }) continue
        drawnPills.add(rect)
        drawRoundRect(
            color = background,
            topLeft = rect.topLeft,
            size = rect.size,
            cornerRadius = CornerRadius(h / 2f, h / 2f)
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(rect.left + 6f, rect.top + 3f)
        )
    }
}

private fun formatValue(value: Double): String {
    val magnitude = abs(value)
    return if (magnitude >= 1000.0) String.format(java.util.Locale.ROOT, "%.0f", value)
    else String.format(java.util.Locale.ROOT, "%.1f", value)
}

private fun DrawScope.drawDeformedShape(
    vp: ModelerViewport,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    result: FrameAnalysisResult?,
    geometry: FrameGeometry
) {
    if (result == null) return
    val displacements = result.nodeResults
    if (displacements.isEmpty()) return
    val maxDisp = displacements.maxOfOrNull { max(abs(it.dx), abs(it.dy)) } ?: 0.0
    if (maxDisp < 1e-9) return
    // The shape is amplified to a fixed fraction of the drawing, and the factor is printed by the page so the reader
    // knows the shape is magnified rather than to scale.
    val targetPx = geometry.heightM.toFloat() * vp.scale * 0.08f
    val factor = targetPx / maxDisp.toFloat()

    fun displaced(node: FrameNode): Offset {
        val r = displacements.firstOrNull { it.nodeId == node.id }
        val dx = r?.dx ?: 0.0
        val dy = r?.dy ?: 0.0
        return vp.worldToScreen(node.x + dx * factor, node.y + dy * factor)
    }

    for (member in members) {
        val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
        val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
        drawLine(
            color = DiagramDeflection.copy(alpha = 0.45f),
            start = vp.worldToScreen(ni.x, ni.y),
            end = vp.worldToScreen(nj.x, nj.y),
            strokeWidth = 1.2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
        )
        drawLine(
            color = DiagramDeflection,
            start = displaced(ni),
            end = displaced(nj),
            strokeWidth = 3.2f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawCentredHint(textMeasurer: TextMeasurer, text: String, y: Float) {
    val layout = textMeasurer.measure(
        text = text,
        style = TextStyle(color = HintText, fontSize = FrameCanvasType.value)
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset((size.width - layout.size.width) / 2f, y - layout.size.height / 2f)
    )
}

private fun DrawScope.drawPill(
    textMeasurer: TextMeasurer,
    text: String,
    center: Offset,
    background: Color,
    foreground: Color,
    fontSize: TextUnit
) {
    val layout = textMeasurer.measure(
        text = text,
        style = TextStyle(color = foreground, fontSize = fontSize, fontWeight = FontWeight.Bold)
    )
    val w = layout.size.width + 14f
    val h = layout.size.height + 8f
    val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
    drawRoundRect(
        color = background,
        topLeft = topLeft,
        size = Size(w, h),
        cornerRadius = CornerRadius(h / 2f, h / 2f)
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(topLeft.x + 7f, topLeft.y + 4f)
    )
}

private fun Rect.inflate(amount: Float): Rect =
    Rect(left - amount, top - amount, right + amount, bottom + amount)
