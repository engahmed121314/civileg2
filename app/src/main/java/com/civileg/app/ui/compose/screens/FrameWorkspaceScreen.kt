package com.civileg.app.ui.compose.screens

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import com.civileg.app.ui.theme.FrameCanvasColors
import com.civileg.app.ui.theme.FrameCanvasType
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import com.civileg.app.domain.entities.TransverseSecondaryBeam
import com.civileg.app.domain.modeler.TransverseBeamLoadTransfer
import com.civileg.app.viewmodel.secondaryBeamMessage
import com.civileg.app.viewmodel.FrameDesignNotice
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameAnalysisResult
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.SupportType
import com.civileg.app.domain.frameview.FrameResultCsv
import com.civileg.app.domain.frameview.FrameTemplates
import com.civileg.app.domain.frameview.FrameResultViews
import com.civileg.app.domain.frameview.FrameViewType
import com.civileg.app.ui.components.AppText
import com.civileg.app.utils.FrameAnalysisPdfExporter
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.utils.SteelTables
import com.civileg.app.viewmodel.DiagramType
import com.civileg.app.viewmodel.FrameAnalysisViewModel
import com.civileg.app.viewmodel.ProjectViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The frames page in the arrangement Ahmed approved on 12 Dec 2026 (screens z1-z7).
 *
 * One canvas holds the drawing and the solved results, and it is the page: no band sits above it at any stage. The
 * popup tool icon holds the eight modelling tools with the design code and the new-member material; the app-bar table
 * icon opens the three result tables over the drawing, and once a solve produces a result the canvas row carries a
 * Results chip to the same place. Nothing on this page computes: every number is read from the frame's own analysis
 * and design results, and a member the engine could not assess says so.
 */

private fun t(ar: String, en: String): String = if (LocaleHelper.isArabic()) ar else en

