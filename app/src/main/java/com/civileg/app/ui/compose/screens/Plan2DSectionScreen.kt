package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.calculations.beam.BeamNoteArabic
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.domain.plan2d.Plan2DSection
import com.civileg.app.domain.plan2d.PlanElementReport
import com.civileg.app.domain.plan2d.SectionSettings
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** The drawing's test tag: the page artifact case taps inside it, so the box has to be nameable by the harness. */
private const val SECTION_CANVAS_TAG = "plan2d_section_canvas"

/** The card's test tag: the case reads it to prove a tapped member shows its design, its verdict and its cost. */
private const val SECTION_CARD_TAG = "plan2d_section_card"

/**
 * The cross-section on the building's facade.
 *
 * It draws what the plan already holds and what the engine already designed: columns down the facade line, the beam
 * and slab of every floor, and the footings below them, each with the bars its own design result produced. A tap on
 * any element or any bar opens the card for that member: its dimensions, its reinforcement, its verdict and its cost
 * priced from the rates typed on the plan.
 *
 * Nothing on this page is designed here. The page assembles [Plan2DSection] and prints it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Plan2DSectionScreen(
    projectId: Long,
    onNavigateBack: () -> Unit = {},
    viewModel: Plan2DSectionViewModel = hiltViewModel()
) {
    LaunchedEffect(projectId) { viewModel.load(projectId) }
    val drawing by viewModel.drawing.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val loadError by viewModel.loadError.collectAsState()

    var selectedMemberId by remember { mutableStateOf<String?>(null) }
    var selectedBar by remember { mutableStateOf<Pair<String, Plan2DSection.BarGroup>?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }

    val section = drawing
    val selected = section?.members?.firstOrNull { it.id == selectedMemberId }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.plan2d_section_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            }
        )
    }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // The app draws its own bar over the bottom of the screen, and a card that ends under it is a card the
                // reader has to guess the last line of. The inset is added here so the page can always be scrolled clear.
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.plan2d_section_disclaimer), style = MaterialTheme.typography.bodySmall)

            loadError?.let {
                Text(
                    stringResource(R.string.plan2d_load_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (section == null) return@Column

            if (section.gaps.isNotEmpty()) {
                for (gap in section.gaps) {
                    Text(gapText(gap), style = MaterialTheme.typography.bodyMedium)
                }
                return@Column
            }

            if (section.storeyHeightFromSettings) {
                Text(
                    stringResource(
                        R.string.plan2d_section_standard_storey,
                        format(settings.storeyHeightMm / 1000.0, 2)
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text(stringResource(R.string.plan2d_section_hint), style = MaterialTheme.typography.bodySmall)

            SectionCanvas(
                drawing = section,
                selectedMemberId = selectedMemberId,
                selectedBar = selectedBar,
                onPick = { memberId, barGroup ->
                    selectedMemberId = memberId
                    selectedBar = if (memberId == null) null else barGroup?.let { memberId to it }
                }
            )

            if (section.missingFootingMarks.isNotEmpty()) {
                // A column with no footing under it has nothing drawn at the foundation level. The page says which
                // column it is and what to do, instead of drawing a footing nobody designed.
                Text(
                    stringResource(R.string.plan2d_section_no_footing, section.missingFootingMarks.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            LevelsRow(section)

            selected?.let { MemberCard(it) }

            AdvancedSettingsCard(
                open = settingsOpen,
                settings = settings,
                onToggle = { settingsOpen = !settingsOpen },
                onChange = { viewModel.updateSettings(it) },
                onReset = { viewModel.resetSettings() }
            )
        }
    }
}

/** The reason a whole section could not be cut, in the words the page prints for it. */
@Composable
private fun gapText(gap: Plan2DSection.Gap): String = when (gap) {
    Plan2DSection.Gap.NO_GRID -> stringResource(R.string.plan2d_section_no_grid)
    Plan2DSection.Gap.NO_COLUMN_ON_LINE -> stringResource(R.string.plan2d_section_no_columns)
    Plan2DSection.Gap.NO_STOREY_DEPTH -> stringResource(R.string.plan2d_section_gap_no_storey_depth)
    Plan2DSection.Gap.NO_MATERIALS -> stringResource(R.string.plan2d_section_gap_no_materials)
    Plan2DSection.Gap.ENGINE_REFUSED -> stringResource(R.string.plan2d_section_not_designable)
    Plan2DSection.Gap.NOT_PRICED -> stringResource(R.string.plan2d_section_not_designable)
}

