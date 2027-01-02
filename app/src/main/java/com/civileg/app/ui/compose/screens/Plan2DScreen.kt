package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import com.civileg.app.R
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.plan2d.*
import com.civileg.app.domain.validation.BeamCodeBounds
import com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits
import com.civileg.app.domain.validation.CodeBound
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.ui.compose.validation.CompactCodeBoundedNumberField
import com.civileg.app.pricing.PriceManager
import com.civileg.app.ui.compose.components.drawings.drawNorthArrow
import com.civileg.app.ui.compose.components.normalizeNumericInput
import com.civileg.app.trial.TrialKind
import com.civileg.app.trial.TrialQuota
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ExportUtils
import java.io.File
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

/** The quantities sentence for a plan with nothing placed. The artifact case reads it by name, not by its wording. */
private const val EMPTY_TAG = "plan2d_quantities_empty"

/** The totals row. Its absence is the evidence that a plan with nothing placed prints no measured zero. */
private const val TOTAL_TAG = "plan2d_quantities_total"

/** The plan's cost. Its absence is the evidence that a plan whose rates are not all entered prints no total. */
private const val COST_TOTAL_TAG = "plan2d_cost_total"

/** Said instead of a cost total when a rate the plan needs has not been entered. */
private const val COST_UNPRICED_TAG = "plan2d_cost_unpriced"

/** The name the plan's sheet is published under, and the type it is published as. */
private const val EXPORT_FILE_NAME = "Plan_2D.dxf"
private const val DXF_MIME = "application/dxf"

/** The counter row's tag: its presence is the evidence that a plan with elements counts them. */
private const val COUNTER_TAG = "plan2d_counter"

/** The panel tabs under the drawing: loads, then results. Foundations joins them when it is built. */
private const val PANEL_TABS_TAG = "plan2d_panel_tabs"

/** The loads tab's own tag: its presence is the evidence that the plan's loads are readable in one place. */
private const val LOADS_TAG = "plan2d_loads"

/** The results tab's own tag: its presence is the evidence that every element states what its design produced. */
private const val RESULTS_TAG = "plan2d_results"

/** The foundations tab's tag: its presence is the evidence that every column states what it stands on. */
private const val FOUNDATIONS_TAG = "plan2d_foundations"

/**
 * The drawing's test tag. The page artifact case taps a grid node inside this box, so the box has to be
 * nameable by the harness: a field the harness cannot name is a field it cannot test.
 */
private const val CANVAS_TAG = "plan2d_canvas"