private val PageBackground = FrameCanvasColors.page
private val CanvasCard = FrameCanvasColors.canvas
private val ChipBackground = FrameCanvasColors.chipTranslucent
private val ChipBorder = FrameCanvasColors.line
private val ChipText = FrameCanvasColors.textOnDark
private val AccentBlue = FrameCanvasColors.accent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrameWorkspaceScreen(
    viewModel: FrameAnalysisViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateBack: () -> Unit = {}
) {
    val nodes by viewModel.nodes.observeAsState(emptyList())
    val members by viewModel.members.observeAsState(emptyList())
    val nodalLoads by viewModel.nodalLoads.observeAsState(emptyList())
    val memberLoads by viewModel.memberLoads.observeAsState(emptyList())
    val slabs by viewModel.slabs.observeAsState(emptyList())
    val dimensions by viewModel.dimensions.observeAsState(emptyList())
    val settingsVal by viewModel.settings.observeAsState(FrameAnalysisSettings())
    val secondaryBeams by viewModel.secondaryBeams.observeAsState(emptyList())
    val transferResults = remember(secondaryBeams, members, nodes, settingsVal.designCode) {
        secondaryBeams.map { TransverseBeamLoadTransfer.resolve(it, nodes, members, settingsVal.designCode) }
    }
    val drawingMemberLoads = remember(memberLoads, transferResults) {
        memberLoads + transferResults.mapNotNull { (it as? TransverseBeamLoadTransfer.Result.Resolved)?.drawingLoad }
    }
    val result by viewModel.displayResult.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val errorMsg by viewModel.errorMessage.observeAsState()
    val validationIssues by viewModel.validationIssues.observeAsState(emptyList())
    val modelLoadVersion by viewModel.modelLoadVersion.observeAsState(0)
    val selectedMemberId by viewModel.selectedMemberId.observeAsState()
    val selectedNodeIds by viewModel.selectedNodeIds.observeAsState(emptySet())
    val concreteResults by viewModel.concreteResults.observeAsState(emptyList())
    val steelResults by viewModel.steelResults.observeAsState(emptyList())
    val selectedCombination by viewModel.selectedCombination.observeAsState()
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    val allDesigns by projectViewModel.allDesigns.observeAsState(emptyList())
    val savedFrameDesigns = remember(allDesigns) {
        allDesigns.filter { it.type == com.civileg.app.db.DesignType.FRAME_ANALYSIS }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tool by remember { mutableStateOf(FrameCanvasTool.Select) }
    var diagramMode by remember { mutableStateOf(FrameDiagramMode.Moment) }
    var viewMode by rememberSaveable { mutableIntStateOf(0) }
    var viewport by remember { mutableStateOf(ModelerViewport()) }
    var fitRequest by remember { mutableIntStateOf(0) }
    var showTools by remember { mutableStateOf(false) }
    // True once the user takes the panel's primary button: the panel is a door, and a door that cannot be walked
    // through leaves the free placement behind it.
    var startPanelDismissed by remember { mutableStateOf(false) }
    var showTables by remember { mutableStateOf(false) }
    // The member whose card is open. Built from the tapped member itself, so a member with no design result still
    // opens: the card then says there is no result yet instead of refusing to open.
    var expandedCard by remember { mutableStateOf<FrameMemberCardModel?>(null) }
    var showDataPanel by remember { mutableStateOf(false) }
    var dataPanelTab by remember { mutableIntStateOf(0) }
    var pendingNodeId by remember { mutableStateOf<Int?>(null) }
    var newMaterial by remember { mutableStateOf(FrameMaterialType.Concrete) }
    var newMemberType by remember { mutableStateOf(FrameMemberType.Column) }
    var supportChoice by remember { mutableStateOf(SupportType.Pin) }
    var loadTargetNode by remember { mutableStateOf<Int?>(null) }
    var loadTargetMember by remember { mutableStateOf<Int?>(null) }
    var secondaryTargetMember by remember { mutableStateOf<Int?>(null) }
    var hingeTarget by remember { mutableStateOf<FrameMember?>(null) }
    var sectionTarget by remember { mutableStateOf<FrameMember?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showOpenDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(modelLoadVersion) { fitRequest++ }
    LaunchedEffect(nodes.size) { if (nodes.isNotEmpty() && fitRequest == 0) fitRequest++ }
    LaunchedEffect(errorMsg) {
        errorMsg?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    // A refused edit is said out loud in the page's own language and cleared, so the next refusal of the same kind is
    // shown again. The sentence names what to do, because the engineer's next move is the point of it.
    val designNotice by viewModel.designNotice.observeAsState()
    val draftNotRestored = stringResource(R.string.frame_draft_not_restored)
    LaunchedEffect(designNotice) {
        if (designNotice == FrameDesignNotice.DRAFT_NOT_RESTORED) {
            Toast.makeText(context, draftNotRestored, Toast.LENGTH_LONG).show()
            viewModel.clearDesignNotice()
        }
    }
    val modelNotice by viewModel.modelNotice.observeAsState()
    val duplicateJointFmt = stringResource(R.string.frame_notice_duplicate_joint)
    val zeroLengthMemberMsg = stringResource(R.string.frame_notice_zero_length_member)
    LaunchedEffect(modelNotice) {
        modelNotice?.let { notice ->
            val text = when (notice) {
                is FrameAnalysisViewModel.ModelNotice.DuplicateJoint ->
                    String.format(Locale.ROOT, duplicateJointFmt, notice.existingId)
                FrameAnalysisViewModel.ModelNotice.ZeroLengthMember -> zeroLengthMemberMsg
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            viewModel.clearModelNotice()
        }
    }

    val solved = result?.hasResults == true
    val geometry = remember(nodes) { frameGeometryOf(nodes) }
    val steelDefaultSection = remember {
        SteelTables.getSectionByName("IPE 300")?.name
            ?: SteelTables.getAllSections().firstOrNull()?.name
            ?: "IPE 300"
    }

    fun snap(value: Double): Double = (value * 4.0).roundToInt() / 4.0

    // One implementation per export, used by the app-bar menu and by the data panel, so the two cannot drift.
    fun exportPdf() {
        val inputs = viewModel.getStoredInputs()
        scope.launch(Dispatchers.IO) {
            try {
                val file = FrameAnalysisPdfExporter.generateFrameAnalysisPdf(
                    context, inputs.nodes, inputs.members, inputs.nodalLoads,
                    inputs.memberLoads, inputs.settings, inputs.result,
                    inputs.slabs, inputs.sceneView, concreteResults, inputs.secondaryBeams
                )
                withContext(Dispatchers.Main) { shareFile(context, file, "application/pdf") }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun exportCsv() {
        val inputs = viewModel.getStoredInputs()
        scope.launch(Dispatchers.IO) {
            try {
                val csv = FrameResultCsv.of(
                    FrameResultViews.build(inputs.result, FrameViewType.BMD, members = inputs.members)
                )
                val file = java.io.File(context.cacheDir, "frames-bmd.csv")
                file.writeText(csv)
                withContext(Dispatchers.Main) { shareFile(context, file, "text/csv") }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun exportDxf() {
        val blocked = transferResults.indexOfFirst { it is TransverseBeamLoadTransfer.Result.Rejected }
        if (blocked >= 0) {
            val issue = (transferResults[blocked] as TransverseBeamLoadTransfer.Result.Rejected).issue
            Toast.makeText(context, context.getString(R.string.frame_secondary_solve_refused,
                secondaryBeams[blocked].id ?: 0, issue.secondaryBeamMessage(context.resources)), Toast.LENGTH_LONG).show()
            return
        }
        scope.launch(Dispatchers.IO) {
            try {
                val file = com.civileg.app.utils.FrameDxfExporter.generateFrameDxf(
                    context = context,
                    nodes = nodes,
                    members = members,
                    nodalLoads = nodalLoads,
                    memberLoads = drawingMemberLoads,
                    slabs = slabs,
                    dimensions = dimensions,
                    layers = com.civileg.app.domain.modeler.ModelerLayerVisibility
                        .fromMask(com.civileg.app.domain.modeler.ModelerLayerVisibility.ALL)
                )
                withContext(Dispatchers.Main) { shareFile(context, file, "application/dxf") }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** The card for one member: the design result if the engine produced one, and the member itself either way, so a
     *  member that has not been solved still opens and says so. */
    fun memberCardFor(memberId: Int): FrameMemberCardModel? {
        val member = members.firstOrNull { it.id == memberId } ?: return null
        return FrameMemberCardModel(
            member = member,
            concrete = concreteResults.firstOrNull { it.memberId == memberId },
            steel = steelResults.firstOrNull { it.memberId == memberId }
        )
    }

    fun handleTap(tap: FrameCanvasTap) {
        // The popup is a chooser, not a panel: the first stroke on the canvas is the user drawing, so it closes.
        if (showTools) showTools = false
        when (tool) {
            FrameCanvasTool.Pan -> Unit
            FrameCanvasTool.Select -> {
                when {
                    tap.nodeId != null -> viewModel.selectNode(tap.nodeId)
                    // A tap on a member opens that member's card: the drawing is where a member lives, and its card
                    // is how it is read. It costs no height until it is asked for.
                    tap.memberId != null -> {
                        viewModel.selectMember(tap.memberId)
                        expandedCard = memberCardFor(tap.memberId)
                    }
                    else -> viewModel.clearSelection()
                }
            }
            FrameCanvasTool.Move -> when {
                tap.nodeId != null -> viewModel.selectNode(tap.nodeId)
                tap.memberId != null -> expandedCard = memberCardFor(tap.memberId)
            }
            FrameCanvasTool.Member -> if (memberModeTap(tap) == MemberModeTap.OpenCard) {
                // A member already drawn, with no node under the tap: the user is asking to read that member, so its
                // card opens and nothing is placed. Chain drawing from a node and drawing on empty canvas are
                // untouched - see FrameWorkspaceTapRules.
                tap.memberId?.let { expandedCard = memberCardFor(it) }
            } else {
                // A joint at a coordinate another joint already holds is refused by the model, and the refusal is what
                // the page shows. Nothing is chained here, so a refused tap leaves the pending start where it was.
                val target = tap.nodeId ?: viewModel.addNode(snap(tap.worldX), snap(tap.worldY))
                val start = pendingNodeId
                if (target == null) {
                    Unit
                } else if (start == null) {
                    pendingNodeId = target
                } else if (start != target) {
                    val section = if (newMaterial == FrameMaterialType.Concrete) {
                        if (newMemberType == FrameMemberType.Column) ConcreteSectionProps(300.0, 300.0)
                        else ConcreteSectionProps(250.0, 500.0)
                    } else null
                    viewModel.addMember(
                        nodeI = start,
                        nodeJ = target,
                        materialType = newMaterial,
                        memberType = newMemberType,
                        concreteSection = section,
                        steelSectionName = if (newMaterial == FrameMaterialType.Steel) steelDefaultSection else null
                    )
                    pendingNodeId = target
                }
            }
            FrameCanvasTool.Support -> when {
                tap.nodeId != null -> viewModel.setNodeSupport(tap.nodeId, supportChoice)
                tap.memberId != null -> expandedCard = memberCardFor(tap.memberId)
            }
            FrameCanvasTool.Hinge -> if (tap.memberId != null) {
                hingeTarget = members.firstOrNull { it.id == tap.memberId }
            }
            FrameCanvasTool.Section -> if (tap.memberId != null) {
                sectionTarget = members.firstOrNull { it.id == tap.memberId }
            }
            FrameCanvasTool.Load -> when {
                tap.nodeId != null -> loadTargetNode = tap.nodeId
                tap.memberId != null -> loadTargetMember = tap.memberId
            }
            FrameCanvasTool.Erase -> when {
                tap.memberId != null -> viewModel.removeMember(tap.memberId)
                tap.nodeId != null -> viewModel.removeNode(tap.nodeId)
            }
        }
    }

    // The bay and storey numbers are counts of distinct joint coordinates, so a model whose joints all sit at one
    // point has one line on each axis and no bay and no storey at all. "1 بحور · 1 طوابق" there described a frame
    // that does not exist. The counts are of the bays between lines, not of the lines themselves.
    val bayStorey = if (geometry.axes.size >= 2 && geometry.levels.size >= 2) {
        t(
            "${geometry.axes.size - 1} بحور · ${geometry.levels.size - 1} طوابق",
            "${geometry.axes.size - 1} bays · ${geometry.levels.size - 1} storeys"
        )
    } else {
        t("لا بحر ولا طابق بعد", "no bay or storey yet")
    }
    val summary = bayStorey + " · " + t(
        "${nodes.size} عقدة · ${members.size} عضو · كود ${codeName(settingsVal.designCode)}",
        "${nodes.size} joints · ${members.size} members · ${codeName(settingsVal.designCode)} code"
    )
    val noExtentHint = stringResource(R.string.frame_canvas_no_extent)

    Box(modifier = Modifier.fillMaxSize().background(PageBackground)) {
        Scaffold(
            containerColor = PageBackground,
            topBar = {
                // The bar is a plain row rather than a TopAppBar, so the page's one action keeps its own size
                // whatever the title is doing. With the title in the title slot, a long Arabic title pushed the Solve
                // pill off the measured width on a phone, and the control was in the tree but not on the glass.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AccentBlue)
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = FrameCanvasColors.onDark
                        )
                    }
                    AppText(
                        text = stringResource(R.string.frame_title),
                        color = FrameCanvasColors.onDark,
                        fontWeight = FontWeight.Bold,
                        fontSize = FrameCanvasType.appBar,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    )
                    IconButton(onClick = { showTables = true }) {
                        Icon(
                            Icons.Default.TableChart,
                            contentDescription = stringResource(R.string.frame_tab_results),
                            tint = FrameCanvasColors.onDark
                        )
                    }
                    IconButton(onClick = { showMoreMenu = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.frame_more_actions),
                            tint = FrameCanvasColors.onDark
                        )
                    }
                    // One clickable node carrying the label: a press and a label on separate nodes is a control a
                    // screen reader and a device test both have to guess at.
                    Button(
                        onClick = { viewModel.solveFrame() },
                        enabled = nodes.size >= 2 && members.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FrameCanvasColors.accentDeep,
                            contentColor = FrameCanvasColors.onDark,
                            disabledContainerColor = FrameCanvasColors.accentDeep.copy(alpha = 0.55f),
                            disabledContentColor = FrameCanvasColors.onDark.copy(alpha = 0.7f)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .height(38.dp)
                            .padding(end = 4.dp)
                            // The page's solve control, by tag: a device case proves the frames route opened the
                            // page it is supposed to open by pressing the control the page exists for, not by
                            // matching the title it happens to print.
                            .testTag("frame_solve")
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        AppText(
                            text = stringResource(R.string.frame_solve),
                            color = FrameCanvasColors.onDark,
                            fontSize = FrameCanvasType.subtitle,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                        DropdownMenuItem(
                            text = { AppText(t("المدخلات والجداول", "Inputs and tables")) },
                            onClick = { showMoreMenu = false; showDataPanel = true }
                        )
                        DropdownMenuItem(
                            text = { AppText(t("حفظ", "Save")) },
                            onClick = { showMoreMenu = false; showSaveDialog = true }
                        )
                        DropdownMenuItem(
                            text = { AppText(t("فتح", "Open")) },
                            onClick = { showMoreMenu = false; showOpenDialog = true }
                        )
                        DropdownMenuItem(
                            text = { AppText(t("تراجع", "Undo")) },
                            onClick = { showMoreMenu = false; viewModel.undo() }
                        )
                        DropdownMenuItem(
                            text = { AppText(t("إعادة", "Redo")) },
                            onClick = { showMoreMenu = false; viewModel.redo() }
                        )
                        DropdownMenuItem(
                            text = { AppText(stringResource(R.string.frame_export_pdf)) },
                            modifier = Modifier.testTag("frame_export_pdf_menu"),
                            onClick = { showMoreMenu = false; exportPdf() }
                        )
                        DropdownMenuItem(
                            text = { AppText(stringResource(R.string.frame_export_csv)) },
                            modifier = Modifier.testTag("frame_export_csv_menu"),
                            onClick = { showMoreMenu = false; exportCsv() }
                        )
                        DropdownMenuItem(
                            text = { AppText(stringResource(R.string.frame_export_dxf)) },
                            modifier = Modifier.testTag("frame_export_dxf_menu"),
                            onClick = { showMoreMenu = false; exportDxf() }
                        )
                    }
                }
            }
        ) { padding ->
            Column(modifier = Modifier.padding(padding).fillMaxSize()) {
                // No results band. The strip that used to sit here read "results appear after the solve" at zero
                // results and a row of member cards after them; either way it took the drawing's height, and on this
                // page the drawing is the page. Results are opened from the app bar's results button, or from the
                // canvas's own result chip once a solve has produced something to read.
                //
                // The canvas takes every pixel the header leaves, and the popup measures against that box rather
                // than against the screen: it is the drawing's room, not the window's.
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .background(CanvasCard, RoundedCornerShape(18.dp))
                ) {
                    if (viewMode == 0) {
                        FrameWorkspaceCanvas(
                            nodes = nodes,
                            members = members,
                            nodalLoads = nodalLoads,
                            memberLoads = drawingMemberLoads,
                            result = result,
                            diagramMode = diagramMode,
                            selectedMemberId = selectedMemberId,
                            selectedNodeIds = selectedNodeIds,
                            tool = tool,
                            pendingNodeId = pendingNodeId,
                            viewport = viewport,
                            onViewportChange = { viewport = it },
                            onTap = { handleTap(it) },
                            fitRequest = fitRequest,
                            noExtentHint = noExtentHint
                        )
                    } else {
                        FrameDrawingCanvas(
                            nodes = nodes,
                            members = members,
                            memberLoads = drawingMemberLoads,
                            nodalLoads = nodalLoads,
                            result = result,
                            diagramType = when (diagramMode) {
                                FrameDiagramMode.Moment -> DiagramType.BMD
                                FrameDiagramMode.Shear -> DiagramType.SFD
                                else -> DiagramType.AFD
                            },
                            selectedMemberId = selectedMemberId,
                            onMemberTap = { viewModel.setSelectedMember(it) },
                            viewMode = viewMode,
                            frameView = FrameViewType.BMD
                        )
                    }
                    // The start panel is the page's door at zero members. Its primary button starts a free placement
                    // and dismisses the panel, so the two template cards are shortcuts beside that door rather than
                    // the only way in.
                    if (nodes.isEmpty() && !startPanelDismissed) {
                        FrameStartPanel(
                            onPortal = {
                                viewModel.loadSimplePortalFrame(
                                    FrameTemplates.PORTAL_SPAN_M,
                                    FrameTemplates.PORTAL_HEIGHT_M,
                                    FrameTemplates.PORTAL_UDL_KN_M
                                )
                            },
                            onTwoStory = {
                                viewModel.loadTwoStoryFrame(
                                    FrameTemplates.TWO_STORY_SPAN_M,
                                    FrameTemplates.TWO_STORY_LOWER_HEIGHT_M,
                                    FrameTemplates.TWO_STORY_UPPER_HEIGHT_M,
                                    FrameTemplates.TWO_STORY_UDL_KN_M
                                )
                            },
                            placementTestTag = "frame_member_placement",
                            onStartPlacement = {
                                tool = FrameCanvasTool.Member
                                pendingNodeId = null
                                startPanelDismissed = true
                            },
                            statusLine = t("كود التصميم: ", "Design code: ") + codeName(settingsVal.designCode) +
                                t(" · العرض: ", " · View: ") + frameViewLabels()[viewMode.coerceIn(0, 3)],
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    FrameCanvasOverlay(
                        summary = summary,
                        hint = if (solved) null else t(
                            "ابدأ بمفصل ← مسند ← عضو",
                            "Start with joint → support → member"
                        ),
                        viewMode = viewMode,
                        onViewModeChange = { viewMode = it; viewModel.setDrawingViewMode(it) },
                        diagramMode = diagramMode,
                        onDiagramModeChange = {
                            diagramMode = it
                            when (it) {
                                FrameDiagramMode.Moment -> viewModel.setDiagramType(DiagramType.BMD)
                                FrameDiagramMode.Shear -> viewModel.setDiagramType(DiagramType.SFD)
                                FrameDiagramMode.Axial -> viewModel.setDiagramType(DiagramType.AFD)
                                FrameDiagramMode.Deflection -> Unit
                            }
                        },
                        maxValue = if (solved && diagramMode != FrameDiagramMode.Deflection) {
                            maxDiagramValue(result, members, diagramMode)
                        } else null,
                        zoomPercent = if (viewport.scale > 0f) viewport.scale / 60f else 1f,
                        onZoomIn = { viewport = zoomViewport(viewport, 1.35f) },
                        onZoomOut = { viewport = zoomViewport(viewport, 1f / 1.35f) },
                        onZoomReset = { fitRequest++ },
                        showTools = showTools,
                        onToggleTools = { showTools = !showTools },
                        showResultChip = solved,
                        onOpenResults = { showTables = true },
                        showStatusChips = !(nodes.isEmpty() && !startPanelDismissed),
                        selectionBar = {
                            FrameSelectionBar(
                                members = members,
                                nodes = nodes,
                                result = result,
                                selectedMemberId = selectedMemberId,
                                selectedNodeIds = selectedNodeIds,
                                geometry = geometry
                            )
                        }
                    )
                    if (showTools) {
                        FrameToolsPopup(
                            tool = tool,
                            onToolChange = { tool = it; if (it != FrameCanvasTool.Member) pendingNodeId = null },
                            designCode = settingsVal.designCode,
                            onDesignCodeChange = { viewModel.updateDesignCode(it) },
                            material = newMaterial,
                            onMaterialChange = { newMaterial = it },
                            memberType = newMemberType,
                            onMemberTypeChange = { newMemberType = it },
                            support = supportChoice,
                            onSupportChange = { supportChoice = it },
                            onCopyStorey = { copySelectionOneStoreyUp(viewModel, nodes, members, geometry) },
                            onDismiss = { showTools = false },
                            maxPopupHeight = (maxHeight - 70.dp).coerceAtLeast(180.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 10.dp, bottom = 62.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        if (showTables) {
            FrameTablesSheet(
                result = result,
                nodes = nodes,
                members = members,
                summary = summary,
                combinationLabel = selectedCombination?.let { t("التوافيق: $it", "Combination: $it") }
                    ?: t("الحل الأساسي", "Base solve"),
                onDismiss = { showTables = false }
            )
        }

        val expanded = expandedCard
        if (expanded != null) {
            FrameMemberExpandedCard(
                card = expanded,
                nodes = nodes,
                onDismiss = { expandedCard = null }
            )
        }

        if (showDataPanel) {
            FrameDataPanel(
                viewModel = viewModel,
                nodes = nodes,
                members = members,
                nodalLoads = nodalLoads,
                memberLoads = memberLoads,
                slabs = slabs,
                dimensions = dimensions,
                settings = settingsVal,
                result = result,
                concreteResults = concreteResults,
                steelResults = steelResults,
                selectedMemberId = selectedMemberId,
                selectedTab = dataPanelTab,
                onTabChange = { dataPanelTab = it },
                onExportPdf = { exportPdf() },
                onExportCsv = { exportCsv() },
                onExportDxf = { exportDxf() },
                onDismiss = { showDataPanel = false }
            )
        }

        if (showSaveDialog) {
            FrameSaveDesignDialog(
                projects = projects,
                initialProjectId = projectId,
                defaultName = "Frame ${savedFrameDesigns.size + 1}",
                onDismiss = { showSaveDialog = false },
                onSave = { projectIdValue, name ->
                    showSaveDialog = false
                    viewModel.saveFrameDesign(projectIdValue, name)
                }
            )
        }
        if (showOpenDialog) {
            FrameOpenDesignDialog(
                designs = if (projectId > 0) savedFrameDesigns.filter { it.projectId == projectId } else savedFrameDesigns,
                projects = projects,
                onDismiss = { showOpenDialog = false },
                onOpen = { designId ->
                    showOpenDialog = false
                    viewModel.loadFrameDesign(designId)
                }
            )
        }

        if (validationIssues.isNotEmpty()) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.clearValidationIssues() },
                title = { AppText(t("تحقق من المدخلات", "Check the inputs")) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        validationIssues.forEachIndexed { index, issue ->
                            AppText("${index + 1}. ${issue.message}", fontSize = FrameCanvasType.value, modifier = Modifier.padding(vertical = 3.dp))
                        }
                    }
                },
                confirmButton = {
                    AppText(
                        text = t("حسناً", "OK"),
                        color = AccentBlue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { viewModel.clearValidationIssues() }
                            .padding(10.dp)
                    )
                }
            )
        }

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(FrameCanvasColors.scrim.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = FrameCanvasColors.onDark)
            }
        }

        loadTargetNode?.let { nodeId ->
            NodalLoadDialog(
                nodeId = nodeId,
                onDismiss = { loadTargetNode = null },
                onConfirm = { fx, fy, mz, loadCase ->
                    viewModel.addNodalLoad(nodeId, fx, fy, mz, loadCase)
                    loadTargetNode = null
                }
            )
        }
        loadTargetMember?.let { memberId ->
            MemberLoadDialog(
                memberId = memberId,
                onDismiss = { loadTargetMember = null },
                onAddSecondary = if (members.any { it.id == memberId && it.memberType == FrameMemberType.Beam }) {
                    { loadTargetMember = null; secondaryTargetMember = memberId }
                } else null,
                onConfirm = { type, value, position, loadCase ->
                    viewModel.addMemberLoad(memberId, type, value, position, loadCase)
                    loadTargetMember = null
                }
            )
        }
        secondaryTargetMember?.let { memberId ->
            SecondaryBeamEditor(
                TransverseSecondaryBeam(memberId = memberId), nodes, members, settingsVal.designCode, viewModel,
                onDismiss = { secondaryTargetMember = null }
            )
        }
        hingeTarget?.let { member ->
            HingeDialog(
                member = member,
                onDismiss = { hingeTarget = null },
                onConfirm = { releaseI, releaseJ ->
                    viewModel.updateMemberReleases(member.id, releaseI, releaseJ)
                    hingeTarget = null
                }
            )
        }
        sectionTarget?.let { member ->
            MemberPropertiesDialog(
                member = member,
                memberLengthM = member.getLength(nodes),
                onDismiss = { sectionTarget = null },
                onSave = { updated ->
                    viewModel.updateMember(updated)
                    sectionTarget = null
                }
            )
        }
    }
}

private fun codeName(code: DesignCode): String = when (code) {
    DesignCode.ECP -> t("مصري", "Egyptian")
    DesignCode.ACI -> t("أمريكي", "American")
    DesignCode.SBC -> t("سعودي", "Saudi")
}

private fun zoomViewport(viewport: ModelerViewport, factor: Float): ModelerViewport =
    viewport.copy(scale = (viewport.scale * factor).coerceIn(2f, 30000f))

private fun maxDiagramValue(
    result: FrameAnalysisResult?,
    members: List<FrameMember>,
    mode: FrameDiagramMode
): Pair<Double, Int>? {
    if (result == null) return null
    var best: Pair<Double, Int>? = null
    for (diagram in result.memberDiagrams) {
        val points = when (mode) {
            FrameDiagramMode.Moment -> diagram.momentDiagram
            FrameDiagramMode.Shear -> diagram.shearDiagram
            FrameDiagramMode.Axial -> diagram.axialDiagram
            FrameDiagramMode.Deflection -> emptyList()
        }
        for (point in points) {
            if (best == null || abs(point.value) > abs(best.first)) {
                best = point.value to diagram.memberId
            }
        }
    }
    return best
}

/** Duplicates the selected members one storey up, so a repeated floor does not have to be drawn again. */
private fun copySelectionOneStoreyUp(
    viewModel: FrameAnalysisViewModel,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    geometry: FrameGeometry
) {
    val selectedMemberIds = viewModel.selectedMemberIds.value.orEmpty()
    val selectedNodeIds = viewModel.selectedNodeIds.value.orEmpty()
    if (selectedMemberIds.isEmpty()) return
    val storeyHeight = storeyHeightOf(geometry)
    if (storeyHeight <= 1e-6) return
    val map = HashMap<Int, Int>()
    for (member in members.filter { it.id in selectedMemberIds }) {
        val ni = nodes.firstOrNull { it.id == member.nodeI } ?: continue
        val nj = nodes.firstOrNull { it.id == member.nodeJ } ?: continue
        for (node in listOf(ni, nj)) {
            if (map.containsKey(node.id)) continue
            val existing = nodes.firstOrNull {
                abs(it.x - node.x) < 1e-6 && abs(it.y - (node.y + storeyHeight)) < 1e-6
            }
            map[node.id] = existing?.id ?: viewModel.addNode(node.x, node.y + storeyHeight) ?: continue
        }
        val newI = map[ni.id] ?: continue
        val newJ = map[nj.id] ?: continue
        viewModel.addMember(
            nodeI = newI,
            nodeJ = newJ,
            materialType = member.materialType,
            memberType = member.memberType,
            concreteSection = member.concreteSection,
            steelSectionName = member.steelSectionName
        )
    }
    if (selectedNodeIds.isNotEmpty()) {
        viewModel.setSelection(map.values.toSet(), emptySet())
    }
}

private fun storeyHeightOf(geometry: FrameGeometry): Double {
    if (geometry.levels.size < 2) return 0.0
    var smallest = Double.MAX_VALUE
    for (index in 1 until geometry.levels.size) {
        val delta = geometry.levels[index] - geometry.levels[index - 1]
        if (delta > 1e-6 && delta < smallest) smallest = delta
    }
    return if (smallest == Double.MAX_VALUE) 0.0 else smallest
}

// ============================================================================
// Canvas chrome: context chip, view chip, diagram chips, maximum, zoom, tools
// ============================================================================

/** The drawing views in the order the overlay's menu lists them: one list, so the collapsed status line inside the
 *  start panel and the menu cannot name a different view. */
private fun frameViewLabels(): List<String> = listOf(
    t("الإطار", "Frame"),
    t("قطاع طولي", "Longitudinal section"),
    t("قطاع عرضي", "Cross section"),
    t("مسقط أفقي", "Plan")
)

@Composable
private fun FrameCanvasOverlay(
    summary: String,
    hint: String?,
    viewMode: Int,
    onViewModeChange: (Int) -> Unit,
    diagramMode: FrameDiagramMode,
    onDiagramModeChange: (FrameDiagramMode) -> Unit,
    maxValue: Pair<Double, Int>?,
    zoomPercent: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    showTools: Boolean,
    onToggleTools: () -> Unit,
    /** True once a solve has produced a result: the canvas row then carries a Results chip, which is the way back to
     *  the last result that costs no height when there is nothing to read. */
    showResultChip: Boolean = false,
    onOpenResults: () -> Unit = {},
    /** The summary, view and hint chips are readouts of a model. While the start panel is up they would float over
     *  its first card and its Create button, so they collapse into the panel's own status line instead. */
    showStatusChips: Boolean = true,
    selectionBar: @Composable () -> Unit
) {
    var viewMenu by remember { mutableStateOf(false) }
    val views = frameViewLabels()
    val modes = listOf(
        FrameDiagramMode.Moment to "M",
        FrameDiagramMode.Shear to "V",
        FrameDiagramMode.Axial to "N",
        FrameDiagramMode.Deflection to t("ترخيم", "Deformation")
    )
    val unit = when (diagramMode) {
        FrameDiagramMode.Moment -> "kN·m"
        FrameDiagramMode.Shear, FrameDiagramMode.Axial -> "kN"
        FrameDiagramMode.Deflection -> ""
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (showStatusChips) Column(modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                // The model summary carries a stable description of its own. It is drawn only when a model exists, so it
                // is the page's positive statement that there is one - the tool hint beside it is drawn on an unsolved
                // page whether or not anything has been drawn yet, so it can never stand for that.
                val summaryLabel = stringResource(R.string.frame_model_summary)
                Surface(
                    color = ChipBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder),
                    modifier = Modifier.semantics { contentDescription = summaryLabel }
                ) {
                    AppText(
                        text = summary,
                        color = ChipText,
                        fontSize = FrameCanvasType.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 150.dp)
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((mode, label) in modes) {
                        val selected = diagramMode == mode
                        Surface(
                            modifier = Modifier
                                .height(28.dp)
                                .clickable { onDiagramModeChange(mode) },
                            color = if (selected) AccentBlue else ChipBackground,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AppText(
                                    text = label,
                                    color = if (selected) FrameCanvasColors.onDark else ChipText,
                                    fontSize = FrameCanvasType.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Surface(
                        modifier = Modifier
                            .height(26.dp)
                            .clickable { viewMenu = true },
                        color = ChipBackground,
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppText(
                                text = t("العرض: ", "View: ") + views[viewMode.coerceIn(0, 3)] + " ▾",
                                color = ChipText,
                                fontSize = FrameCanvasType.label,
                                maxLines = 1
                            )
                        }
                    }
                    DropdownMenu(expanded = viewMenu, onDismissRequest = { viewMenu = false }) {
                        views.forEachIndexed { index, label ->
                            DropdownMenuItem(
                                text = { AppText(label, fontSize = FrameCanvasType.value) },
                                onClick = { viewMenu = false; onViewModeChange(index) }
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (maxValue != null) {
                    // The page's own statement that a result exists, as a tag and not only as a number: maxValue is
                    // passed in only when the page is solved (see the call site above, which guards it on `solved`),
                    // so this node is drawn exactly when there is a result to show. A device case that wants to know
                    // whether the solve produced anything waits on this rather than on wording, and rather than on
                    // FrameMemberCardStrip's tags - that composable has no call site and its tags cannot appear.
                    AppText(
                        text = t("أقصى قيمة ", "Maximum ") + String.format(Locale.ROOT, "%.1f", maxValue.first) +
                            if (unit.isBlank()) "" else " $unit",
                        color = ChipText,
                        fontSize = FrameCanvasType.caption,
                        maxLines = 1,
                        modifier = Modifier.testTag("frame_results_ready")
                    )
                }
            }
            if (hint != null) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = ChipBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                ) {
                    AppText(
                        text = hint,
                        color = ChipText,
                        fontSize = FrameCanvasType.caption,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        Column(modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp)) {
            selectionBar()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier
                        .size(30.dp)
                        .clickable { onZoomOut() },
                    color = ChipBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Remove, contentDescription = t("تصغير", "Zoom out"), tint = ChipText, modifier = Modifier.size(15.dp))
                    }
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    modifier = Modifier
                        .size(30.dp)
                        .clickable { onZoomIn() },
                    color = ChipBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, contentDescription = t("تكبير", "Zoom in"), tint = ChipText, modifier = Modifier.size(15.dp))
                    }
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    modifier = Modifier
                        .height(30.dp)
                        .clickable { onZoomReset() },
                    color = ChipBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AppText(
                            text = if (zoomPercent >= 1.45f) "×${String.format(Locale.ROOT, "%.1f", zoomPercent)}" else "1:1",
                            color = ChipText,
                            fontSize = FrameCanvasType.label,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (showResultChip) {
                    Surface(
                        modifier = Modifier
                            .height(30.dp)
                            .clickable { onOpenResults() },
                        color = ChipBackground,
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppText(
                                text = t("النتائج", "Results"),
                                color = ChipText,
                                fontSize = FrameCanvasType.label,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                }
                if (zoomPercent < 1.45f) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LegendDot(t("خرسانة", "Concrete"), FrameCanvasColors.memberConcrete)
                        LegendDot(t("ستيل", "Steel"), FrameCanvasColors.memberSteel)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Surface(
                    modifier = Modifier
                        .size(42.dp)
                        .clickable { onToggleTools() },
                    color = if (showTools) AccentBlue else FrameCanvasColors.accentDeep,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.GridOn, contentDescription = t("الأدوات", "Tools"), tint = FrameCanvasColors.onDark, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(6.dp).background(color, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(3.dp))
        AppText(text = label, color = ChipText, fontSize = FrameCanvasType.micro, maxLines = 1)
    }
}

/** The bar under the canvas: the tapped member with its storey and type, or a joint with its own result. */
@Composable
private fun FrameSelectionBar(
    members: List<FrameMember>,
    nodes: List<FrameNode>,
    result: FrameAnalysisResult?,
    selectedMemberId: Int?,
    selectedNodeIds: Set<Int>,
    geometry: FrameGeometry
) {
    val member = members.firstOrNull { it.id == selectedMemberId }
    val node = nodes.firstOrNull { it.id == selectedNodeIds.singleOrNull() }
    if (member == null && node == null) return
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        color = ChipBackground,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
            if (member != null) {
                val ni = nodes.firstOrNull { it.id == member.nodeI }
                val nj = nodes.firstOrNull { it.id == member.nodeJ }
                val storey = storeyIndex(listOfNotNull(ni?.y, nj?.y).minOrNull() ?: 0.0, geometry.levels)
                val kind = when (member.memberType) {
                    FrameMemberType.Column -> t("عمود", "Column")
                    FrameMemberType.Brace -> t("مائل", "Brace")
                    else -> t("كمرة", "Beam")
                }
                val forces = result?.memberEndForces?.firstOrNull { it.memberId == member.id }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp).background(FrameCanvasColors.amber, RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(5.dp))
                    AppText(
                        text = frameMemberDisplayName(member) + " · " + kind + " · " + t("طابق $storey", "storey $storey"),
                        color = FrameCanvasColors.onDark,
                        fontSize = FrameCanvasType.label,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Spacer(Modifier.weight(1f))
                    AppText(
                        text = when (member.materialType) {
                            FrameMaterialType.Steel -> t("ستيل", "Steel")
                            else -> t("خرسانة", "Concrete")
                        },
                        color = ChipText,
                        fontSize = FrameCanvasType.caption,
                        maxLines = 1
                    )
                }
                AppText(
                    text = if (forces == null) {
                        t("القوى الداخلية تظهر بعد الحل", "Internal forces appear after the solve")
                    } else {
                        "N ${fmt(forces.fi_x)} / ${fmt(forces.fj_x)} · V ${fmt(forces.fi_y)} / ${fmt(forces.fj_y)} · " +
                            "M ${fmt(forces.mi_z)} / ${fmt(forces.mj_z)} kN·m"
                    },
                    color = ChipText,
                    fontSize = FrameCanvasType.micro,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            } else if (node != null) {
                val nodeResult = result?.nodeResults?.firstOrNull { it.nodeId == node.id }
                val storey = storeyIndex(node.y, geometry.levels)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp).background(FrameCanvasColors.amber, RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(5.dp))
                    AppText(
                        text = "J${node.id} · " + node.support.displayName + " · " + t("طابق $storey", "storey $storey"),
                        color = FrameCanvasColors.onDark,
                        fontSize = FrameCanvasType.label,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Spacer(Modifier.weight(1f))
                    AppText(text = t("عقدة", "Joint"), color = ChipText, fontSize = FrameCanvasType.caption)
                }
                AppText(
                    text = if (nodeResult == null) {
                        t("الإزاحات وردود الأفعال تظهر بعد الحل", "Displacements and reactions appear after the solve")
                    } else {
                        "dx ${fmt(nodeResult.dx * 1000.0)} mm · dy ${fmt(nodeResult.dy * 1000.0)} mm · θ ${fmt4(nodeResult.rz)} rad" +
                            " · Rx ${fmt(nodeResult.reactionFx)} · Ry ${fmt(nodeResult.reactionFy)} · M ${fmt(nodeResult.reactionMz)}"
                    },
                    color = ChipText,
                    fontSize = FrameCanvasType.micro,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
        }
    }
}

private fun fmt(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

private fun fmt4(value: Double): String = String.format(Locale.ROOT, "%.4f", value)

// ============================================================================
// The popup tool icon: eight tools, the design code and the new member material
// ============================================================================

@Composable
private fun FrameToolsPopup(
    tool: FrameCanvasTool,
    onToolChange: (FrameCanvasTool) -> Unit,
    designCode: DesignCode,
    onDesignCodeChange: (DesignCode) -> Unit,
    material: FrameMaterialType,
    onMaterialChange: (FrameMaterialType) -> Unit,
    memberType: FrameMemberType,
    onMemberTypeChange: (FrameMemberType) -> Unit,
    support: SupportType,
    onSupportChange: (SupportType) -> Unit,
    onCopyStorey: () -> Unit,
    onDismiss: () -> Unit,
    /** The height this popup may take: the canvas box's own height less the gap it keeps from the bottom edge. */
    maxPopupHeight: Dp,
    modifier: Modifier = Modifier
) {
    // The tiles carry their names only. The app's icon set resolves a fixed list of glyphs, and a tool the user cannot
    // see the name of is worse than a tool without a picture.
    val tools = listOf(
        FrameCanvasTool.Move to t("تحريك", "Move"),
        FrameCanvasTool.Select to t("تحديد", "Select"),
        FrameCanvasTool.Support to t("مسند", "Support"),
        FrameCanvasTool.Hinge to t("مفصل", "Hinge"),
        FrameCanvasTool.Section to t("مقطع", "Section"),
        FrameCanvasTool.Member to t("عضو", "Member"),
        FrameCanvasTool.Erase to t("حذف", "Delete"),
        FrameCanvasTool.Load to t("حمل", "Load")
    )
    // The popup hangs off the canvas, and the canvas is only the height the header and the results strip leave. Its
    // content is taller than that on a phone, and a Column inside a Surface is cut at the Surface's edge: the last
    // rows - the new member type and the material/member-type tiles - were drawn past the cut and could not be
    // reached. Bounded by the height it is given and scrolled inside it, every row is reachable at any height; when
    // the content fits, a scroll container measures to its content and nothing changes.
    Surface(
        modifier = modifier.widthIn(max = 230.dp).heightIn(max = maxPopupHeight),
        color = FrameCanvasColors.popup,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    text = t("الأدوات", "Tools"),
                    color = ChipText,
                    fontSize = FrameCanvasType.body,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Default.Close,
                    contentDescription = t("إغلاق", "Close"),
                    tint = ChipText,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onDismiss() }
                )
            }
            Spacer(Modifier.height(6.dp))
            for (row in tools.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((candidate, label) in row) {
                        val selected = tool == candidate
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clickable { onToolChange(candidate) },
                            color = if (selected) AccentBlue else FrameCanvasColors.raised,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AppText(
                                    text = label,
                                    color = if (selected) FrameCanvasColors.onDark else ChipText,
                                    fontSize = FrameCanvasType.caption,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            AppText(
                text = t("كود التصميم", "Design code"),
                color = ChipText,
                fontSize = FrameCanvasType.caption,
                modifier = Modifier.padding(top = 2.dp, bottom = 3.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (code in DesignCode.entries) {
                    val selected = designCode == code
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clickable { onDesignCodeChange(code) },
                        color = if (selected) AccentBlue else FrameCanvasColors.raised,
                        shape = RoundedCornerShape(7.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AppText(
                                text = codeName(code),
                                color = if (selected) FrameCanvasColors.onDark else ChipText,
                                fontSize = FrameCanvasType.caption,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            AppText(
                text = t("نوع العضو الجديد", "New member type"),
                color = ChipText,
                fontSize = FrameCanvasType.caption,
                modifier = Modifier.padding(top = 6.dp, bottom = 3.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (candidate in listOf(FrameMaterialType.Concrete, FrameMaterialType.Steel)) {
                    val selected = material == candidate
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clickable { onMaterialChange(candidate) },
                        color = if (selected) AccentBlue else FrameCanvasColors.raised,
                        shape = RoundedCornerShape(7.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AppText(
                                text = if (candidate == FrameMaterialType.Concrete) t("خرسانة", "Concrete") else t("ستيل", "Steel"),
                                color = if (selected) FrameCanvasColors.onDark else ChipText,
                                fontSize = FrameCanvasType.caption,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (candidate in listOf(FrameMemberType.Column, FrameMemberType.Beam, FrameMemberType.Brace)) {
                    val selected = memberType == candidate
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(24.dp)
                            .clickable { onMemberTypeChange(candidate) },
                        color = if (selected) FrameCanvasColors.accentMuted else FrameCanvasColors.raised,
                        shape = RoundedCornerShape(7.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AppText(
                                text = when (candidate) {
                                    FrameMemberType.Column -> t("عمود", "Column")
                                    FrameMemberType.Beam -> t("كمرة", "Beam")
                                    else -> t("مائل", "Brace")
                                },
                                color = if (selected) FrameCanvasColors.onDark else ChipText,
                                fontSize = FrameCanvasType.micro,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (tool == FrameCanvasTool.Support) {
                Spacer(Modifier.height(6.dp))
                AppText(
                    text = t("نوع المسند", "Support type"),
                    color = ChipText,
                    fontSize = FrameCanvasType.caption,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (candidate in listOf(SupportType.Pin, SupportType.Fixed, SupportType.Roller)) {
                        val selected = support == candidate
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(24.dp)
                                .clickable { onSupportChange(candidate) },
                            color = if (selected) FrameCanvasColors.accentMuted else FrameCanvasColors.raised,
                            shape = RoundedCornerShape(7.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AppText(
                                    text = candidate.displayName,
                                    color = if (selected) FrameCanvasColors.onDark else ChipText,
                                    fontSize = FrameCanvasType.micro,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clickable { onCopyStorey() },
                color = FrameCanvasColors.raised,
                shape = RoundedCornerShape(7.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, ChipBorder)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AppText(
                        text = t("نسخ التحديد طابقاً لأعلى", "Copy selection one storey up"),
                        color = ChipText,
                        fontSize = FrameCanvasType.micro,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// ============================================================================
// The data panel: the model tables, the design results and the exports
// ============================================================================

@Composable
private fun FrameDataPanel(
    viewModel: FrameAnalysisViewModel,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    nodalLoads: List<com.civileg.app.domain.entities.NodalLoad>,
    memberLoads: List<com.civileg.app.domain.entities.MemberLoad>,
    slabs: List<com.civileg.app.domain.entities.SlabPanel>,
    dimensions: List<com.civileg.app.domain.entities.Dimension>,
    settings: FrameAnalysisSettings,
    result: FrameAnalysisResult?,
    concreteResults: List<com.civileg.app.domain.entities.ConcreteMemberDesignResult>,
    steelResults: List<com.civileg.app.domain.entities.SteelMemberDesignResult>,
    selectedMemberId: Int?,
    selectedTab: Int,
    onTabChange: (Int) -> Unit,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onExportDxf: () -> Unit,
    onDismiss: () -> Unit
) {
    val tabs = listOf(
        t("العقد", "Joints"),
        t("الأعضاء", "Members"),
        t("الحمولات", "Loads"),
        t("النتائج", "Results")
    )
    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AccentBlue)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = t("إغلاق", "Close"),
                    tint = FrameCanvasColors.onDark,
                    modifier = Modifier
                        .size(20.dp)
                        .testTag("frame_data_panel_close")
                        .clickable { onDismiss() }
                )
                Spacer(Modifier.width(10.dp))
                AppText(
                    text = t("المدخلات والجداول", "Inputs and tables"),
                    color = FrameCanvasColors.onDark,
                    fontSize = FrameCanvasType.subtitleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { index, label ->
                    val selected = selectedTab == index
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clickable { onTabChange(index) },
                        color = if (selected) AccentBlue else FrameCanvasColors.lightChip,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AppText(
                                text = label,
                                color = if (selected) FrameCanvasColors.onDark else FrameCanvasColors.lightChipText,
                                fontSize = FrameCanvasType.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> NodesTab(nodes, members, viewModel)
                    1 -> MembersTab(nodes, members, settings, viewModel)
                    2 -> LoadsTab(nodes, members, nodalLoads, memberLoads, viewModel)
                    else -> ResultsTab(
                        result = result,
                        concreteResults = concreteResults,
                        steelResults = steelResults,
                        selectedMemberId = selectedMemberId,
                        nodes = nodes,
                        members = members,
                        combinations = settings.loadCombinations,
                        settings = settings,
                        onJointTypeChange = { viewModel.setJointLoadingType(it) },
                        onBracingChange = { viewModel.setColumnBracing(it) },
                        onBracingChangeMinor = { viewModel.setColumnBracingMinor(it) },
                        onOutOfPlaneHeChange = { id, he -> viewModel.setMemberOutOfPlaneHe(id, he) }
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExportChip(stringResource(R.string.frame_export_pdf), { onExportPdf() }, testTag = "frame_export_pdf_chip")
                ExportChip(stringResource(R.string.frame_export_csv), { onExportCsv() }, testTag = "frame_export_csv_chip")
                ExportChip(stringResource(R.string.frame_export_dxf), { onExportDxf() }, testTag = "frame_export_dxf_chip")
            }
        }
    }
}

@Composable
private fun RowScope.ExportChip(label: String, onClick: () -> Unit, testTag: String? = null) {
    Surface(
        modifier = Modifier
            .weight(1f)
            .height(34.dp)
            .clickable { onClick() }
            .then(testTag?.let { Modifier.testTag(it) } ?: Modifier),
        color = FrameCanvasColors.lightChip,
        shape = RoundedCornerShape(8.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            AppText(text = label, color = FrameCanvasColors.lightChipText, fontSize = FrameCanvasType.body, fontWeight = FontWeight.Bold)
        }
    }
}

private fun shareFile(context: android.content.Context, file: java.io.File, mime: String) {
    val uri = androidx.core.content.FileProvider.getUriForFile(
        context, "${context.packageName}.provider", file
    )
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = mime
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(android.content.Intent.createChooser(intent, null))
}