@Composable
private fun LevelsRow(drawing: Plan2DSection.Drawing) {
    if (drawing.levels.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.plan2d_section_levels), style = MaterialTheme.typography.titleSmall)
        for (level in drawing.levels) {
            Text(numeric("${level.label} m"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * The drawing.
 *
 * Model millimetres become pixels with one scale for both axes, so a member's proportions are the design's and not a
 * fit of the screen. A tap is turned back into model millimetres and matched against the bars first, then the
 * members: a bar lies inside its member, and a tap on a bar has to say which bars it was.
 */
@Composable
private fun SectionCanvas(
    drawing: Plan2DSection.Drawing,
    selectedMemberId: String?,
    selectedBar: Pair<String, Plan2DSection.BarGroup>?,
    onPick: (String?, Plan2DSection.BarGroup?) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val outline = MaterialTheme.colorScheme.outline
    val memberFill = MaterialTheme.colorScheme.surfaceVariant
    val selectedFill = MaterialTheme.colorScheme.primaryContainer
    val barColor = MaterialTheme.colorScheme.error
    val selectedBarColor = MaterialTheme.colorScheme.primary
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    // Labels on the drawing read the theme's own type scale: a font size typed into a canvas is the kind of literal
    // the contrast ratchet counts, and it does not follow the app when the scale changes.
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = labelColor)
    val groundColor = MaterialTheme.colorScheme.onSurface
    // A selected member's fill is the container colour, so its mark has to be the colour that reads on it: printed in
    // the muted label colour it vanished into the fill, and a card that says which member is selected while hiding
    // its name is worse than no highlight.
    val selectedMarkColor = MaterialTheme.colorScheme.onPrimaryContainer
    // The colour the plan flags with, so a flagged member reads the same on both pages.
    val riskColor = MaterialTheme.colorScheme.error

    // The box takes the section's own proportions: a facade one storey tall is wide and low, and drawn inside a tall
    // fixed box it sits as a small band in the middle of empty space. The floor keeps a drawing of a tall building
    // readable, and the ceiling stops a single-storey section from shrinking the bars to nothing.
    val spanX = (drawing.maxXMm - drawing.minXMm).coerceAtLeast(1.0)
    val spanY = (drawing.maxYMm - drawing.minYMm).coerceAtLeast(1.0)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Held in a local: inside the Box below the width belongs to that box's own scope, and the outer one is not
        // reachable there. This is what broke the instrumentation compile on the diagnostic run of this branch.
        val boxWidth = maxWidth
        val boxHeight = maxOf(240.dp, minOf(520.dp, boxWidth / (spanX / spanY).toFloat()))
        Box(
            Modifier
                .fillMaxWidth()
                .height(boxHeight)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                .testTag(SECTION_CANVAS_TAG)
        ) {
        val density = LocalDensity.current
        val widthPx = with(density) { boxWidth.toPx() }
        val heightPx = with(density) { boxHeight.toPx() }
        // A gutter on the left holds the level labels, so they never sit on the drawing or on a member's mark.
        val leftPx = with(density) { 52.dp.toPx() }
        val padPx = with(density) { 14.dp.toPx() }
        val scale = min(
            (widthPx - leftPx - padPx) / spanX.toFloat(),
            (heightPx - 2 * padPx) / spanY.toFloat()
        )
        val barTolerancePx = with(density) { 10.dp.toPx() }

        fun px(xMm: Double, yMm: Double): Offset = Offset(
            leftPx + ((xMm - drawing.minXMm) * scale).toFloat(),
            heightPx - padPx - ((yMm - drawing.minYMm) * scale).toFloat()
        )

        fun modelX(offset: Offset): Double = drawing.minXMm + (offset.x - leftPx) / scale
        fun modelY(offset: Offset): Double = drawing.minYMm + (heightPx - padPx - offset.y) / scale

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(drawing, selectedMemberId) {
                    detectTapGestures { tap ->
                        val xMm = modelX(tap)
                        val yMm = modelY(tap)
                        val toleranceMm = (barTolerancePx / scale).toDouble()
                        // Bars first: a bar sits inside its member, so a member hit would swallow every bar tap.
                        for (member in drawing.members) {
                            for (bar in member.facts.bars) {
                                if (distanceToSegment(xMm, yMm, bar.x0Mm, bar.y0Mm, bar.x1Mm, bar.y1Mm) <= toleranceMm) {
                                    onPick(member.id, bar.group)
                                    return@detectTapGestures
                                }
                            }
                        }
                        val hit = drawing.members.firstOrNull { it.rect.contains(xMm, yMm, toleranceMm) }
                        onPick(hit?.id, null)
                    }
                }
        ) {
            // Ground: the line the building stands on, drawn across the whole section.
            val groundLeft = px(drawing.minXMm, 0.0)
            val groundRight = px(drawing.maxXMm, 0.0)
            drawLine(groundColor, groundLeft, groundRight, strokeWidth = 2f)

            // Levels, so a member can be read against the floor it belongs to. Ground already has its own solid
            // line above; drawing the faint level line over it would put two lines at one level.
            for (level in drawing.levels) {
                val left = px(drawing.minXMm, level.yMm)
                val right = px(drawing.maxXMm, level.yMm)
                if (level.yMm != 0.0) drawLine(labelColor.copy(alpha = 0.35f), left, right, strokeWidth = 1f)
                drawText(
                    textMeasurer = measurer,
                    text = numeric("${level.label} m"),
                    topLeft = Offset(2f, left.y - 14f),
                    style = labelStyle
                )
            }

            for (member in drawing.members) {
                val topLeft = px(member.rect.x0Mm, member.rect.y1Mm)
                val bottomRight = px(member.rect.x1Mm, member.rect.y0Mm)
                val size = androidx.compose.ui.geometry.Size(
                    (bottomRight.x - topLeft.x).coerceAtLeast(1f),
                    (bottomRight.y - topLeft.y).coerceAtLeast(1f)
                )
                val isSelected = member.id == selectedMemberId
                drawRect(
                    color = if (isSelected) selectedFill else memberFill,
                    topLeft = topLeft,
                    size = size
                )
                drawRect(
                    color = outline,
                    topLeft = topLeft,
                    size = size,
                    style = Stroke(width = if (isSelected) 2.5f else 1.2f)
                )
                if (member.facts.risks.isNotEmpty()) {
                    // The plan's flag, drawn the way the plan draws it: the member's own box outlined, two pixels
                    // outside it, in the error colour. An outline is the member's size and scales with it; a dot does
                    // not, and two dots a few pixels apart read as one mark.
                    drawRect(
                        color = riskColor,
                        topLeft = Offset(topLeft.x - 2f, topLeft.y - 2f),
                        size = androidx.compose.ui.geometry.Size(size.width + 4f, size.height + 4f),
                        style = Stroke(width = 2f)
                    )
                }
            }

            for (member in drawing.members) {
                for (bar in member.facts.bars) {
                    val isBarSelected = selectedBar != null && selectedBar.first == member.id && selectedBar.second == bar.group
                    drawLine(
                        color = if (isBarSelected) selectedBarColor else barColor,
                        start = px(bar.x0Mm, bar.y0Mm),
                        end = px(bar.x1Mm, bar.y1Mm),
                        strokeWidth = if (isBarSelected) 4f else max(1.5f, (bar.diameterMm / 8.0).toFloat())
                    )
                }
            }

            // Marks, so the card and the drawing name the same member. Each kind is placed where its own outline
            // leaves room: a column's top corner is the slab's, so its mark sits low on the column above its footing,
            // and the beam's sits low inside the beam. Printed all at the top corner, C1 and S1 landed on each other
            // and read as one word.
            for (member in drawing.members) {
                val (at, dy) = when (member.kind) {
                    Plan2DSection.Kind.COLUMN -> px(member.rect.x0Mm, member.rect.y0Mm) to -14f
                    Plan2DSection.Kind.BEAM -> px(member.rect.x0Mm, member.rect.y0Mm) to -14f
                    Plan2DSection.Kind.FOOTING -> px(member.rect.x0Mm, member.rect.y1Mm) to 2f
                    Plan2DSection.Kind.SLAB -> px(member.rect.x0Mm, member.rect.y1Mm) to -12f
                }
                drawText(
                    textMeasurer = measurer,
                    text = member.mark,
                    topLeft = Offset(at.x + 2f, at.y + dy),
                    style = if (member.id == selectedMemberId) labelStyle.copy(color = selectedMarkColor) else labelStyle
                )
                // The ratio the card prints for this member, beside its mark: above it for a column, a beam and a
                // slab, and below it inside the footing's top edge. Both labels are measured rather than nudged by a
                // constant, and the ratio is drawn only when the member's own box holds the two of them.
                member.facts.ratioText?.let { ratio ->
                    val markHeight = measurer.measure(AnnotatedString(member.mark), labelStyle).size.height.toFloat()
                    val ratioSize = measurer.measure(AnnotatedString(ratio), labelStyle).size
                    val fits = Plan2DSection.labelsFit(
                        boxWidthPx = (member.rect.widthMm * scale).toFloat(),
                        boxHeightPx = (member.rect.heightMm * scale).toFloat(),
                        markHeightPx = markHeight,
                        ratioWidthPx = ratioSize.width.toFloat(),
                        ratioHeightPx = ratioSize.height.toFloat()
                    )
                    if (fits) {
                        val top = if (member.kind == Plan2DSection.Kind.FOOTING) {
                            at.y + dy + markHeight
                        } else {
                            at.y + dy - ratioSize.height
                        }
                        drawText(
                            textMeasurer = measurer,
                            text = ratio,
                            topLeft = Offset(at.x + 2f, top),
                            style = labelStyle.copy(
                                color = if (member.facts.risks.contains(PlanElementReport.Risk.LOW_SAFETY)) {
                                    riskColor
                                } else {
                                    labelColor
                                }
                            )
                        )
                    }
                }
            }
        }
        }
    }
}