/**
 * Slice 0 plan screen: grid, column and footing types, tap-to-place, quantities table, DXF export.
 * Quantities only: no prices, no structural-safety statement.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Plan2DScreen(
    projectId: Long,
    onNavigateBack: () -> Unit = {},
    /** Opens the facade section of this project: the cross-section page over the same plan. */
    onOpenSection: () -> Unit = {},
    /** A tap on a placed column opens that column's page with its own type filled in. */
    onOpenColumn: (Int) -> Unit = {},
    /** A beam, raft or hordi type the plan carries opens its own page, filled from that type. */
    onOpenBeam: (String) -> Unit = {},
    onOpenRaft: (String) -> Unit = {},
    onOpenHordi: (String) -> Unit = {},
    /** A placed beam, hordi panel or raft opens its page from the drawing: the block and the page are one object. */
    onOpenBeamElement: (Int) -> Unit = {},
    onOpenRaftElement: (Int) -> Unit = {},
    onOpenHordiElement: (Int) -> Unit = {},
    viewModel: Plan2DViewModel = hiltViewModel()
) {
    // The plan belongs to one project: load that project's saved plan once per project id.
    LaunchedEffect(projectId) { viewModel.load(projectId) }
    val state by viewModel.state.collectAsState()
    val loadError by viewModel.loadError.collectAsState()
    val saveError by viewModel.saveError.collectAsState()
    val table by viewModel.table.collectAsState()
    val kind by viewModel.selectedKind.collectAsState()
    val selectedId by viewModel.selectedTypeId.collectAsState()
    val designsById by viewModel.designsById.collectAsState()
    val selectedRoomType by viewModel.selectedRoomType.collectAsState()
    // Drawing a room: taps add corners to this list and the first corner closes the polygon.
    var roomMode by remember { mutableStateOf(false) }
    var corners by remember { mutableStateOf(emptyList<RoomNode>()) }
    // The room a refused room was refused against: its number on the storey and its type. Null when the last room was
    // accepted. A refusal he cannot see reads as a page that did not hear him.
    var clashRoom by remember { mutableStateOf<Pair<Int, RoomType>?>(null) }
    val gridNotice by viewModel.gridNotice.collectAsState()
    // Which panel is open under the drawing. Loads is the landing tab, in his order.
    var panel by remember { mutableStateOf(PlanPanel.LOADS) }
    val context = LocalContext.current
    var exportError by remember { mutableStateOf<String?>(null) }
    // Where the last export landed, kept on the page: a toast is gone in two seconds and the path is the answer.
    var exportedTo by remember { mutableStateOf<String?>(null) }
    // A refusal printed while the plan had no grid must not sit on a page that can export now: it would read as a
    // page still refusing a drawing it is able to write.
    LaunchedEffect(state.grid.isEmpty) { if (!state.grid.isEmpty) exportError = null }
    val counterFmt = stringResource(R.string.plan2d_counter_item)
    val dxfFailed = stringResource(R.string.plan2d_dxf_failed)
    val dxfFailedFmt = stringResource(R.string.plan2d_dxf_failed_detail)
    val unknownText = stringResource(R.string.plan2d_unknown)
    val noGridReason = stringResource(R.string.plan2d_export_no_grid)
    val exportedFmt = stringResource(R.string.plan2d_export_saved)
    // Picking a type is what starts placement, so the drawing has to be where the reader is looking when they
    // pick it. The canvas is 1103 px of a 2222 px page and the chips sit above it, so without this the reader
    // selects a type and then has to find the drawing and scroll to it before the tap they were just invited
    // to make. The requester scrolls the page to the canvas when a chip is chosen, and does nothing else.
    val canvasIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.plan2d_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            }
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.plan2d_disclaimer), style = MaterialTheme.typography.bodySmall)

            loadError?.let {
                Text(
                    stringResource(R.string.plan2d_load_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // The section is cut through this plan, so it is opened from here rather than from a tile of its own: the
            // plan and the section are one project, and a page that opened the wrong project would draw another site.
            OutlinedButton(onClick = onOpenSection, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.plan2d_section_open))
            }

            saveError?.let {
                Text(
                    stringResource(R.string.plan2d_save_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            GridEditor(state.grid) { viewModel.setGrid(it) }
            // A smaller grid drops the elements on the lines it no longer has. The page says which ones: an element that
            // disappears because he retyped the bays must not vanish without a word.
            if (gridNotice.isNotEmpty()) {
                Text(
                    stringResource(R.string.plan2d_grid_removed, gridNotice.joinToString(", ")),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            StoreyEditor(
                storeys = state.storeys,
                activeId = state.activeStoreyId,
                onAdd = { h, d -> viewModel.addStorey(h, d) },
                onSelect = { viewModel.selectStorey(it) },
                onRemove = { viewModel.removeStorey(it) }
            )
            TypeEditor(
                onAddColumn = { viewModel.addColumnType(it) },
                onAddFooting = { viewModel.addFootingType(it) },
                nextColumnId = "CT${state.columnTypes.size + 1}",
                nextFootingId = "FT${state.footingTypes.size + 1}"
            )
            PageTypeEditor(
                beamTypes = state.beamTypes,
                raftTypes = state.raftTypes,
                hordiTypes = state.hordiTypes,
                nextBeamId = "BT${state.beamTypes.size + 1}",
                nextRaftId = "RT${state.raftTypes.size + 1}",
                nextHordiId = "HT${state.hordiTypes.size + 1}",
                onAddBeam = { viewModel.addBeamType(it) },
                onAddRaft = { viewModel.addRaftType(it) },
                onAddHordi = { viewModel.addHordiType(it) },
                onOpenBeam = onOpenBeam,
                onOpenRaft = onOpenRaft,
                onOpenHordi = onOpenHordi
            )

            // Type picker: tap a chip, then tap a grid node to place (tap again to remove).
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                state.columnTypes.forEach { t ->
                    FilterChip(
                        selected = kind == PlanElementKind.COLUMN && selectedId == t.id,
                        onClick = {
                            viewModel.selectType(PlanElementKind.COLUMN, t.id)
                            scope.launch { canvasIntoView.bringIntoView() }
                        },
                        label = { Text("\u2066" + stringResource(R.string.plan2d_chip_column, t.id, t.widthMm.toInt().toString(), t.depthMm.toInt().toString()) + "\u2069") }
                    )
                }
                state.footingTypes.forEach { t ->
                    FilterChip(
                        selected = kind == PlanElementKind.FOOTING && selectedId == t.id,
                        onClick = {
                            viewModel.selectType(PlanElementKind.FOOTING, t.id)
                            scope.launch { canvasIntoView.bringIntoView() }
                        },
                        label = { Text("\u2066" + stringResource(R.string.plan2d_chip_footing, t.id, t.pKn.toInt().toString()) + "\u2069") }
                    )
                }
            }

            // The three families the plan places on bays and segments, picked the way a column type is picked: the
            // chip chooses the type, and the tap on the board chooses the bay, the segment or the plot.
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                state.beamTypes.forEach { t ->
                    FilterChip(
                        selected = (kind == PlanElementKind.BEAM_X || kind == PlanElementKind.BEAM_Y) && selectedId == t.id,
                        onClick = {
                            viewModel.selectType(PlanElementKind.BEAM_X, t.id)
                            scope.launch { canvasIntoView.bringIntoView() }
                        },
                        label = { Text("\u2066" + stringResource(R.string.plan2d_chip_beam, t.id, t.widthMm.toInt().toString(), t.depthMm.toInt().toString()) + "\u2069") }
                    )
                }
                state.hordiTypes.forEach { t ->
                    FilterChip(
                        selected = kind == PlanElementKind.HORDI && selectedId == t.id,
                        onClick = {
                            viewModel.selectType(PlanElementKind.HORDI, t.id)
                            scope.launch { canvasIntoView.bringIntoView() }
                        },
                        label = { Text("\u2066" + stringResource(R.string.plan2d_chip_hordi, t.id, t.totalThicknessMm.toInt().toString()) + "\u2069") }
                    )
                }
                state.raftTypes.forEach { t ->
                    FilterChip(
                        selected = kind == PlanElementKind.RAFT && selectedId == t.id,
                        onClick = {
                            viewModel.selectType(PlanElementKind.RAFT, t.id)
                            scope.launch { canvasIntoView.bringIntoView() }
                        },
                        label = { Text("\u2066" + stringResource(R.string.plan2d_chip_raft, t.id, t.thicknessMm.toInt().toString()) + "\u2069") }
                    )
                }
            }

            RoomEditor(
                rooms = state.rooms,
                roomType = selectedRoomType,
                roomMode = roomMode,
                pendingCorners = corners.size,
                hasStorey = state.storeys.isNotEmpty(),
                onToggleMode = {
                    roomMode = !roomMode
                    corners = emptyList()
                    clashRoom = null
                },
                onType = { viewModel.selectRoomType(it) },
                onRemove = { viewModel.removeRoom(it) },
                overlap = clashRoom,
                areaOf = { room -> state.roomAreaM2(room) },
                offGrid = state.roomsOffGrid.size,
                strandedIds = state.strandedRooms().map { it.second.id }.toSet()
            )

            val drawing = remember(state, table) {
                PlanDrawing.of(
                    state,
                    table?.columnSizes.orEmpty(),
                    table?.footingSizes.orEmpty(),
                    table?.elements.orEmpty().filter { !it.designConfirmed }.map { it.mark }.toSet()
                )
            }
            // A corner tapped before a grid change may name a line that no longer exists; only the ones still on the
            // grid are drawn, so the shape being built can never index past the grid.
            val pendingMm = corners.filter { state.grid.contains(it.i, it.j) }
                .map { state.grid.xLines[it.i] to state.grid.yLines[it.j] }
            PlanCanvas(
                drawing,
                modifier = Modifier.bringIntoViewRequester(canvasIntoView),
                noGridHint = stringResource(R.string.plan2d_no_grid),
                pendingCornersMm = pendingMm,
                target = when (kind) {
                    PlanElementKind.COLUMN, PlanElementKind.FOOTING -> PlanTapTarget.NODE
                    PlanElementKind.HORDI -> PlanTapTarget.BAY
                    PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> PlanTapTarget.SEGMENT
                    PlanElementKind.RAFT -> PlanTapTarget.PLOT
                },
                onBay = { i, j ->
                    val placed = state.elementAt(PlanElementKind.HORDI, i, j)
                    if (placed != null) onOpenHordiElement(placed.id) else viewModel.tapBay(PlanElementKind.HORDI, i, j)
                },
                onSegment = { k, i, j ->
                    val placed = state.elementAt(k, i, j)
                    if (placed != null) onOpenBeamElement(placed.id) else viewModel.tapSegment(k, i, j)
                },
                onPlot = {
                    val placed = state.elements.firstOrNull { it.kind == PlanElementKind.RAFT }
                    if (placed != null) onOpenRaftElement(placed.id) else viewModel.tapPlot()
                },
                onNode = { i, j ->
                    val type = selectedRoomType
                    val first = corners.firstOrNull()
                    if (roomMode && type != null) {
                        when {
                            // Tapping the first corner again closes the room, once it has three corners.
                            first != null && corners.size >= 3 && first.i == i && first.j == j -> {
                                // Two rooms over the same floor would each add their area to the storey's total, so the
                                // room is refused and the page names the one it clashes with.
                                val clash = state.conflictingRoom(corners)
                                if (clash == null) {
                                    clashRoom = null
                                    viewModel.addRoom(type, corners)
                                } else {
                                    clashRoom = (state.rooms.indexOfFirst { it.id == clash.id } + 1) to clash.type
                                }
                                corners = emptyList()
                            }
                            // The same corner twice in one room is not a shape.
                            corners.any { it.i == i && it.j == j } -> Unit
                            else -> corners = corners + RoomNode(i, j)
                        }
                    } else {
                        // A placed column answers a tap by opening its own page, filled from the type it was placed
                        // with. Every other node keeps the placement behaviour it had, so the plan still places and
                        // removes elements; only a node that already carries a column leaves the plan.
                        val column = state.elements.firstOrNull {
                            it.kind == PlanElementKind.COLUMN && it.gridI == i && it.gridJ == j
                        }
                        if (column != null) onOpenColumn(column.id) else viewModel.tapNode(i, j)
                    }
                }
            )
            // The counter: how many of each kind the plan holds, read from the same list the drawing and the
            // quantities read, so the three can never disagree. A kind with nothing placed is not listed.
            //
            // One Text per kind rather than one joined string: the kind's name comes from the resources in the reader's
            // language, and a string built in a lambda outside composition could not ask for it. A row of composables
            // is also what the reader sees - one count per kind, each with its own label, not a sentence to parse.
            if (state.elements.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag(COUNTER_TAG)
                ) {
                    state.counts().forEach { c ->
                        Text(
                            String.format(Locale.US, counterFmt, kindLabel(c.kind), c.count),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
            PlanLegend(drawing)
            NotesBlock()

            // The panel under the drawing. Two tabs, and the drawing stays above both of them: a load is read
            // against the element it belongs to, so the board does not leave the screen when the panel changes.
            TabRow(
                selectedTabIndex = when (panel) {
                    PlanPanel.LOADS -> 0
                    PlanPanel.RESULTS -> 1
                    PlanPanel.FOUNDATIONS -> 2
                },
                modifier = Modifier.fillMaxWidth().testTag(PANEL_TABS_TAG)
            ) {
                Tab(
                    selected = panel == PlanPanel.LOADS,
                    onClick = { panel = PlanPanel.LOADS },
                    text = { Text(stringResource(R.string.plan2d_tab_loads)) }
                )
                Tab(
                    selected = panel == PlanPanel.RESULTS,
                    onClick = { panel = PlanPanel.RESULTS },
                    text = { Text(stringResource(R.string.plan2d_tab_results)) }
                )
                Tab(
                    selected = panel == PlanPanel.FOUNDATIONS,
                    onClick = { panel = PlanPanel.FOUNDATIONS },
                    text = { Text(stringResource(R.string.plan2d_tab_foundations)) }
                )
            }
            when (panel) {
                PlanPanel.LOADS -> LoadsTab(
                    state = state,
                    onBeamLoads = { id, dead, live -> viewModel.setBeamLoads(id, dead, live) },
                    onColumnLoad = { id, pu -> viewModel.setColumnLoad(id, pu) },
                    onFootingLoads = { id, factored, service -> viewModel.setFootingLoads(id, factored, service) },
                    onHordiForces = { id, moment, shear -> viewModel.setHordiForces(id, moment, shear) }
                )
                PlanPanel.RESULTS -> {
                    // The results first: one row per element, in the quantities table's order, with the numbers the design
                    // itself saved. A tap opens the row to the bars that design put in, and from there the page that
                    // computed them - the figure and the step behind it on the same screen.
                    ResultsTab(
                        results = state.results(
                            rows = table?.elements.orEmpty().map {
                                ResultRowInput(it.mark, it.kind, it.typeName)
                            },
                            bars = table?.bbs.orEmpty().map {
                                BarInput(it.memberMark, it.diameter, it.count, it.totalLengthPerBar, it.totalWeightKg)
                            },
                            // The saved design rows as the plan reads them: a utilization the engine measured, or none
                            // when it says it measured none. Nothing is substituted for a missing number.
                            designs = designsById.mapValues {
                                DesignFacts(
                                    isSafe = it.value.isSafe,
                                    utilization = it.value.utilizationRatio,
                                    measured = it.value.utilisationMeasured,
                                    code = it.value.codeUsed
                                )
                            }
                        ),
                        onOpen = { r ->
                            val id = r.elementId
                            if (id != null) {
                                when (r.kind) {
                                    PlanElementKind.COLUMN -> onOpenColumn(id)
                                    PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> onOpenBeamElement(id)
                                    PlanElementKind.RAFT -> onOpenRaftElement(id)
                                    PlanElementKind.HORDI -> onOpenHordiElement(id)
                                    // A footing has no page to open from the plan yet: that is the foundations tab's job.
                                    PlanElementKind.FOOTING -> Unit
                                }
                            }
                        }
                    )
                    table?.let { t ->
                        val currency = remember {
                            runCatching { PriceManager.getCurrency(context).name }.getOrDefault("EGP")
                        }
                        // The cost is the block's fourth line, so the estimate is made here rather than only where the cost
                        // table is drawn: the block and the priced table read one estimate.
                        val estimate = remember(t, state.prices, currency) {
                            PlanBoq.estimate(state, t, state.prices, currency)
                        }
                        QuantitiesTable(
                            t,
                            state = state,
                            designs = designsById,
                            costs = estimate.marks,
                            currency = currency,
                            onRemove = { viewModel.removeElement(it) }
                        )
                        // A plan with nothing placed has no cost to show: the sentence in the table already says so, and a
                        // cost block of zeros under it would read as a priced empty building.
                        if (t.elements.isNotEmpty()) {
                            CostEditor(state.prices) { viewModel.setPrices(it) }
                            CostTable(estimate, currency)
                        }
                    }
                }
                PlanPanel.FOUNDATIONS -> FoundationsTab(state.foundations())
            }

            // The control is pressable in every state. A disabled button is a dead end: it says nothing, and the
            // engineer has to work out which of the page's inputs it is waiting for. Pressing it either writes the
            // drawing or says why it could not, and that sentence is what he needs.
            Button(
                onClick = {
                    exportError = null
                    exportedTo = null
                    val refusal = PlanExport.refusal(state)
                    if (refusal != null) {
                        exportError = when (refusal) {
                            PlanExport.Refusal.NO_GRID -> noGridReason
                        }
                        return@Button
                    }
                    // The free version's daily drawing limit is a refusal of its own, and it has its own words.
                    if (TrialQuota.enabled && TrialQuota.remaining(TrialKind.DRAWING) <= 0) {
                        exportError = TrialQuota.endedMessage()
                        return@Button
                    }
                    try {
                        val drawing = viewModel.dxfBuilder()
                        if (drawing == null) {
                            exportError = dxfFailed
                            return@Button
                        }
                        // The drawing carries its own bar bending schedule: it is a block in the sheet's stack, laid out
                        // below the plan and above the quantities schedule. Handing the rows to the exporter as well
                        // would draw the same table a second time at the exporter's fixed height, on top of the stack.
                        val file = DxfExporter.forExport(context)
                            .exportDxf(drawing, File(context.cacheDir, EXPORT_FILE_NAME).absolutePath)
                        if (file == null) {
                            // The writer returns nothing when the export was refused rather than when it failed, so the
                            // page says the one thing it can stand behind instead of a bare "failed".
                            exportError = dxfFailed
                            return@Button
                        }
                        // Where the file went is the point of pressing export: the drawing is published where he can
                        // find it, and the page keeps the place on screen after the file opens.
                        exportedTo = ExportUtils.saveToDownloads(context, file, DXF_MIME, EXPORT_FILE_NAME)
                        ExportUtils.openFile(context, file, DXF_MIME)
                    } catch (e: Throwable) {
                        exportError = String.format(dxfFailedFmt, e.message?.take(100) ?: unknownText)
                    }
                }
            ) { Text(stringResource(R.string.export_autocad_dxf)) }
            exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            exportedTo?.let { Text(String.format(exportedFmt, it), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** The block's dimensions line: the element's own numbers, from the type it carries and the plan's geometry. */
private fun dimensionsOf(state: PlanState, el: PlacedElement?): String {
    if (el == null) return ""
    return when (el.kind) {
        PlanElementKind.COLUMN -> state.columnType(el.typeId)?.let {
            plainNumber(it.widthMm) + "x" + plainNumber(it.depthMm) + " mm, height " + plainNumber(state.totalHeightMm) + " mm"
        }.orEmpty()
        PlanElementKind.FOOTING -> state.footingType(el.typeId)?.let {
            plainNumber(it.colBMm) + "x" + plainNumber(it.colTMm) + " mm column, soil " + plainNumber(it.soilKpa) + " kPa"
        }.orEmpty()
        PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> state.beamType(el.typeId)?.let {
            plainNumber(it.widthMm) + "x" + plainNumber(it.depthMm) + " mm, span " +
                PlanDrawing.dimText(state.beamLengthMm(el)) + " m"
        }.orEmpty()
        PlanElementKind.HORDI -> state.hordiType(el.typeId)?.let {
            "t " + plainNumber(it.totalThicknessMm) + " mm, " +
                String.format(Locale.US, "%.2f", state.bayAreaM2(el.gridI, el.gridJ)) + " m2"
        }.orEmpty()
        PlanElementKind.RAFT -> state.raftType(el.typeId)?.let {
            "t " + plainNumber(it.thicknessMm) + " mm, " +
                String.format(Locale.US, "%.2f", state.plotAreaM2) + " m2"
        }.orEmpty()
    }
}

/** The verdict a saved design carries, in the reader's language. */
@Composable
private fun verdictOf(design: com.civileg.app.db.Design): String =
    stringResource(if (design.isSafe) R.string.plan2d_block_ok else R.string.plan2d_block_not_ok)

/** The bars a saved design put in one element, by diameter, from the plan's own bar schedule. */
private fun barsOf(bbs: List<com.civileg.app.domain.calculations.utils.BbsEntry>, mark: String): String =
    bbs.filter { it.memberMark == mark }
        .groupBy { it.diameter }
        .toSortedMap()
        .entries
        .joinToString(", ") { (diameter, bars) -> bars.sumOf { it.count }.toString() + "x" + diameter.toString() }

/**
 * The rates a cost line is missing, as one string in the reader's language: ", " between them, nothing when
 * there is one.
 *
 * Resolved here rather than inside the join because `stringResource` is composable and `joinToString`'s
 * transform is not an inline lambda, so a label resolved inside it does not compile. The order of the kinds is
 * the order `PlanBoq` reports them in, which is the order the sentence has always listed them.
 */
@Composable
private fun missingPriceLabels(missing: List<PlanBoq.PriceKind>): String =
    missing.map { stringResource(priceKindRes(it)) }.joinToString(", ")

/** A kind's name in the reader's language, for the counter. */
@Composable
private fun kindLabel(k: PlanElementKind): String = stringResource(
    when (k) {
        PlanElementKind.COLUMN -> R.string.plan2d_kind_column
        PlanElementKind.FOOTING -> R.string.plan2d_kind_footing
        PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> R.string.plan2d_kind_beam
        PlanElementKind.RAFT -> R.string.plan2d_kind_raft
        PlanElementKind.HORDI -> R.string.plan2d_kind_hordi
    }
)

/** The room type's name in the reader's language. */
@Composable
private fun roomTypeLabel(t: RoomType): String = stringResource(
    when (t) {
        RoomType.BEDROOM -> R.string.plan2d_room_bedroom
        RoomType.LIVING -> R.string.plan2d_room_living
        RoomType.KITCHEN -> R.string.plan2d_room_kitchen
        RoomType.BATHROOM -> R.string.plan2d_room_bathroom
        RoomType.CORRIDOR -> R.string.plan2d_room_corridor
        RoomType.BALCONY -> R.string.plan2d_room_balcony
        RoomType.STORAGE -> R.string.plan2d_room_storage
        RoomType.OTHER -> R.string.plan2d_room_other
    }
)

/**
 * The rooms of the storey the plan is drawn for: the type to draw, the mode that turns taps into corners, and
 * the list of what has been drawn with the area of each.
 *
 * A room's area is geometry from his spans, so it is shown as soon as the room is closed and it needs nothing
 * from a design. Rooms need a storey to sit on, and with no storey the drawing is not offered at all rather than
 * producing rooms that belong nowhere.
 */
@Composable
private fun RoomEditor(
    rooms: List<Room>,
    roomType: RoomType?,
    roomMode: Boolean,
    pendingCorners: Int,
    hasStorey: Boolean,
    onToggleMode: () -> Unit,
    onType: (RoomType) -> Unit,
    onRemove: (Int) -> Unit,
    /** The room the last drawn room was refused against, or null. Named in the page's error colour. */
    overlap: Pair<Int, RoomType>?,
    areaOf: (Room) -> Double,
    offGrid: Int,
    strandedIds: Set<Int>
) {
    val areaFmt = stringResource(R.string.plan2d_room_area)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.plan2d_rooms_title), style = MaterialTheme.typography.titleMedium)
        if (!hasStorey) {
            Text(stringResource(R.string.plan2d_rooms_need_storey), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Text(stringResource(R.string.plan2d_rooms_note), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = roomMode,
                onClick = onToggleMode,
                label = { Text(stringResource(R.string.plan2d_draw_rooms)) }
            )
            if (roomMode) {
                Text(
                    stringResource(R.string.plan2d_room_hint, pendingCorners),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        overlap?.let { (number, type) ->
            Text(
                stringResource(R.string.plan2d_room_overlap, number, roomTypeLabel(type)),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            RoomType.values().forEach { t ->
                FilterChip(selected = roomType == t, onClick = { onType(t) }, label = { Text(roomTypeLabel(t)) })
            }
        }
        rooms.forEachIndexed { i, room ->
            // A stranded room is named, not measured. Its corner is on a line the grid no longer has, so it has no
            // area to print: a 0.00 m2 row for a room nobody could measure reads as a measured fact, and a count alone
            // told him something was wrong without telling him which room. It keeps its own delete, so a room the
            // drawing cannot show is not a room he is stuck with.
            val stranded = room.id in strandedIds
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (stranded) {
                        stringResource(R.string.plan2d_room_stranded, i + 1, roomTypeLabel(room.type))
                    } else {
                        String.format(areaFmt, i + 1, roomTypeLabel(room.type), areaOf(room))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (stranded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = { onRemove(room.id) }) { Text(stringResource(R.string.plan2d_storey_remove)) }
            }
        }
        if (offGrid > 0) {
            Text(
                stringResource(R.string.plan2d_rooms_off_grid, offGrid),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                stringResource(R.string.plan2d_rooms_off_grid_note),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/**
 * The building's storeys: each one's height floor to floor, the structural depth at that floor, and which
 * storey the plan is drawn for.
 *
 * Both numbers are the engineer's and neither is defaulted. A storey added without a depth is a storey whose
 * columns have no clear height; the quantity table then shows the volumes it can compute and names the storey
 * that stopped the rest, rather than substituting a depth.
 */
@Composable
private fun StoreyEditor(
    storeys: List<Storey>,
    activeId: Int?,
    onAdd: (Double, Double?) -> Unit,
    onSelect: (Int) -> Unit,
    onRemove: (Int) -> Unit
) {
    var height by remember { mutableStateOf("") }
    var depth by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val errFields = stringResource(R.string.plan2d_err_storey_fields)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.plan2d_storeys_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.plan2d_storeys_note), style = MaterialTheme.typography.bodySmall)
        if (storeys.isEmpty()) {
            Text(stringResource(R.string.plan2d_no_storeys), style = MaterialTheme.typography.bodySmall)
        } else {
            storeys.forEachIndexed { i, st ->
                val depthMm = st.structuralDepthMm
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = st.id == activeId,
                        onClick = { onSelect(st.id) },
                        label = {
                            Text(
                                if (depthMm != null) {
                                    stringResource(R.string.plan2d_storey_chip_depth, i + 1, st.heightMm / 1000.0, depthMm / 1000.0)
                                } else {
                                    stringResource(R.string.plan2d_storey_chip_nodepth, i + 1, st.heightMm / 1000.0)
                                }
                            )
                        }
                    )
                    TextButton(onClick = { onRemove(st.id) }) { Text(stringResource(R.string.plan2d_storey_remove)) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(height, stringResource(R.string.plan2d_f_storey_height), Modifier.weight(1f)) { height = it }
            num(depth, stringResource(R.string.plan2d_f_storey_depth), Modifier.weight(1f)) { depth = it }
        }
        OutlinedButton(onClick = {
            // Read by the app's one reading of a typed number, so an Arabic keyboard's ٣٣٠٠ and ٦٠٠ are the storey he
            // typed rather than a refusal. toDoubleOrNull refused every digit an Arabic keyboard produces.
            val h = FormValidator.parseNumber(height)
            val d = FormValidator.parseNumber(depth)
            if (h == null || h <= 0.0) err = errFields
            else {
                err = null
                height = ""
                depth = ""
                onAdd(h, if (d != null && d > 0.0) d else null)
            }
        }) { Text(stringResource(R.string.plan2d_add_storey)) }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun GridEditor(grid: GridSpec, onChange: (GridSpec) -> Unit) {
    var xs by remember(grid) { mutableStateOf(grid.xSpansMm.joinToString(",") { it.toInt().toString() }) }
    var ys by remember(grid) { mutableStateOf(grid.ySpansMm.joinToString(",") { it.toInt().toString() }) }
    var err by remember { mutableStateOf<String?>(null) }
    val errSpans = stringResource(R.string.plan2d_err_spans)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // What he types is mapped to Latin digits as he types it, the way every other numeric field in the app does.
        // An Arabic keyboard produces ٥٠٠٠ and ٥٠٠٠،٥٠٠٠, and a field that showed them as typed and then refused them
        // would be refusing his own numbers on a page drawn in his own language.
        // The field takes millimetres, which is what the model holds, and says what that is in metres beside it as he
        // types. The number he types never changes meaning - nothing is converted on entry - and the page and the board
        // agree in front of him, because the board dimensions in metres.
        OutlinedTextField(
            xs, { xs = normalizeNumericInput(it) },
            label = { Text(stringResource(R.string.plan2d_x_spans)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            supportingText = { metresHint(xs)?.let { Text(it) } }
        )
        OutlinedTextField(
            ys, { ys = normalizeNumericInput(it) },
            label = { Text(stringResource(R.string.plan2d_y_spans)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            supportingText = { metresHint(ys)?.let { Text(it) } }
        )
        Button(onClick = {
            // The bays are read by Plan2DGridInput, which is the app's reading of a typed number plus the list
            // separator, so an Arabic comma and Arabic-Indic digits are his grid rather than an error message.
            val px = Plan2DGridInput.read(xs)
            val py = Plan2DGridInput.read(ys)
            if (px is Plan2DGridInput.Read.Ok && py is Plan2DGridInput.Read.Ok) {
                err = null
                onChange(GridSpec(px.spansMm, py.spansMm))
            } else {
                err = errSpans
            }
        }) { Text(stringResource(R.string.plan2d_apply_grid)) }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun TypeEditor(
    onAddColumn: (ColumnTypeDef) -> Unit,
    onAddFooting: (FootingTypeDef) -> Unit,
    nextColumnId: String,
    nextFootingId: String
) {
    var b by remember { mutableStateOf("300") }
    var d by remember { mutableStateOf("600") }
    var pu by remember { mutableStateOf("1200") }
    var ps by remember { mutableStateOf("850") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var code by remember { mutableStateOf(DesignCode.ECP) }
    var err by remember { mutableStateOf<String?>(null) }
    val errColumn = stringResource(R.string.plan2d_err_column_fields)
    val errFooting = stringResource(R.string.plan2d_err_footing_fields)
    // The concrete grade and the steel grade are the two numbers the code actually bounds, and the app holds the
    // Egyptian rows for both (BeamCodeBounds, from the census Ahmed approved). A value outside the row is refused with
    // the clause as the reason and is never moved to the nearest allowed value. Under ACI and SBC the app holds no
    // bound for either, so the field stays free and claims nothing rather than borrowing the Egyptian number.
    val fcuBound: CodeBound? = if (code == DesignCode.ECP) BeamCodeBounds.FCU else null
    val fyBound: CodeBound? = if (code == DesignCode.ECP) BeamCodeBounds.FY else null
    val refusalFmt = stringResource(R.string.code_bound_refusal)
    fun refusalFor(bound: CodeBound?): String? {
        if (bound == null) return null
        val lo = bound.min?.let { plainNumber(it) } ?: ""
        val hi = bound.max?.let { plainNumber(it) } ?: ""
        return String.format(refusalFmt, lo, hi, bound.code + " " + bound.clause)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(b, stringResource(R.string.plan2d_f_b), Modifier.weight(1f)) { b = it }
            num(d, stringResource(R.string.plan2d_f_h), Modifier.weight(1f)) { d = it }
            num(pu, stringResource(R.string.plan2d_f_pu), Modifier.weight(1f)) { pu = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(ps, stringResource(R.string.plan2d_f_service), Modifier.weight(1f)) { ps = it }
            num(soil, stringResource(R.string.plan2d_f_soil), Modifier.weight(1f)) { soil = it }
        }
        // The two numbers the code bounds get minus and plus and their bound on the line under them, before he types:
        // the bound is a fact about the field, not a sentence he earns by being refused. Under ACI and SBC the app holds
        // no bound for either, and the control then shows the field and claims nothing.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactCodeBoundedNumberField(
                value = fcu,
                label = stringResource(R.string.plan2d_f_fcu),
                bound = fcuBound,
                onValueChange = { fcu = it },
                modifier = Modifier.weight(1f)
            )
            CompactCodeBoundedNumberField(
                value = fy,
                label = stringResource(R.string.plan2d_f_fy),
                bound = fyBound,
                onValueChange = { fy = it },
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DesignCode.values().forEach { c ->
                FilterChip(selected = code == c, onClick = { code = c }, label = { Text(c.name) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = {
                val v = listOf(b, d, pu, fcu, fy).map { FormValidator.parseNumber(it) }
                val fcuValue = v[3]
                val fyValue = v[4]
                val outOfCode: String? = when {
                    fcuValue != null && fcuBound != null && fcuBound.isOutside(fcuValue) -> refusalFor(fcuBound)
                    fyValue != null && fyBound != null && fyBound.isOutside(fyValue) -> refusalFor(fyBound)
                    else -> null
                }
                if (v.any { it == null || it <= 0.0 }) err = errColumn
                else if (outOfCode != null) err = outOfCode
                else { err = null; onAddColumn(ColumnTypeDef(nextColumnId, nextColumnId, v[0]!!, v[1]!!, v[2]!!, v[3]!!, v[4]!!, code)) }
            }) { Text(stringResource(R.string.plan2d_add_column_type)) }
            OutlinedButton(onClick = {
                val v = listOf(b, d, pu, ps, soil, fcu, fy).map { FormValidator.parseNumber(it) }
                val fcuValue = v[5]
                val fyValue = v[6]
                val outOfCode: String? = when {
                    fcuValue != null && fcuBound != null && fcuBound.isOutside(fcuValue) -> refusalFor(fcuBound)
                    fyValue != null && fyBound != null && fyBound.isOutside(fyValue) -> refusalFor(fyBound)
                    else -> null
                }
                if (v.any { it == null || it <= 0.0 }) err = errFooting
                else if (outOfCode != null) err = outOfCode
                else { err = null; onAddFooting(FootingTypeDef(nextFootingId, nextFootingId, v[2]!!, v[3]!!, v[4]!!, v[0]!!, v[1]!!, v[5]!!, v[6]!!, code)) }
            }) { Text(stringResource(R.string.plan2d_add_footing_type)) }
        }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun num(value: String, label: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, modifier = modifier, singleLine = true)
}

/**
 * What the panel under the drawing shows.
 *
 * Loads first, in the order he asked for the tabs: the loads are what the elements carry, the results are what the plan
 * measures from them. Results holds exactly what the panel held before the tabs existed - the quantities, the rates and
 * the cost - so nothing he already knew how to read moved to a new page.
 */
private enum class PlanPanel { LOADS, RESULTS, FOUNDATIONS }

/** What a tap on the board places. */
private enum class PlanTapTarget { NODE, BAY, SEGMENT, PLOT }

/** The three design pages the plan opens on a type it carries. */
private enum class PlanPageFamily { BEAM, RAFT, HORDI }

/** The family's name in the reader's language. */
@Composable
private fun familyLabel(f: PlanPageFamily): String = stringResource(
    when (f) {
        PlanPageFamily.BEAM -> R.string.plan2d_family_beam
        PlanPageFamily.RAFT -> R.string.plan2d_family_raft
        PlanPageFamily.HORDI -> R.string.plan2d_family_hordi
    }
)

/**
 * The beam, raft and hordi types this plan carries, and the way into their design pages.
 *
 * The column and footing types above are placed on the grid. These three are not placed yet, so this row is the page's
 * way into their design: a type holds the numbers its page asks for, and Open page hands them over. Nothing here
 * designs, sizes or checks anything - the page it opens does that, with its own engine and its own report.
 */
@Composable
private fun PageTypeEditor(
    beamTypes: List<BeamTypeDef>,
    raftTypes: List<RaftTypeDef>,
    hordiTypes: List<HordiTypeDef>,
    nextBeamId: String,
    nextRaftId: String,
    nextHordiId: String,
    onAddBeam: (BeamTypeDef) -> Unit,
    onAddRaft: (RaftTypeDef) -> Unit,
    onAddHordi: (HordiTypeDef) -> Unit,
    onOpenBeam: (String) -> Unit,
    onOpenRaft: (String) -> Unit,
    onOpenHordi: (String) -> Unit
) {
    var family by remember { mutableStateOf(PlanPageFamily.BEAM) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.plan2d_page_types_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.plan2d_page_types_note), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            PlanPageFamily.values().forEach { f ->
                FilterChip(selected = family == f, onClick = { family = f }, label = { Text(familyLabel(f)) })
            }
        }
        when (family) {
            PlanPageFamily.BEAM -> {
                BeamTypeFields(nextBeamId, onAddBeam)
                beamTypes.forEach { t ->
                    TypeRow(
                        label = String.format(
                            stringResource(R.string.plan2d_beam_type_row),
                            t.id, plainNumber(t.widthMm), plainNumber(t.depthMm)
                        ),
                        onOpen = { onOpenBeam(t.id) }
                    )
                }
            }
            PlanPageFamily.RAFT -> {
                RaftTypeFields(nextRaftId, onAddRaft)
                raftTypes.forEach { t ->
                    TypeRow(
                        label = String.format(
                            stringResource(R.string.plan2d_raft_type_row),
                            t.id, plainNumber(t.lengthMm), plainNumber(t.widthMm),
                            plainNumber(t.thicknessMm), plainNumber(t.soilBearingKpa)
                        ),
                        onOpen = { onOpenRaft(t.id) }
                    )
                }
            }
            PlanPageFamily.HORDI -> {
                HordiTypeFields(nextHordiId, onAddHordi)
                hordiTypes.forEach { t ->
                    TypeRow(
                        label = String.format(
                            stringResource(R.string.plan2d_hordi_type_row),
                            t.id, plainNumber(t.spanMm), plainNumber(t.totalThicknessMm)
                        ),
                        onOpen = { onOpenHordi(t.id) }
                    )
                }
            }
        }
    }
}

/** One type the plan carries, with the way into its page. */
@Composable
private fun TypeRow(label: String, onOpen: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        TextButton(onClick = onOpen) { Text(stringResource(R.string.plan2d_page_type_open)) }
    }
}

/** The beam page's own inputs, in that page's units: section in mm, span in m, service loads in kN/m. */
@Composable
private fun BeamTypeFields(nextId: String, onAdd: (BeamTypeDef) -> Unit) {
    var b by remember { mutableStateOf("250") }
    var h by remember { mutableStateOf("600") }
    var dead by remember { mutableStateOf("15") }
    var live by remember { mutableStateOf("10") }
    var fcu by remember { mutableStateOf("25") }
    // The grade is one of the code's printed grades and none starts selected, the way the beam page asks for it: a
    // steel strength nobody chose must not reach a design.
    var fy by remember { mutableStateOf<Double?>(null) }
    var code by remember { mutableStateOf(DesignCode.ECP) }
    var err by remember { mutableStateOf<String?>(null) }
    val errFields = stringResource(R.string.plan2d_err_page_type_fields)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(b, stringResource(R.string.plan2d_f_b), Modifier.weight(1f)) { b = it }
            num(h, stringResource(R.string.plan2d_f_h), Modifier.weight(1f)) { h = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(dead, stringResource(R.string.plan2d_f_dead_kn_m), Modifier.weight(1f)) { dead = it }
            num(live, stringResource(R.string.plan2d_f_live_kn_m), Modifier.weight(1f)) { live = it }
            num(fcu, stringResource(R.string.plan2d_f_fcu), Modifier.weight(1f)) { fcu = it }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            ECP2025FlexureLimits.PRINTED_GRADES.forEach { g ->
                FilterChip(selected = fy == g, onClick = { fy = g }, label = { Text(g.toInt().toString()) })
            }
        }
        CodeChips(code) { code = it }
        OutlinedButton(onClick = {
            val v = listOf(b, h, dead, live, fcu).map { FormValidator.parseNumber(it) }
            val grade = fy
            if (v.any { it == null || it <= 0.0 } || grade == null) err = errFields
            else {
                err = null
                onAdd(BeamTypeDef(nextId, nextId, v[0]!!, v[1]!!, v[2]!!, v[3]!!, v[4]!!, grade, code))
            }
        }) { Text(stringResource(R.string.plan2d_add_beam_type)) }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/** The raft page's own inputs: plan dimensions and thickness in mm, bearing capacity in kPa. */
@Composable
private fun RaftTypeFields(nextId: String, onAdd: (RaftTypeDef) -> Unit) {
    var l by remember { mutableStateOf("12000") }
    var b by remember { mutableStateOf("9000") }
    var t by remember { mutableStateOf("600") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var code by remember { mutableStateOf(DesignCode.ECP) }
    var err by remember { mutableStateOf<String?>(null) }
    val errFields = stringResource(R.string.plan2d_err_page_type_fields)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(l, stringResource(R.string.plan2d_f_raft_l), Modifier.weight(1f)) { l = it }
            num(b, stringResource(R.string.plan2d_f_raft_b), Modifier.weight(1f)) { b = it }
            num(t, stringResource(R.string.plan2d_f_raft_t), Modifier.weight(1f)) { t = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(soil, stringResource(R.string.plan2d_f_soil), Modifier.weight(1f)) { soil = it }
            num(fcu, stringResource(R.string.plan2d_f_fcu), Modifier.weight(1f)) { fcu = it }
            num(fy, stringResource(R.string.plan2d_f_fy), Modifier.weight(1f)) { fy = it }
        }
        CodeChips(code) { code = it }
        OutlinedButton(onClick = {
            val v = listOf(l, b, t, soil, fcu, fy).map { FormValidator.parseNumber(it) }
            if (v.any { it == null || it <= 0.0 }) err = errFields
            else {
                err = null
                onAdd(RaftTypeDef(nextId, nextId, v[0]!!, v[1]!!, v[2]!!, v[3]!!, v[4]!!, v[5]!!, code))
            }
        }) { Text(stringResource(R.string.plan2d_add_raft_type)) }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/** The hordi page's own inputs: rib and thicknesses in mm, span in mm, moment in kN.m and shear in kN. */
@Composable
private fun HordiTypeFields(nextId: String, onAdd: (HordiTypeDef) -> Unit) {
    var span by remember { mutableStateOf("4000") }
    var ribWidth by remember { mutableStateOf("150") }
    var ribSpacing by remember { mutableStateOf("500") }
    var totalT by remember { mutableStateOf("250") }
    var toppingT by remember { mutableStateOf("50") }
    var moment by remember { mutableStateOf("10") }
    var shear by remember { mutableStateOf("10") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var code by remember { mutableStateOf(DesignCode.ECP) }
    var err by remember { mutableStateOf<String?>(null) }
    val errFields = stringResource(R.string.plan2d_err_page_type_fields)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(span, stringResource(R.string.plan2d_f_span_mm), Modifier.weight(1f)) { span = it }
            num(ribWidth, stringResource(R.string.plan2d_f_rib_width), Modifier.weight(1f)) { ribWidth = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(ribSpacing, stringResource(R.string.plan2d_f_rib_spacing), Modifier.weight(1f)) { ribSpacing = it }
            num(totalT, stringResource(R.string.plan2d_f_total_t), Modifier.weight(1f)) { totalT = it }
            num(toppingT, stringResource(R.string.plan2d_f_topping_t), Modifier.weight(1f)) { toppingT = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(moment, stringResource(R.string.plan2d_f_design_m), Modifier.weight(1f)) { moment = it }
            num(shear, stringResource(R.string.plan2d_f_design_v), Modifier.weight(1f)) { shear = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(fcu, stringResource(R.string.plan2d_f_fcu), Modifier.weight(1f)) { fcu = it }
            num(fy, stringResource(R.string.plan2d_f_fy), Modifier.weight(1f)) { fy = it }
        }
        CodeChips(code) { code = it }
        OutlinedButton(onClick = {
            val v = listOf(span, ribWidth, ribSpacing, totalT, toppingT, moment, shear, fcu, fy)
                .map { FormValidator.parseNumber(it) }
            if (v.any { it == null || it <= 0.0 }) err = errFields
            else {
                err = null
                onAdd(
                    HordiTypeDef(
                        nextId, nextId, v[0]!!, v[1]!!, v[2]!!, v[3]!!, v[4]!!, v[5]!!, v[6]!!, v[7]!!, v[8]!!, code
                    )
                )
            }
        }) { Text(stringResource(R.string.plan2d_add_hordi_type)) }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/** The design code a type is written for. */
@Composable
private fun CodeChips(code: DesignCode, onSelect: (DesignCode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DesignCode.values().forEach { c ->
            FilterChip(selected = code == c, onClick = { onSelect(c) }, label = { Text(c.name) })
        }
    }
}

/**
 * The plan drawing: grid with its axis names on all four ends, one dimension per bay and the overall
 * dimension, the placed columns and footings at their designed sizes with their marks, and pinch zoom
 * with pan for reading a large layout. What to draw comes from [PlanDrawing], the same description the
 * exported sheet uses, so the page and the sheet cannot disagree.
 *
 * Text is thinned by measured width, not by a guessed threshold: a dimension number is drawn only when
 * the bay is wider than the number itself, and element marks only when the bay is wider than a mark, both
 * computed from the text size the drawing actually uses (PlanDrawing's fit helpers). Elements carry their
 * mark alone; the type, the size and the count are in the legend under the drawing, because 49 footings
 * each labelled "F12 2200x2200" run into the axis names and into each other.
 */
@Composable
private fun PlanCanvas(
    drawing: PlanDrawing.Drawing,
    modifier: Modifier = Modifier,
    /** Said on the drawing when no grid has been entered, so an empty canvas is explained where it is seen. */
    noGridHint: String = "",
    /** The corners of a room being drawn, in mm, so the engineer sees the shape before closing it. */
    pendingCornersMm: List<Pair<Double, Double>> = emptyList(),
    /** What a tap places: a node element, a bay panel, a beam on a segment, or the one raft over the plot. */
    target: PlanTapTarget = PlanTapTarget.NODE,
    onNode: (Int, Int) -> Unit = { _, _ -> },
    onBay: (Int, Int) -> Unit = { _, _ -> },
    /** A beam: the kind carries the direction the tap chose, and the node it starts on. */
    onSegment: (PlanElementKind, Int, Int) -> Unit = { _, _, _ -> },
    onPlot: () -> Unit = {}
) {
    val gridColor = MaterialTheme.colorScheme.outline
    val labelArgb = MaterialTheme.colorScheme.onSurface.toArgb()
    val dimArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val failedColor = MaterialTheme.colorScheme.error
    val colColor = Color(0xFF1565C0)
    val ftgColor = Color(0xFF2E7D32)

    BoxWithConstraints(
        modifier.fillMaxWidth().height(420.dp).background(MaterialTheme.colorScheme.surface)
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val marginPx = with(density) { 76.dp.toPx() }
        val baseScale = remember(drawing, widthPx, heightPx, marginPx) {
            PlanDrawing.fitScale(drawing, widthPx, heightPx, marginPx)
        }
        var zoom by remember(drawing) { mutableStateOf(1f) }
        var pan by remember(drawing) { mutableStateOf(Offset.Zero) }

        val scale = baseScale * zoom
        val midX = (drawing.minXMm + drawing.maxXMm) / 2.0
        val midY = (drawing.minYMm + drawing.maxYMm) / 2.0
        val minBayPx = ((drawing.xSpans.minOfOrNull { it.lengthMm } ?: drawing.widthMm) * scale).toFloat()

        // A one-finger drag belongs to the page, not to the drawing. The canvas is 1103 px of a 2222 px
        // page and it used to take every drag as a pan, so scrolling to the drawing moved the drawing out of
        // its own box while the page stayed where it was: run 49150227898 measured pan.y = -4322 on a page
        // that scrolls 421 px. The canvas now takes a gesture only once a second pointer is down - two fingers
        // pan, a pinch zooms, one finger scrolls the page - and what it draws is clipped to its own bounds so
        // a pan can never paint on the cards below it. Widening this back to one finger reintroduces both
        // faults: the drawing leaves the box, and the page cannot be scrolled while the finger is on the plan.
        val gesture = Modifier
            .pointerInput(drawing) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var twoFingers = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.size >= 2) twoFingers = true
                        if (twoFingers) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                zoom = (zoom * zoomChange).coerceIn(1f, 6f)
                                pan += panChange
                                event.changes.forEach { it.consume() }
                            }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
            .pointerInput(drawing, scale, pan) {
                detectTapGestures { tap ->
                    var best: Pair<Int, Int>? = null
                    var bestD = Float.MAX_VALUE
                    for (i in drawing.xLinesMm.indices) {
                        for (j in drawing.yLinesMm.indices) {
                            val px = size.width / 2f + pan.x + ((drawing.xLinesMm[i] - midX) * scale).toFloat()
                            val py = size.height / 2f + pan.y - ((drawing.yLinesMm[j] - midY) * scale).toFloat()
                            val d = hypot(px - tap.x, py - tap.y)
                            if (d < bestD) { bestD = d; best = i to j }
                        }
                    }
                    // A panel and a beam are placed where the tap lands, not only on a node: a bay is the whole
                    // rectangle between four nodes and a beam is the line between two of them, so a tap in the middle
                    // of either is the element the engineer is pointing at.
                    fun mmX(px: Float) = midX + ((px - size.width / 2f - pan.x) / scale).toDouble()
                    fun mmY(py: Float) = midY - ((py - size.height / 2f - pan.y) / scale).toDouble()
                    when (target) {
                        PlanTapTarget.NODE -> if (best != null && bestD <= 36f) onNode(best.first, best.second)
                        PlanTapTarget.BAY -> {
                            val xs = drawing.xLinesMm
                            val ys = drawing.yLinesMm
                            if (xs.size >= 2 && ys.size >= 2) {
                                val x = mmX(tap.x)
                                val y = mmY(tap.y)
                                val i = xs.indexOfLast { it <= x }.coerceIn(0, xs.size - 2)
                                val j = ys.indexOfLast { it <= y }.coerceIn(0, ys.size - 2)
                                onBay(i, j)
                            }
                        }
                        PlanTapTarget.SEGMENT -> if (best != null && bestD <= 48f) {
                            // The beam runs from the nearest node towards the side the tap is on, so one tap names
                            // both ends and the axis.
                            val nodeX = drawing.xLinesMm[best.first]
                            val nodeY = drawing.yLinesMm[best.second]
                            val dx = mmX(tap.x) - nodeX
                            val dy = mmY(tap.y) - nodeY
                            if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) {
                                if (dx >= 0.0) onSegment(PlanElementKind.BEAM_X, best.first, best.second)
                                else onSegment(PlanElementKind.BEAM_X, best.first - 1, best.second)
                            } else {
                                if (dy >= 0.0) onSegment(PlanElementKind.BEAM_Y, best.first, best.second)
                                else onSegment(PlanElementKind.BEAM_Y, best.first, best.second - 1)
                            }
                        }
                        PlanTapTarget.PLOT -> onPlot()
                    }
                }
            }

        Canvas(Modifier.fillMaxSize().clipToBounds().then(gesture).testTag(CANVAS_TAG)) {
            fun pt(xMm: Double, yMm: Double) = Offset(
                (size.width / 2f + pan.x + (xMm - midX) * scale).toFloat(),
                (size.height / 2f + pan.y - (yMm - midY) * scale).toFloat()
            )

            val paint = android.graphics.Paint().apply { isAntiAlias = true }
            fun text(t: String, x: Float, y: Float, sizePx: Float, color: Int, align: android.graphics.Paint.Align) {
                paint.color = color
                paint.textSize = sizePx
                paint.textAlign = align
                drawContext.canvas.nativeCanvas.drawText(t, x, y, paint)
            }

            // No grid: the page has nothing to draw yet. Said on the drawing itself, because an empty box is otherwise
            // indistinguishable from a broken one, and because the grid is his to enter.
            if (drawing.xLinesMm.isEmpty() || drawing.yLinesMm.isEmpty()) {
                if (noGridHint.isNotEmpty()) {
                    text(noGridHint, size.width / 2f, size.height / 2f, 13.sp.toPx(), labelArgb, android.graphics.Paint.Align.CENTER)
                }
                return@Canvas
            }

            val xs = drawing.xLinesMm
            val ys = drawing.yLinesMm
            val axisPx = 10.sp.toPx()
            val dimPx = 8.sp.toPx()
            val gap = 4.dp.toPx()
            val band = 14.dp.toPx()

            // Grid lines, run past the outer lines as the sheet runs them, and a dot at every node. An axis with no
            // spans has no lines, and there is nothing to run past: the plan is empty, not a single node at the origin.
            if (xs.isNotEmpty() && ys.isNotEmpty()) {
                for (x in xs) {
                    drawLine(gridColor, pt(x, ys.first() - PlanDrawing.GRID_OVERHANG_MM), pt(x, ys.last() + PlanDrawing.GRID_OVERHANG_MM), strokeWidth = 1f)
                }
                for (y in ys) {
                    drawLine(gridColor, pt(xs.first() - PlanDrawing.GRID_OVERHANG_MM, y), pt(xs.last() + PlanDrawing.GRID_OVERHANG_MM, y), strokeWidth = 1f)
                }
                for (x in xs) for (y in ys) drawCircle(gridColor, 3f, pt(x, y))
            }

            // Rooms of the storey being drawn, under the structure so a column on a corner reads on top. The label
            // is the sheet's own, so the page and the exported drawing name the room the same way.
            val roomColor = Color(0xFF6D4C41)
            for (room in drawing.rooms) {
                if (room.pointsMm.size < 3) continue
                val path = androidx.compose.ui.graphics.Path()
                room.pointsMm.forEachIndexed { k, p ->
                    val o = pt(p.first, p.second)
                    if (k == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                }
                path.close()
                drawPath(path, roomColor.copy(alpha = 0.10f))
                drawPath(path, roomColor, style = Stroke(1.5f))
                val cx = room.pointsMm.sumOf { it.first } / room.pointsMm.size
                val cy = room.pointsMm.sumOf { it.second } / room.pointsMm.size
                val c = pt(cx, cy)
                text(room.label, c.x, c.y, dimPx, labelArgb, android.graphics.Paint.Align.CENTER)
            }
            // The shape being drawn: its corners and the segments between them, open until it is closed.
            if (pendingCornersMm.isNotEmpty()) {
                val open = pendingCornersMm.map { pt(it.first, it.second) }
                for (k in 0 until open.size - 1) drawLine(roomColor, open[k], open[k + 1], strokeWidth = 2f)
                open.forEach { drawCircle(roomColor, 5f, it) }
            }

            // Everything outside the plan hangs off the drawing extents, not off the outer grid lines:
            // the outermost columns and footings sit ON those lines, so a label placed against them would
            // land inside an element.
            val topEdge = pt(0.0, drawing.maxYMm).y
            val bottomEdge = pt(0.0, drawing.minYMm).y
            val leftEdge = pt(drawing.minXMm, 0.0).x
            val rightEdge = pt(drawing.maxXMm, 0.0).x

            // Axis names on all four ends, in a bubble: the site plan he reads puts A and 1 in a circle at the end of
            // the line, and the circle is what tells a reader the letter names the axis rather than a column.
            val bubbleR = axisPx * 0.95f
            fun bubble(t: String, cx: Float, cy: Float) {
                drawCircle(gridColor, bubbleR, Offset(cx, cy), style = Stroke(1f))
                text(t, cx, cy + axisPx / 3f, axisPx, labelArgb, android.graphics.Paint.Align.CENTER)
            }
            for (i in xs.indices) {
                val x = pt(xs[i], 0.0).x
                bubble(drawing.xLabels[i], x, topEdge - gap - bubbleR)
                bubble(drawing.xLabels[i], x, bottomEdge + gap + bubbleR)
            }
            for (j in ys.indices) {
                val y = pt(0.0, ys[j]).y
                bubble(drawing.yLabels[j], leftEdge - gap - bubbleR, y)
                bubble(drawing.yLabels[j], rightEdge + gap + bubbleR, y)
            }

            // One dimension per bay, above and below on X and left and right on Y, with the overall dimension outside them.
            val dimArgbColor = Color(dimArgb)
            fun dimH(fromMm: Double, toMm: Double, y: Float, label: String, drawLabel: Boolean) {
                val x1 = pt(fromMm, 0.0).x
                val x2 = pt(toMm, 0.0).x
                drawLine(dimArgbColor, Offset(x1, y), Offset(x2, y), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x1, y - 4f), Offset(x1, y + 4f), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x2, y - 4f), Offset(x2, y + 4f), strokeWidth = 1f)
                if (drawLabel) text(label, (x1 + x2) / 2f, y - 3f, dimPx, dimArgb, android.graphics.Paint.Align.CENTER)
            }
            fun dimV(fromMm: Double, toMm: Double, x: Float, label: String, drawLabel: Boolean) {
                val y1 = pt(0.0, fromMm).y
                val y2 = pt(0.0, toMm).y
                drawLine(dimArgbColor, Offset(x, y1), Offset(x, y2), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x - 4f, y1), Offset(x + 4f, y1), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x - 4f, y2), Offset(x + 4f, y2), strokeWidth = 1f)
                if (drawLabel) text(label, x - 3f, (y1 + y2) / 2f, dimPx, dimArgb, android.graphics.Paint.Align.CENTER)
            }
            val drawDimLabels = PlanDrawing.dimensionLabelsFit(drawing, minBayPx, dimPx)
            val spanTop = topEdge - gap - axisPx - band
            val spanBottom = bottomEdge + gap + axisPx + band
            val spanLeft = leftEdge - gap - axisPx - band
            val spanRight = rightEdge + gap + axisPx + band
            for (span in drawing.xSpans) {
                dimH(span.fromMm, span.toMm, spanTop, span.text, drawDimLabels)
                dimH(span.fromMm, span.toMm, spanBottom, span.text, drawDimLabels)
            }
            for (span in drawing.ySpans) {
                dimV(span.fromMm, span.toMm, spanLeft, span.text, drawDimLabels)
                dimV(span.fromMm, span.toMm, spanRight, span.text, drawDimLabels)
            }
            if (drawing.xSpans.isNotEmpty()) {
                dimH(xs.first(), xs.last(), spanTop - band * 1.6f, PlanDrawing.dimText(drawing.xOverallMm), true)
            }
            if (drawing.ySpans.isNotEmpty()) {
                dimV(ys.first(), ys.last(), spanLeft - band * 1.6f, PlanDrawing.dimText(drawing.yOverallMm), true)
            }

            // Placed elements at their designed sizes, with their marks once the layout is large enough to read them.
            val drawLabels = PlanDrawing.elementLabelsFit(drawing, minBayPx, dimPx)
            // A panel and a raft are areas drawn first, then the beam lines over them, then the node elements: the
            // order a reader's eye follows, and the order the sheet draws them in.
            val panelColor = Color(0xFF8E24AA)
            val beamColor = Color(0xFFEF6C00)
            for (e in drawing.elements.filter { it.outlineMm != null }) {
                val o = e.outlineMm ?: continue
                val a = pt(o.first.first, o.first.second)
                val b = pt(o.second.first, o.second.second)
                drawRect(
                    panelColor.copy(alpha = 0.08f),
                    Offset(min(a.x, b.x), min(a.y, b.y)),
                    Size(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y))
                )
                drawRect(
                    panelColor,
                    Offset(min(a.x, b.x), min(a.y, b.y)),
                    Size(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y)),
                    style = Stroke(1.5f)
                )
                if (drawLabels) {
                    val c = pt(e.centreXMm, e.centreYMm)
                    text(e.pageLabel, c.x, c.y, dimPx, labelArgb, android.graphics.Paint.Align.CENTER)
                }
            }
            for (e in drawing.elements.filter { it.segmentMm != null }) {
                val s = e.segmentMm ?: continue
                drawLine(beamColor, pt(s.first.first, s.first.second), pt(s.second.first, s.second.second), strokeWidth = 3f)
                if (drawLabels) {
                    val c = pt(e.centreXMm, e.centreYMm)
                    text(e.pageLabel, c.x + 3f, c.y - 3f, dimPx, labelArgb, android.graphics.Paint.Align.LEFT)
                }
            }
            // Footings first, so a column standing on one is drawn over it, as the sheet does.
            for (e in drawing.elements.filter { it.segmentMm == null && it.outlineMm == null }.sortedBy { if (it.kind == PlanElementKind.COLUMN) 1 else 0 }) {
                val centre = pt(e.centreXMm, e.centreYMm)
                val size = e.sizeMm
                if (size == null) {
                    drawCircle(failedColor, 8f, centre, style = Stroke(2f))
                } else {
                    val w = (size.first * scale).toFloat()
                    val h = (size.second * scale).toFloat()
                    val colour = if (e.kind == PlanElementKind.COLUMN) colColor else ftgColor
                    // A column is the filled square on this board: it is what the eye finds first on a site plan, and
                    // the legend says so. A footing stays an outline, because its rectangle is the pad he sets out.
                    if (e.kind == PlanElementKind.COLUMN) {
                        drawRect(colour, Offset(centre.x - w / 2f, centre.y - h / 2f), Size(w, h))
                    } else {
                        drawRect(colour, Offset(centre.x - w / 2f, centre.y - h / 2f), Size(w, h), style = Stroke(2f))
                    }
                    if (drawLabels) {
                        // A column's mark sits on its own outline; a footing's mark sits inside its box, so no
                        // mark can reach the axis letters or a neighbour's bay dimension however tight the grid.
                        if (e.kind == PlanElementKind.COLUMN) {
                            text(e.pageLabel, centre.x - w / 2f, centre.y - h / 2f - 3f, dimPx, labelArgb, android.graphics.Paint.Align.LEFT)
                        } else {
                            text(e.pageLabel, centre.x - w / 2f + 3f, centre.y + h / 2f - 3f, dimPx, labelArgb, android.graphics.Paint.Align.LEFT)
                        }
                    }
                }
            }

            // North, bottom right of the board. A plan read on site is read against north, and the sheet carries the
            // same arrow in the same corner so the page and the export say the same thing.
            drawNorthArrow(size.width - 46f, size.height - 46f, 14f, Color(labelArgb))
        }

        TextButton(
            onClick = { zoom = 1f; pan = Offset.Zero },
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp)
        ) {
            Text(stringResource(R.string.plan2d_canvas_fit), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** The legend under the drawing: one row per placed type, then the marks the drawing cannot hide. */
@Composable
private fun PlanLegend(d: PlanDrawing.Drawing) {
    val legendFmt = stringResource(R.string.plan2d_legend_row)
    val legendTypedFmt = stringResource(R.string.plan2d_legend_row_typed)
    val missingFmt = stringResource(R.string.plan2d_missing_footing_note)
    val unconfirmedFmt = stringResource(R.string.plan2d_unconfirmed_note)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // The key comes first: a legend that only lists types leaves the reader to guess what a filled square is.
        LegendSymbolRow(filled = true, label = stringResource(R.string.plan2d_legend_column))
        LegendSymbolRow(filled = false, label = stringResource(R.string.plan2d_legend_footing))
        d.legend.forEach { row ->
            Text(
                if (row.typedText != null) {
                    // The rectangle is the designed size; the type he entered may be another. Both are printed, so the
                    // board never shows one number where he typed another without saying which is which.
                    String.format(legendTypedFmt, row.typeName, row.marks.joinToString(", "), row.sizeText, row.typedText, row.count)
                } else {
                    String.format(legendFmt, row.typeName, row.marks.joinToString(", "), row.sizeText, row.count)
                },
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (d.columnsWithoutFooting.isNotEmpty()) {
            Text(
                String.format(missingFmt, d.columnsWithoutFooting.joinToString(", ")),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (d.unconfirmedMarks.isNotEmpty()) {
            Text(
                String.format(unconfirmedFmt, d.unconfirmedMarks.joinToString(", ")),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** One row of the legend's key: the shape as the board draws it, and what it means. */
@Composable
private fun LegendSymbolRow(filled: Boolean, label: String) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(14.dp)) {
            val side = 11.dp.toPx()
            val top = (size.height - side) / 2f
            if (filled) drawRect(ink, Offset(1f, top), Size(side, side))
            else drawRect(ink, Offset(1f, top), Size(side, side), style = Stroke(1.5f))
        }
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * The board's notes, in a box, the way the sheet carries them.
 *
 * The four lines are the ones a layout plan is read with: the unit the dimensions are in, where the sizes came from,
 * that the drawing is checked on site, and that none of it is a safety statement. The last one is the app's own
 * standing line and it stays on the board rather than in a footnote.
 */
@Composable
private fun NotesBlock() {
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(stringResource(R.string.plan2d_notes_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.plan2d_notes_line1), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.plan2d_notes_line2), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.plan2d_notes_line3), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.plan2d_notes_line4), style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * The loads the plan's elements carry, one card per type, read from the type and written back to it.
 *
 * A card is a type and not an element, because the load lives on the type: two beams placed with BT1 share one pair of
 * service loads, and a number typed here is BT1's number that both of them design with. The card names how many
 * elements read it, so the sharing is visible rather than implied.
 *
 * Every number is the one its page takes, in that page's unit, and the label says which it is: a beam's service dead
 * and live load kept apart because the beam page applies its own code's factors to them, a column's and a footing's
 * factored load, a hordi's design moment and shear. Nothing is factored, combined or totalled here.
 */
@Composable
private fun LoadsTab(
    state: PlanState,
    onBeamLoads: (String, Double, Double) -> Unit,
    onColumnLoad: (String, Double) -> Unit,
    onFootingLoads: (String, Double, Double) -> Unit,
    onHordiForces: (String, Double, Double) -> Unit
) {
    val groups = remember(state) { state.typeLoads() }
    val placedFmt = stringResource(R.string.plan2d_loads_placed)
    val sharedFmt = stringResource(R.string.plan2d_loads_shared)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().testTag(LOADS_TAG)
    ) {
        when {
            // A plan with nothing placed has no load to show, and a card of zeros would read as a measured zero.
            state.elements.isEmpty() -> Text(
                stringResource(R.string.plan2d_loads_empty),
                style = MaterialTheme.typography.bodySmall
            )
            // A raft's type carries a bearing capacity, which is not a load: the plan says so rather than showing a
            // group with nothing in it.
            groups.isEmpty() -> Text(
                stringResource(R.string.plan2d_loads_only_rafts),
                style = MaterialTheme.typography.bodySmall
            )
            else -> groups.forEach { g ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("\u2066" + g.typeId + "\u2069", style = MaterialTheme.typography.labelLarge)
                            Text(loadFamilyLabel(g.family), style = MaterialTheme.typography.bodySmall)
                            Text(
                                String.format(Locale.US, placedFmt, g.placedCount),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        // Where the editing happens, it says who owns the number: the type, and every element with it.
                        Text(String.format(sharedFmt, g.typeId), style = MaterialTheme.typography.bodySmall)
                        g.values.chunked(2).forEach { pair ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                pair.forEach { v ->
                                    LoadNumber(
                                        label = loadFieldLabel(v.field),
                                        value = v.value,
                                        unit = v.field.unit,
                                        onCommit = { written ->
                                            commitLoad(
                                                g, v.field, written,
                                                onBeamLoads, onColumnLoad, onFootingLoads, onHordiForces
                                            )
                                        }
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One load number, editable in place.
 *
 * The field keeps its own text, so a half-typed "12." is not rewritten under the finger; a number that parses is
 * written to the type, and a value that does not parse writes nothing and leaves what is on screen alone.
 */
@Composable
private fun RowScope.LoadNumber(label: String, value: Double, unit: String, onCommit: (Double) -> Unit) {
    var text by remember(value) { mutableStateOf(planFieldNumber(value)) }
    OutlinedTextField(
        value = text,
        onValueChange = { typed ->
            text = typed
            FormValidator.parseNumber(typed)?.let(onCommit)
        },
        label = { Text("$label ($unit)") },
        singleLine = true,
        modifier = Modifier.weight(1f)
    )
}

/**
 * Writes one edited number to the type, carrying the type's other number along unchanged.
 *
 * The pairs are the order the domain builds them in - dead then live, factored then service, moment then shear - so the
 * field that was not edited keeps the value the type already held rather than a default.
 */
private fun commitLoad(
    group: TypeLoads,
    field: LoadField,
    value: Double,
    onBeamLoads: (String, Double, Double) -> Unit,
    onColumnLoad: (String, Double) -> Unit,
    onFootingLoads: (String, Double, Double) -> Unit,
    onHordiForces: (String, Double, Double) -> Unit
) {
    val v = group.values
    if (field != LoadField.COLUMN_PU && v.size < 2) return
    when (field) {
        LoadField.BEAM_DEAD -> onBeamLoads(group.typeId, value, v[1].value)
        LoadField.BEAM_LIVE -> onBeamLoads(group.typeId, v[0].value, value)
        LoadField.COLUMN_PU -> onColumnLoad(group.typeId, value)
        LoadField.FOOTING_P -> onFootingLoads(group.typeId, value, v[1].value)
        LoadField.FOOTING_SERVICE -> onFootingLoads(group.typeId, v[0].value, value)
        LoadField.HORDI_MOMENT -> onHordiForces(group.typeId, value, v[1].value)
        LoadField.HORDI_SHEAR -> onHordiForces(group.typeId, v[0].value, value)
    }
}

/** The name of the family whose page takes a load card's numbers. */
@Composable
private fun loadFamilyLabel(f: LoadFamily): String = stringResource(
    when (f) {
        LoadFamily.BEAM -> R.string.plan2d_family_beam
        LoadFamily.COLUMN -> R.string.plan2d_family_column
        LoadFamily.FOOTING -> R.string.plan2d_family_footing
        LoadFamily.HORDI -> R.string.plan2d_family_hordi
    }
)

/** What one load number is, in the reader's language: the field's label, with the unit on the field itself. */
@Composable
private fun loadFieldLabel(f: LoadField): String = stringResource(
    when (f) {
        LoadField.BEAM_DEAD -> R.string.plan2d_load_beam_dead
        LoadField.BEAM_LIVE -> R.string.plan2d_load_beam_live
        LoadField.COLUMN_PU -> R.string.plan2d_load_column_pu
        LoadField.FOOTING_P -> R.string.plan2d_load_footing_p
        LoadField.FOOTING_SERVICE -> R.string.plan2d_load_footing_service
        LoadField.HORDI_MOMENT -> R.string.plan2d_load_hordi_moment
        LoadField.HORDI_SHEAR -> R.string.plan2d_load_hordi_shear
    }
)

/**
 * The results of the plan's elements: one row each, and a tap that opens the row to the numbers behind it.
 *
 * A row states only what a design produced - the verdict, the utilization the engine measured, the code it ran to, and
 * the bars it put in the element. An element whose page saved nothing says not linked yet, and one whose design measured
 * no utilization says so rather than showing a zero. Tapping the row opens the bars; the button on the open row opens the
 * page that computed them, so every figure here has the step behind it one tap away.
 */
@Composable
private fun ResultsTab(results: List<ElementResult>, onOpen: (ElementResult) -> Unit) {
    val okText = stringResource(R.string.plan2d_block_ok)
    val notOkText = stringResource(R.string.plan2d_block_not_ok)
    val measuredFmt = stringResource(R.string.plan2d_result_measured)
    val unmeasuredFmt = stringResource(R.string.plan2d_result_unmeasured)
    val unlinkedText = stringResource(R.string.plan2d_result_unlinked)
    val cannotSaveText = stringResource(R.string.plan2d_result_page_cannot_save)
    val notRecordedFmt = stringResource(R.string.plan2d_result_ratio_not_recorded)
    val noBarsText = stringResource(R.string.plan2d_result_no_bars)
    val openText = stringResource(R.string.plan2d_result_open)
    val barFmt = stringResource(R.string.plan2d_row_dia)
    // Which rows are open. One at a time: the reader is following one element's numbers, and two open rows push the
    // list he is scanning off the screen.
    var openMark by remember { mutableStateOf<String?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().testTag(RESULTS_TAG)
    ) {
        if (results.isEmpty()) {
            Text(stringResource(R.string.plan2d_results_empty), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        results.forEach { r ->
            val open = openMark == r.mark
            Column(
                Modifier.fillMaxWidth()
                    .clickable { openMark = if (open) null else r.mark }
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "\u2066" + r.mark + " " + r.typeName + "\u2069" + "  " + when (r.verdict) {
                        ResultVerdict.SAFE -> okText
                        ResultVerdict.NOT_SAFE -> notOkText
                        // The two states with no verdict of their own say which they are, in the line under this one.
                        ResultVerdict.NOT_MEASURED, ResultVerdict.NOT_LINKED, ResultVerdict.NOT_SAVEABLE -> ""
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (r.verdict == ResultVerdict.NOT_SAFE) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    when {
                        r.verdict == ResultVerdict.NOT_LINKED -> unlinkedText
                        // A page that cannot save a design yet is a gap in the app, and the row says so rather
                        // than sending him back to design something the page will not keep.
                        r.verdict == ResultVerdict.NOT_SAVEABLE -> cannotSaveText
                        // No measured utilization means the sentence that says so: a zero here would read as a ratio
                        // the engine produced, and it produced none.
                        r.utilization == null -> String.format(Locale.US, unmeasuredFmt, r.code.orEmpty())
                        // A row written before the page recorded whether it measured this keeps its number and says
                        // the provenance was not recorded: printing it as measured would claim an engine's word for a
                        // figure nobody can vouch for.
                        r.ratioState == RatioState.NOT_RECORDED -> String.format(
                            Locale.US, notRecordedFmt,
                            String.format(Locale.US, "%.2f", r.utilization), r.code.orEmpty()
                        )
                        else -> String.format(
                            Locale.US, measuredFmt,
                            String.format(Locale.US, "%.2f", r.utilization), r.code.orEmpty()
                        )
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                if (open) {
                    if (r.hasReinforcement) {
                        r.reinforcement.forEach { b ->
                            Text(
                                String.format(Locale.US, barFmt, b.diameterMm, b.barCount, b.lengthM, b.weightKg),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else if (r.hasDesign) {
                        Text(noBarsText, style = MaterialTheme.typography.bodySmall)
                    }
                    // The page is offered only where the plan can open one: a footing has none yet.
                    if (r.hasDesign && r.kind != PlanElementKind.FOOTING) {
                        TextButton(onClick = { onOpen(r) }) { Text(openText) }
                    }
                }
            }
        }
    }
}

/**
 * The foundations: one row per column, the footing under it, and the two loads its page takes.
 *
 * The pairing is the node, and the tab says so in one line above the rows. A column and a footing are both anchored to a
 * grid node and a node carries at most one of each, so a column's footing is the footing placed on its own node - an
 * identity, not a nearest-neighbour. A column whose node carries none reads none, which is visibly empty rather than
 * filled with a neighbour's design; a footing on a node with no column belongs to no column and is not a row here.
 *
 * The tab shows and does not choose: the footing is the element he placed, with the type he typed.
 */
@Composable
private fun FoundationsTab(rows: List<ColumnFooting>) {
    val rowFmt = stringResource(R.string.plan2d_foundation_row)
    val noneText = stringResource(R.string.plan2d_foundation_none)
    val loadsFmt = stringResource(R.string.plan2d_foundation_loads)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().testTag(FOUNDATIONS_TAG)
    ) {
        if (rows.isEmpty()) {
            Text(stringResource(R.string.plan2d_foundations_empty), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        // The rule, once, above the rows: a reader who does not know how a footing is paired would take the row for a
        // nearest-neighbour guess.
        Text(stringResource(R.string.plan2d_foundations_rule), style = MaterialTheme.typography.bodySmall)
        rows.forEach { r ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (r.hasFooting) {
                        String.format(Locale.US, rowFmt, r.columnMark, r.columnTypeId, r.footingMark.orEmpty(), r.footingTypeId.orEmpty())
                    } else {
                        "\u2066" + r.columnMark + " " + r.columnTypeId + "\u2069" + "  " + noneText
                    },
                    style = MaterialTheme.typography.labelLarge
                )
                if (r.hasFooting) {
                    val p = r.loads.firstOrNull { it.field == LoadField.FOOTING_P }?.value
                    val ps = r.loads.firstOrNull { it.field == LoadField.FOOTING_SERVICE }?.value
                    if (p != null && ps != null) {
                        Text(
                            String.format(Locale.US, loadsFmt, planFieldNumber(p), planFieldNumber(ps)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuantitiesTable(
    t: PlanQuantities.PlanQuantityTable,
    state: PlanState,
    designs: Map<Long, com.civileg.app.db.Design>,
    costs: List<PlanBoq.MarkCost>,
    currency: String,
    onRemove: (String) -> Unit = {}
) {
    val notConfirmed = stringResource(R.string.plan2d_not_confirmed)
    val rowElementFmt = stringResource(R.string.plan2d_row_element)
    val rowStoreysFmt = stringResource(R.string.plan2d_row_storeys)
    val rowStoreyOneFmt = stringResource(R.string.plan2d_row_storeys_one)
    val rowReasonFmt = stringResource(R.string.plan2d_row_reason)
    val rowDiaFmt = stringResource(R.string.plan2d_row_dia)
    val areasFmt = stringResource(R.string.plan2d_storey_areas)
    val rowTotalFmt = stringResource(R.string.plan2d_row_total)
    val blockHeaderFmt = stringResource(R.string.plan2d_block_header)
    val blockDesignFmt = stringResource(R.string.plan2d_block_design)
    val blockDesignUnmeasuredFmt = stringResource(R.string.plan2d_block_design_unmeasured)
    val blockReinforcementFmt = stringResource(R.string.plan2d_block_reinforcement)
    val blockCostFmt = stringResource(R.string.plan2d_block_cost)
    val blockCostUnpricedFmt = stringResource(R.string.plan2d_block_cost_unpriced)
    val noDesignText = stringResource(R.string.plan2d_block_no_design)
    val noReinforcementText = stringResource(R.string.plan2d_block_no_reinforcement)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.plan2d_quantities_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.plan2d_quantities_note), style = MaterialTheme.typography.bodySmall)
        t.failures.forEach {
            Text("${it.typeName}: ${it.reason}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        // The plan-level reason, in the table's own words: a page that cannot compute says why instead of
        // carrying a height nobody entered.
        t.blockedReason?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        // The cover the columns were sized on, stated rather than left in the engine. The plan collects no exposure
        // class, so no cover table is read on this path and the number is a constant; a reader of the steel below
        // is entitled to know which one. Not an error colour: nothing here is wrong, it is a stated assumption.
        t.columnCoverStatements.forEach {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        if (!t.complete) Text(stringResource(R.string.plan2d_incomplete), color = MaterialTheme.colorScheme.error)
        t.elements.forEach { r ->
            // The block: one element, four lines. Its dimensions and its quantities on the first, the design saved for
            // it on the second, the reinforcement that design carries on the third, and its cost at the rates he typed
            // on the fourth. Every number is read from what the page or the plan already computed - nothing is
            // designed again here.
            val el = state.elements.firstOrNull { state.markOf(it) == r.mark }
            val design = el?.let { state.elementDesigns[it.id] }?.let { designs[it] }
            val cost = costs.firstOrNull { it.mark == r.mark }
            Text(
                String.format(Locale.US, blockHeaderFmt, r.mark, r.typeName, dimensionsOf(state, el), r.concreteM3, r.formworkM2),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                when {
                    design == null -> noDesignText
                    design.utilisationMeasured == false ->
                        String.format(Locale.US, blockDesignUnmeasuredFmt, verdictOf(design), design.codeUsed)
                    else -> String.format(
                        Locale.US, blockDesignFmt, verdictOf(design),
                        String.format(Locale.US, "%.2f", design.utilizationRatio), design.codeUsed
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (design == null || !design.isSafe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(
                if (r.bbsSteelKg > 0.0) {
                    String.format(Locale.US, blockReinforcementFmt, barsOf(t.bbs, r.mark), r.bbsSteelKg)
                } else noReinforcementText,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                if (cost?.cost != null) String.format(blockCostFmt, amount(cost.cost), currency)
                else String.format(blockCostUnpricedFmt, missingPriceLabels(cost?.missing.orEmpty())),
                style = MaterialTheme.typography.bodySmall
            )
            // A column's quantities are the sum over the storeys it runs through, so the row says how many and
            // over what height, and names the storey that stopped the rest when one did.
            if (r.kind == PlanElementKind.COLUMN) {
                Text(
                    if (r.storeyCount == 1) {
                        String.format(Locale.US, rowStoreyOneFmt, r.mark, r.heightMm / 1000.0)
                    } else {
                        String.format(Locale.US, rowStoreysFmt, r.mark, r.storeyCount, r.heightMm / 1000.0)
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
            r.reason?.let {
                Text(String.format(rowReasonFmt, r.mark, it), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            // The element's own control, where a destructive action belongs: a tap on the drawing opens the element's
            // page, so taking it off the plan is done here, on its own row, with the word for it.
            TextButton(onClick = { onRemove(r.mark) }) {
                Text(stringResource(R.string.plan2d_storey_remove), style = MaterialTheme.typography.labelSmall)
            }
        }
        // The areas carried forward: one line per storey that exists, with its bathrooms, so a later price has
        // both figures and neither is totalled without the storey it belongs to.
        if (t.storeys.any { it.rooms.isNotEmpty() }) {
            HorizontalDivider()
            Text(stringResource(R.string.plan2d_areas_title), style = MaterialTheme.typography.titleSmall)
            t.storeys.forEach { sa ->
                Text(String.format(Locale.US, areasFmt, sa.storeyId, sa.areaM2, sa.bathrooms),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (t.elements.isNotEmpty()) {
            HorizontalDivider()
            t.byDiameter.forEach { d ->
                Text(String.format(Locale.US, rowDiaFmt, d.diameterMm, d.barCount, d.lengthM, d.weightKg),
                    style = MaterialTheme.typography.bodySmall)
            }
            Text(String.format(Locale.US, rowTotalFmt,
                t.totalConcreteM3, t.totalFormworkM2, t.totalBbsSteelKg), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(TOTAL_TAG))
        } else if (t.nothingPlaced) {
            // Nothing is placed, so there is no quantity to total. A total row of zeros reads as a measured
            // zero, which is a different statement from "nothing has been placed yet". When a placed type
            // failed instead, the failure lines above already say why and no sentence is added here.
            Text(stringResource(R.string.plan2d_quantities_empty), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag(EMPTY_TAG))
        }
    }
}

/** A rate as it is shown in its field: empty when he has not entered one, a plain number when he has. */
private fun rateText(v: Double?): String = when {
    v == null -> ""
    v % 1.0 == 0.0 -> v.toLong().toString()
    else -> v.toString()
}

/**
 * What a grid field's millimetres are in metres, live, or null while the field does not yet hold a bay list.
 *
 * The hint is read by the same reader the Apply button uses, so it can never describe a list the button would refuse:
 * an unreadable field shows no hint rather than a made-up conversion, and the error appears when he presses Apply.
 */
@Composable
private fun metresHint(raw: String): String? {
    val read = Plan2DGridInput.read(raw)
    if (read !is Plan2DGridInput.Read.Ok) return null
    val bays = read.spansMm.joinToString(" · ") { PlanDrawing.dimText(it) }
    val total = PlanDrawing.dimText(read.spansMm.sum())
    return String.format(stringResource(R.string.plan2d_grid_metres), bays, total)
}

/** A bound's number as the refusal prints it: a whole number without a decimal tail. */
private fun plainNumber(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()

/** A rate as it is read from its field: null when the field is empty, and null when what is in it is not a rate. */
private fun rateOf(text: String): Double? =
    if (text.isBlank()) null else FormValidator.parseNumber(text)?.takeIf { it > 0.0 }

/** A money amount, in the reader's number grouping but with a point as the decimal mark, as the sheet prints it. */
private fun amount(v: Double): String = String.format(Locale.US, "%,.2f", v)

/** The string that names a rate the plan is missing, so the page asks for the one it needs instead of "a price". */
private fun priceKindRes(k: PlanBoq.PriceKind): Int = when (k) {
    PlanBoq.PriceKind.CONCRETE -> R.string.plan2d_price_concrete
    PlanBoq.PriceKind.STEEL -> R.string.plan2d_price_steel
    PlanBoq.PriceKind.FORMWORK -> R.string.plan2d_price_formwork
}

/**
 * The rates the plan is priced with: concrete per m3, steel per ton, formwork per m2.
 *
 * They are the engineer's numbers and nobody else's. Nothing is prefilled from the app's price table, because a
 * rate he did not type on this plan is a rate the app supplied, and a cost built on it would read as his. What he
 * enters is saved with the plan, so reopening the project prices it the same way without retyping.
 */
@Composable
private fun CostEditor(prices: MaterialPrices, onChange: (MaterialPrices) -> Unit) {
    // Seeded once. The block is composed after the plan has loaded, and re-seeding it on every change would move
    // the cursor out from under him while he types.
    var concrete by remember { mutableStateOf(rateText(prices.concretePerM3)) }
    var steel by remember { mutableStateOf(rateText(prices.steelPerTon)) }
    var formwork by remember { mutableStateOf(rateText(prices.formworkPerM2)) }
    var err by remember { mutableStateOf<String?>(null) }
    val errText = stringResource(R.string.plan2d_err_price)

    fun publish(c: String, s: String, f: String) {
        val cv = rateOf(c)
        val sv = rateOf(s)
        val fv = rateOf(f)
        // A field with something in it that is not a positive number is refused and named, rather than read as an
        // empty rate: "20o0" must not quietly price the plan as if the rate had been left out.
        if ((c.isNotBlank() && cv == null) || (s.isNotBlank() && sv == null) || (f.isNotBlank() && fv == null)) {
            err = errText
            return
        }
        err = null
        onChange(MaterialPrices(concretePerM3 = cv, steelPerTon = sv, formworkPerM2 = fv))
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.plan2d_cost_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.plan2d_cost_note), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(concrete, stringResource(R.string.plan2d_f_price_concrete), Modifier.weight(1f)) {
                concrete = it; publish(concrete, steel, formwork)
            }
            num(steel, stringResource(R.string.plan2d_f_price_steel), Modifier.weight(1f)) {
                steel = it; publish(concrete, steel, formwork)
            }
            num(formwork, stringResource(R.string.plan2d_f_price_formwork), Modifier.weight(1f)) {
                formwork = it; publish(concrete, steel, formwork)
            }
        }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/**
 * The cost of each element the plan holds, and the plan's total.
 *
 * An element whose rates are not all entered carries no cost and names the rate it is missing; the total is
 * printed only when every element carries one, because a sum of the priced lines would read as the plan's cost
 * and would be short by exactly the element the engineer has not priced yet.
 */
@Composable
private fun CostTable(estimate: PlanBoq.PlanEstimate, currency: String) {
    val rowFmt = stringResource(R.string.plan2d_cost_row)
    val rowUnpricedFmt = stringResource(R.string.plan2d_cost_row_unpriced)
    val totalFmt = stringResource(R.string.plan2d_cost_total)
    val totalUnpriced = stringResource(R.string.plan2d_cost_total_unpriced)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        estimate.marks.forEach { m ->
            val cost = m.cost
            if (cost != null) {
                Text(
                    String.format(Locale.US, rowFmt, m.mark, m.typeName, amount(cost), currency),
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                val parts = ArrayList<String>()
                for (k in m.missing) parts += stringResource(priceKindRes(k))
                Text(
                    String.format(Locale.US, rowUnpricedFmt, m.mark, m.typeName, parts.joinToString(", ")),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        HorizontalDivider()
        val total = estimate.total
        if (total != null) {
            Text(
                String.format(Locale.US, totalFmt, amount(total), currency),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(COST_TOTAL_TAG)
            )
        } else {
            Text(
                totalUnpriced,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag(COST_UNPRICED_TAG)
            )
        }
    }
}