/** Distance from a point to a line segment, in model millimetres. */
private fun distanceToSegment(
    xMm: Double,
    yMm: Double,
    x0Mm: Double,
    y0Mm: Double,
    x1Mm: Double,
    y1Mm: Double
): Double {
    val dx = x1Mm - x0Mm
    val dy = y1Mm - y0Mm
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared <= 0.0) return hypot(xMm - x0Mm, yMm - y0Mm)
    var t = ((xMm - x0Mm) * dx + (yMm - y0Mm) * dy) / lengthSquared
    t = t.coerceIn(0.0, 1.0)
    return hypot(xMm - (x0Mm + t * dx), yMm - (y0Mm + t * dy))
}

private fun hypot(a: Double, b: Double): Double = kotlin.math.sqrt(a * a + b * b)

/** A flag's name in the reader's language, the same words the plan's table prints. */
private fun riskLabel(risk: PlanElementReport.Risk): Int = when (risk) {
    PlanElementReport.Risk.LOW_SAFETY -> R.string.plan_risk_low_safety
    PlanElementReport.Risk.HIGH_STEEL -> R.string.plan_risk_high_steel
    PlanElementReport.Risk.HIGH_LOAD -> R.string.plan_risk_high_load
}

/** One member's card: what it is, how big, what bars it carries, whether its design passed, and what it costs. */
@Composable
private fun MemberCard(member: Plan2DSection.Member) {
    val facts = member.facts
    Card(
        Modifier.fillMaxWidth().testTag(SECTION_CARD_TAG),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.plan2d_section_card_title, member.mark, kindLabel(member.kind)),
                style = MaterialTheme.typography.titleMedium
            )
            member.storeyId?.let {
                Text(stringResource(R.string.plan2d_section_storey, it.toString()), style = MaterialTheme.typography.bodySmall)
            }
            facts.widthMm?.let { w ->
                facts.depthMm?.let { d ->
                    Text(stringResource(R.string.plan2d_section_size, format(w, 0), format(d, 0)), style = MaterialTheme.typography.bodyMedium)
                }
            }
            facts.lengthMm?.let {
                Text(stringResource(R.string.plan2d_section_length, format(it, 0)), style = MaterialTheme.typography.bodyMedium)
            }
            facts.thicknessMm?.let {
                Text(stringResource(R.string.plan2d_section_thickness, format(it, 0)), style = MaterialTheme.typography.bodyMedium)
            }
            facts.requiredThicknessMm?.let {
                Text(stringResource(R.string.plan2d_section_required_thickness, format(it, 0)), style = MaterialTheme.typography.bodyMedium)
            }
            facts.spanMm?.let {
                Text(stringResource(R.string.plan2d_section_span, format(it, 0)), style = MaterialTheme.typography.bodyMedium)
            }
            facts.heightMm?.let {
                Text(stringResource(R.string.plan2d_section_height, format(it, 0)), style = MaterialTheme.typography.bodyMedium)
            }
            if (facts.deadLoad != null && facts.liveLoad != null) {
                Text(
                    if (facts.loadIsPerMetre) {
                        stringResource(R.string.plan2d_section_loads_beam, format(facts.deadLoad, 2), format(facts.liveLoad, 2))
                    } else {
                        stringResource(R.string.plan2d_section_loads_slab, format(facts.deadLoad, 2), format(facts.liveLoad, 2))
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }

            HorizontalDivider()
            Text(stringResource(R.string.plan2d_section_bars), style = MaterialTheme.typography.titleSmall)
            if (facts.bars.isEmpty()) {
                Text(stringResource(R.string.plan2d_section_no_bars), style = MaterialTheme.typography.bodySmall)
            } else {
                for (bar in facts.bars.distinctBy { it.group }) {
                    // One sentence for the whole line rather than a count glued to a label with a Latin comma: in
                    // Arabic the comma splits the run and the group name lands on the wrong side of the numbers.
                    Text(
                        stringResource(
                            R.string.plan2d_section_bar_line,
                            bar.count.toString(),
                            bar.diameterMm.toString(),
                            barGroupLabel(bar.group)
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            HorizontalDivider()
            Text(stringResource(R.string.plan2d_section_safety), style = MaterialTheme.typography.titleSmall)
            // The number behind the verdict, in the format the plan prints it in. A member with no ratio has none to
            // print, and says nothing rather than printing a zero the design never reported.
            facts.ratioText?.let {
                Text(stringResource(R.string.plan_member_ratio, it), style = MaterialTheme.typography.bodyMedium)
            }
            if (facts.risks.isNotEmpty()) {
                // The sentence the plan uses for its outline, so a flagged member here says what the frame around it
                // means instead of leaving the reader to guess at a colour.
                val riskNames = facts.risks.map { stringResource(riskLabel(it)) }
                Text(
                    stringResource(R.string.plan2d_risk_note, riskNames.joinToString(" \u00B7 ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            when (val verdict = facts.verdict) {
                is Plan2DSection.Verdict.Safe ->
                    Text(stringResource(R.string.plan2d_section_safe), style = MaterialTheme.typography.bodyMedium)
                is Plan2DSection.Verdict.NotSafe -> {
                    Text(
                        stringResource(R.string.plan2d_section_not_safe),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    // The checks the engine returned that did not pass, named, with the numbers it compared. A verdict
                    // that says only "not safe" leaves him nothing to act on.
                    for (check in verdict.failing) {
                        Text(
                            failingCheckText(member.kind, check),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                is Plan2DSection.Verdict.NotDesigned -> {
                    Text(stringResource(R.string.plan2d_section_not_designed), style = MaterialTheme.typography.bodyMedium)
                    Text(notDesignedText(verdict), style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()
            CostRows(facts.cost)
        }
    }
}

@Composable
private fun CostRows(cost: Plan2DSection.Cost) {
    Text(stringResource(R.string.plan2d_cost_title), style = MaterialTheme.typography.titleSmall)
    val amount = cost.amount
    if (amount == null) {
        val missingLabels = ArrayList<String>()
        for (rate in cost.missingRates) missingLabels.add(rateLabel(rate))
        val missing = missingLabels.joinToString(", ")
        Text(
            stringResource(R.string.plan2d_section_gap_not_priced, missing),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
        return
    }
    Text(
        stringResource(
            R.string.plan2d_section_cost_line,
            format(cost.concreteM3, 3),
            format(cost.formworkM2, 2),
            format(cost.steelKg, 1)
        ),
        style = MaterialTheme.typography.bodySmall
    )
    Text(
        stringResource(R.string.plan2d_cost_total, format(amount, 2), "EGP"),
        style = MaterialTheme.typography.titleMedium
    )
}

@Composable
private fun AdvancedSettingsCard(
    open: Boolean,
    settings: SectionSettings,
    onToggle: () -> Unit,
    onChange: (SectionSettings) -> Unit,
    onReset: () -> Unit
) {
    // Every field keeps what he typed. A reset bumps the generation, which reseeds them from the standards.
    var generation by remember { mutableStateOf(0) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = onToggle) {
                Text(stringResource(R.string.plan2d_section_settings_title))
            }
            if (!open) return@Column
            Text(stringResource(R.string.plan2d_section_settings_hint), style = MaterialTheme.typography.bodySmall)
            SettingField(
                label = stringResource(R.string.plan2d_section_setting_storey),
                initial = format(settings.storeyHeightMm / 1000.0, 2),
                generation = generation,
                onValue = { text -> positive(text)?.let { metres -> onChange(settings.copy(storeyHeightMm = metres * 1000.0)) } }
            )
            SettingField(
                label = stringResource(R.string.plan2d_section_setting_foundation),
                initial = format(settings.foundationDepthMm / 1000.0, 2),
                generation = generation,
                onValue = { text -> positive(text)?.let { metres -> onChange(settings.copy(foundationDepthMm = metres * 1000.0)) } }
            )
            SettingField(
                label = stringResource(R.string.plan2d_section_setting_slab_dead),
                initial = settings.slabDeadLoadKnm2?.let { format(it, 2) } ?: "",
                generation = generation,
                onValue = { text -> onChange(settings.copy(slabDeadLoadKnm2 = positive(text))) }
            )
            SettingField(
                label = stringResource(R.string.plan2d_section_setting_slab_live),
                initial = settings.slabLiveLoadKnm2?.let { format(it, 2) } ?: "",
                generation = generation,
                onValue = { text -> onChange(settings.copy(slabLiveLoadKnm2 = positive(text))) }
            )
            SettingField(
                label = stringResource(R.string.plan2d_section_setting_beam_dead),
                initial = settings.beamDeadLoadKnm?.let { format(it, 2) } ?: "",
                generation = generation,
                onValue = { text -> onChange(settings.copy(beamDeadLoadKnm = positive(text))) }
            )
            SettingField(
                label = stringResource(R.string.plan2d_section_setting_beam_live),
                initial = settings.beamLiveLoadKnm?.let { format(it, 2) } ?: "",
                generation = generation,
                onValue = { text -> onChange(settings.copy(beamLiveLoadKnm = positive(text))) }
            )
            TextButton(onClick = { generation++; onReset() }) {
                Text(stringResource(R.string.plan2d_section_setting_reset))
            }
        }
    }
}

@Composable
private fun SettingField(label: String, initial: String, generation: Int, onValue: (String) -> Unit) {
    var text by remember(generation) { mutableStateOf(initial) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; onValue(it) },
        label = { Text(label, style = MaterialTheme.typography.bodySmall) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

/** A positive number from what he typed, or null: a cleared field is an absent input, never a zero. */
private fun positive(text: String): Double? {
    val v = text.trim().toDoubleOrNull() ?: return null
    return if (v > 0.0) v else null
}

private fun format(value: Double, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", value)

/**
 * A number and its unit, kept as one run.
 *
 * Arabic is read right to left, so a bare "+3.00 m" reaches the reader as "m 3.00+": the sign has no direction of its
 * own and takes the paragraph's, and the unit jumps to the far side of the number. A first-strong isolate around the
 * pair keeps the number, its sign and its unit in the order they were written. The plan's chips isolate the same way.
 */
private fun numeric(value: String): String = "\u2066" + value + "\u2069"

/**
 * One failing check as the card prints it: the engine's own name for the check, then the value it compared against
 * its limit. The name is translated only where the app already translates it, and the numbers are isolated so a Latin
 * pair inside an Arabic sentence keeps the order it was written in.
 */
@Composable
private fun failingCheckText(kind: Plan2DSection.Kind, check: Plan2DSection.FailingCheck): String {
    // The engine's own check names are translated where the app already translates them; the three names this page
    // adds for the answers that are not rows of the result's check list are the page's own, so they are resources.
    val name = when (check.name) {
        "Crack width" -> stringResource(R.string.plan2d_section_check_crack_width)
        "Deflection" -> stringResource(R.string.plan2d_section_check_deflection)
        "Code acceptance" -> stringResource(R.string.plan2d_section_check_code_acceptance)
        else -> if (kind == Plan2DSection.Kind.BEAM) BeamNoteArabic.checkName(check.name) else check.name
    }
    val value = check.value
    val limit = check.limit
    val numbers = when {
        value != null && limit != null -> numeric("${format(value, 2)} / ${format(limit, 2)} ${check.unit}".trim())
        value != null -> numeric("${format(value, 2)} ${check.unit}".trim())
        else -> ""
    }
    // A check that produced no number still needs a reason: a name alone is the same blank verdict in a smaller font.
    // The engine's own reason is used where it has one, and the acceptance flag comes back as a bare boolean, so that
    // row carries the app's own sentence for the state.
    val note = when {
        check.noteEn != null || check.noteAr != null ->
            if (LocaleHelper.isArabic()) check.noteAr ?: check.noteEn else check.noteEn ?: check.noteAr
        check.name == "Code acceptance" -> stringResource(R.string.beam_result_not_acceptance)
        else -> null
    }
    return when {
        numbers.isNotEmpty() -> name + "  " + numbers
        note != null -> name + ": " + note
        else -> name
    }
}

@Composable
private fun kindLabel(kind: Plan2DSection.Kind): String = when (kind) {
    Plan2DSection.Kind.COLUMN -> stringResource(R.string.plan2d_section_kind_column)
    Plan2DSection.Kind.BEAM -> stringResource(R.string.plan2d_section_kind_beam)
    Plan2DSection.Kind.SLAB -> stringResource(R.string.plan2d_section_kind_slab)
    Plan2DSection.Kind.FOOTING -> stringResource(R.string.plan2d_section_kind_footing)
}

@Composable
private fun barGroupLabel(group: Plan2DSection.BarGroup): String = when (group) {
    Plan2DSection.BarGroup.COLUMN_MAIN -> stringResource(R.string.plan2d_section_bar_column_main)
    Plan2DSection.BarGroup.COLUMN_TIE -> stringResource(R.string.plan2d_section_bar_column_tie)
    Plan2DSection.BarGroup.BEAM_TOP -> stringResource(R.string.plan2d_section_bar_beam_top)
    Plan2DSection.BarGroup.BEAM_BOTTOM -> stringResource(R.string.plan2d_section_bar_beam_bottom)
    Plan2DSection.BarGroup.BEAM_STIRRUP -> stringResource(R.string.plan2d_section_bar_beam_stirrup)
    Plan2DSection.BarGroup.SLAB_MAIN -> stringResource(R.string.plan2d_section_bar_slab_main)
    Plan2DSection.BarGroup.SLAB_SECONDARY -> stringResource(R.string.plan2d_section_bar_slab_secondary)
    Plan2DSection.BarGroup.SLAB_TOP -> stringResource(R.string.plan2d_section_bar_slab_top)
    Plan2DSection.BarGroup.FOOTING_BOTTOM -> stringResource(R.string.plan2d_section_bar_footing_bottom)
}

@Composable
private fun rateLabel(kind: Plan2DSection.RateKind): String = when (kind) {
    Plan2DSection.RateKind.CONCRETE -> stringResource(R.string.plan2d_price_concrete)
    Plan2DSection.RateKind.STEEL -> stringResource(R.string.plan2d_price_steel)
    Plan2DSection.RateKind.FORMWORK -> stringResource(R.string.plan2d_price_formwork)
}

@Composable
private fun notDesignedText(verdict: Plan2DSection.Verdict.NotDesigned): String = when (verdict.gap) {
    Plan2DSection.Gap.NO_STOREY_DEPTH -> stringResource(R.string.plan2d_section_gap_no_storey_depth)
    Plan2DSection.Gap.NO_MATERIALS -> stringResource(R.string.plan2d_section_gap_no_materials)
    Plan2DSection.Gap.ENGINE_REFUSED -> stringResource(R.string.plan2d_section_gap_engine, verdict.engineMessage ?: "")
    Plan2DSection.Gap.NO_COLUMN_ON_LINE -> stringResource(R.string.plan2d_section_gap_no_column)
    Plan2DSection.Gap.NOT_PRICED -> stringResource(R.string.plan2d_section_not_designable)
    Plan2DSection.Gap.NO_GRID -> stringResource(R.string.plan2d_section_no_grid)
}
