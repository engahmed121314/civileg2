package com.civileg.app.ui.compose.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import com.civileg.app.ui.compose.components.WrappingChipRow
import kotlin.math.sqrt
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.db.Design
import com.civileg.app.db.DesignType
import com.civileg.app.db.Project
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.SteelFrameDesign
import com.civileg.app.domain.calculations.JointClassifier
import com.civileg.app.domain.calculations.sbc.SbcCh18MemberLimits
import com.civileg.app.domain.calculations.sbc.SbcCh18StrongColumn
import com.civileg.app.domain.calculations.sbc.SbcCh18JointShear
import com.civileg.app.domain.calculations.sbc.ConfinementNoteArabic
import com.civileg.app.domain.calculations.sbc.ConfinementSentenceArabic
import com.civileg.app.domain.calculations.sbc.StrongColumnSentenceArabic
import com.civileg.app.domain.calculations.sbc.SbcCh18Confinement
import com.civileg.app.domain.calculations.MemberTypeClassifier
import com.civileg.app.domain.calculations.SlendernessClassifier
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.steel.SteelCodeEdition
import com.civileg.app.ui.compose.components.drawings.FrameRebarSectionDrawing
import com.civileg.app.ui.compose.components.drawings.FrameSteelSectionDrawing
import com.civileg.app.ui.compose.components.drawings.SteelSectionDrawing
import com.civileg.app.utils.SteelTables
import com.civileg.app.ui.theme.CivilEngineerTheme
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.theme.ThemeColors
import com.civileg.app.ui.compose.components.AppCollapsedNotes
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.domain.frameview.FrameDesignBasis
import com.civileg.app.domain.frameview.FrameResultCsv
import com.civileg.app.domain.frameview.FrameResultViews
import com.civileg.app.domain.frameview.FrameTemplates
import com.civileg.app.domain.frameview.FrameViewType
import com.civileg.app.viewmodel.DiagramType
import com.civileg.app.viewmodel.FrameAnalysisViewModel
import com.civileg.app.viewmodel.FrameDesignNotice
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.utils.FrameAnalysisPdfExporter
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/** Shared action blue of the frame editor (one token instead of three raw literals, R13). */
private val FrameActionBlue = Color(0xFF1565C0)

/**
 * Frame Analysis and Design Screen (2D Frames).
 * Allows creating nodes, members, loads, solving the frame, and viewing diagrams and results.
 *
 * @param viewModel The view model managing frame state and calculations.
 * @param onNavigateBack Callback invoked when navigating back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrameAnalysisScreen(
    viewModel: FrameAnalysisViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateBack: () -> Unit = {}
) {
    val nodes by viewModel.nodes.observeAsState(emptyList())
    val members by viewModel.members.observeAsState(emptyList())
    val nodalLoads by viewModel.nodalLoads.observeAsState(emptyList())
    val memberLoads by viewModel.memberLoads.observeAsState(emptyList())
    val settingsVal by viewModel.settings.observeAsState(FrameAnalysisSettings())
    val steelFyVal by viewModel.steelFy.observeAsState(355.0)
    // Every surface reads the displayed result: the base solve, or the combination chosen in the selector.
    val result by viewModel.displayResult.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val errorMsg by viewModel.errorMessage.observeAsState()
    val validationIssues by viewModel.validationIssues.observeAsState(emptyList())
    val designNotice by viewModel.designNotice.observeAsState()
    val modelLoadVersion by viewModel.modelLoadVersion.observeAsState(0)
    val diagramType by viewModel.activeDiagramType.observeAsState(DiagramType.BMD)
    // The view pill row: the diagram views the canvas can draw today. REACT and CHECK join this row when their surfaces
    // exist, so the row never offers a view that would paint nothing.
    val resultViews = remember {
        listOf(
            FrameViewType.BMD,
            FrameViewType.SHEAR,
            FrameViewType.AXIAL,
            FrameViewType.DEFORM,
            FrameViewType.REACT,
            FrameViewType.CHECK
        )
    }
    var activeResultView by remember { mutableStateOf(FrameViewType.BMD) }
    // Hoisted so the BMD/SFD/AFD chips are shown only where diagrams are actually drawn (view tab).
    var editorMode by rememberSaveable { mutableIntStateOf(0) }
    val selectedMemberId by viewModel.selectedMemberId.observeAsState()
    // The frames page's own member card, opened by a tap on a member on the drawing. It reads the member and the two
    // design results this page already observes, so nothing is translated and no second copy of the card exists.
    var expandedCard by remember { mutableStateOf<FrameMemberCardModel?>(null) }
    val concreteResults by viewModel.concreteResults.observeAsState(emptyList())
    val steelResults by viewModel.steelResults.observeAsState(emptyList())
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    val allDesigns by projectViewModel.allDesigns.observeAsState(emptyList())
    val savedFrameDesigns = remember(allDesigns) {
        allDesigns.filter { it.type == DesignType.FRAME_ANALYSIS }
    }
    val context = LocalContext.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var showSaveDesignDialog by remember { mutableStateOf(false) }
    var showOpenDesignDialog by remember { mutableStateOf(false) }
    val defaultDesignName = stringResource(R.string.frame_default_design_name)
    val savedMessage = stringResource(R.string.frame_design_saved)
    val loadedMessage = stringResource(R.string.frame_design_loaded)
    val draftNotRestoredMessage = stringResource(R.string.frame_draft_not_restored)
    LaunchedEffect(designNotice) {
        when (designNotice) {
            FrameDesignNotice.SAVED -> Toast.makeText(context, savedMessage, Toast.LENGTH_SHORT).show()
            FrameDesignNotice.LOADED -> Toast.makeText(context, loadedMessage, Toast.LENGTH_SHORT).show()
            FrameDesignNotice.DRAFT_NOT_RESTORED ->
                Toast.makeText(context, draftNotRestoredMessage, Toast.LENGTH_LONG).show()
            null -> Unit
        }
        if (designNotice != null) viewModel.clearDesignNotice()
    }
    val tabs = listOf(
        stringResource(R.string.frame_tab_drawing),
        stringResource(R.string.frame_tab_nodes),
        stringResource(R.string.frame_tab_members),
        stringResource(R.string.frame_tab_loads),
        stringResource(R.string.frame_tab_results)
    )

    // Show errors
    LaunchedEffect(errorMsg) {
        errorMsg?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    // A refused model edit, said in the page's own language: this screen holds the joints tab and the modeler tab, so
    // both of the paths that can be refused are under this effect.
    val modelNotice by viewModel.modelNotice.observeAsState()
    val duplicateJointFmt = stringResource(R.string.frame_notice_duplicate_joint)
    val zeroLengthMemberMsg = stringResource(R.string.frame_notice_zero_length_member)
    LaunchedEffect(modelNotice) {
        modelNotice?.let { notice ->
            val text = when (notice) {
                is FrameAnalysisViewModel.ModelNotice.DuplicateJoint ->
                    String.format(java.util.Locale.ROOT, duplicateJointFmt, notice.existingId)
                FrameAnalysisViewModel.ModelNotice.ZeroLengthMember -> zeroLengthMemberMsg
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            viewModel.clearModelNotice()
        }
    }

    /** The card for one member: its design result if the engine produced one, and the member itself either way. */
    fun memberCardFor(memberId: Int): FrameMemberCardModel? {
        val member = members.firstOrNull { it.id == memberId } ?: return null
        return FrameMemberCardModel(
            member = member,
            concrete = concreteResults.firstOrNull { it.memberId == memberId },
            steel = steelResults.firstOrNull { it.memberId == memberId }
        )
    }

    val pillScope = rememberCoroutineScope()
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
        topBar = {
          Column {
            TopAppBar(
                title = {
                    AppText(
                        text = stringResource(R.string.frame_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF1565C0),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
            FramePillBar(
                canRun = nodes.size >= 2 && members.isNotEmpty(),
                hasResults = result?.hasResults == true,
                onRun = { viewModel.solveFrame() },
                onSave = { showSaveDesignDialog = true },
                onOpen = { showOpenDesignDialog = true },
                onTemplatePortal = {
                    viewModel.loadSimplePortalFrame(
                        FrameTemplates.PORTAL_SPAN_M,
                        FrameTemplates.PORTAL_HEIGHT_M,
                        FrameTemplates.PORTAL_UDL_KN_M
                    )
                },
                onTemplateTwoStory = {
                    viewModel.loadTwoStoryFrame(
                        FrameTemplates.TWO_STORY_SPAN_M,
                        FrameTemplates.TWO_STORY_LOWER_HEIGHT_M,
                        FrameTemplates.TWO_STORY_UPPER_HEIGHT_M,
                        FrameTemplates.TWO_STORY_UDL_KN_M
                    )
                },
                onClearAll = { viewModel.clearAll() },
                onExportPdf = {
                    val scope = pillScope
                                val inputs = viewModel.getStoredInputs()
                                // What the page is showing, captured before the coroutine starts.
                                val shown = result ?: inputs.result
                                scope.launch(Dispatchers.IO) {
                                    try {
                                        val file = FrameAnalysisPdfExporter.generateFrameAnalysisPdf(
                                            context, inputs.nodes, inputs.members, inputs.nodalLoads,
                                            inputs.memberLoads, inputs.settings, shown,
                                            inputs.slabs, inputs.sceneView, concreteResults
                                        )
                                        withContext(Dispatchers.Main) {
                                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                                context, "${context.packageName}.provider", file
                                            )
                                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "application/pdf"
                                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, context.getString(R.string.frame_share_report)))
                                        }
                                    } catch (e: Exception) {
                                        withContext(Dispatchers.Main) { Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show() }
                                    }
                                }
                },
                onExportCsv = {
                    val scope = pillScope
                    val inputs = viewModel.getStoredInputs()
                    val view = activeResultView
                    // The same values the screen prints, so the file follows the combination the page is showing.
                    val shown = result ?: inputs.result
                    scope.launch(Dispatchers.IO) {
                        try {
                            val csv = FrameResultCsv.of(
                                FrameResultViews.build(shown, view, members = inputs.members)
                            )
                            val file = java.io.File(context.cacheDir, "frames-${view.name.lowercase()}.csv")
                            file.writeText(csv)
                            withContext(Dispatchers.Main) {
                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                    context, "${context.packageName}.provider", file
                                )
                                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, context.getString(R.string.frame_share_csv)))
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) { Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show() }
                        }
                    }
                }
            )
          }
        },
        bottomBar = {
            // Diagram type selector (shown on Drawing tab when results exist)
            if (result?.hasResults == true && selectedTab == 0 && editorMode == 1) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (type in resultViews) {
                            val isSelected = activeResultView == type
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    activeResultView = type
                                    // Keep the view model's diagram selection in step so the PDF and the sheet agree.
                                    when (type) {
                                        FrameViewType.BMD -> viewModel.setDiagramType(DiagramType.BMD)
                                        FrameViewType.SHEAR -> viewModel.setDiagramType(DiagramType.SFD)
                                        FrameViewType.AXIAL -> viewModel.setDiagramType(DiagramType.AFD)
                                        else -> Unit
                                    }
                                },
                                label = {
                                    AppText(
                                        text = type.name,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = when (type) {
                                        FrameViewType.BMD -> Color(0xFF2196F3)
                                        FrameViewType.SHEAR -> Color(0xFF4CAF50)
                                        FrameViewType.AXIAL -> Color(0xFFFF9800)
                                        FrameViewType.DEFORM -> Color(0xFF7E57C2)
                                        FrameViewType.REACT -> Color(0xFF00897B)
                                        FrameViewType.CHECK -> Color(0xFF6D4C41)
                                    },
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            // Tab Row — Scrollable to prevent any tab from disappearing or truncating
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF1565C0).copy(alpha = 0.1f),
                contentColor = Color(0xFF1565C0),
                edgePadding = 0.dp
            ) {
                for ((index, title) in tabs.withIndex()) {
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { AppText(title, fontSize = 13.sp, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal) }
                    )
                }
            }

            // Tab Content
            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> DrawingTab(
                        modifier = Modifier.fillMaxSize(),
                        nodes, members, memberLoads, nodalLoads, result, diagramType, selectedMemberId, modelLoadVersion, viewModel,
                        activeResultView = activeResultView,
                        editorMode = editorMode, onEditorModeChange = { editorMode = it },
                        onMemberTap = { memberId ->
                            viewModel.setSelectedMember(memberId)
                            expandedCard = memberCardFor(memberId)
                        }
                    )
                    1 -> NodesTab(nodes, members, viewModel)
                    2 -> MembersTab(nodes, members, settingsVal, viewModel)
                    3 -> LoadsTab(nodes, members, nodalLoads, memberLoads, viewModel)
                    4 -> ResultsTab(result, concreteResults, steelResults, selectedMemberId, viewModel)
                }
                // The member card over the page content: the frames page's card, unchanged, so a member can be read
                // here the way it is read there. A tap still selects the member for the results tab as well.
                val expanded = expandedCard
                if (expanded != null) {
                    FrameMemberExpandedCard(
                        card = expanded,
                        nodes = nodes,
                        onDismiss = { expandedCard = null }
                    )
                }
            }
        }
    }
    if (showSaveDesignDialog) {
        FrameSaveDesignDialog(
            projects = projects,
            initialProjectId = projectId,
            defaultName = "$defaultDesignName ${savedFrameDesigns.size + 1}",
            onDismiss = { showSaveDesignDialog = false },
            onSave = { projectId, name ->
                showSaveDesignDialog = false
                viewModel.saveFrameDesign(projectId, name)
            },
            onSaveAsNew = { projectId, name ->
                showSaveDesignDialog = false
                viewModel.saveFrameDesignAsNew(projectId, name)
            }
        )
    }
    if (showOpenDesignDialog) {
        FrameOpenDesignDialog(
            designs = if (projectId > 0) savedFrameDesigns.filter { it.projectId == projectId } else savedFrameDesigns,
            projects = projects,
            onDismiss = { showOpenDesignDialog = false },
            onOpen = { designId ->
                showOpenDesignDialog = false
                viewModel.loadFrameDesign(designId)
            }
        )
    }
    if (validationIssues.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.clearValidationIssues() },
            title = { AppText(stringResource(R.string.frame_validation_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    validationIssues.forEachIndexed { index, issue ->
                        AppText(
                            "${index + 1}. ${issue.message}",
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            },
            confirmButton = {
                AppButton(
                    label = stringResource(R.string.frame_validation_ok),
                    onClick = { viewModel.clearValidationIssues() },
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        )
    }
    if (isLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.3f)),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = Color.White)
        }
    }
  }
}

// ============================================================================
// Save / Open dialogs
// ============================================================================
@Composable
internal fun FrameSaveDesignDialog(
    projects: List<Project>,
    defaultName: String,
    initialProjectId: Long,
    onDismiss: () -> Unit,
    onSave: (projectId: Long, name: String) -> Unit,
    /** Null on a caller that offers one save only; the second button appears when a caller can write a new record. */
    onSaveAsNew: ((projectId: Long, name: String) -> Unit)? = null
) {
    var name by rememberSaveable { mutableStateOf(defaultName) }
    // Only a project the caller opened this page for is preselected; otherwise the user must choose.
    var selectedProjectId by rememberSaveable { mutableStateOf(initialProjectId.coerceAtLeast(0L)) }
    var projectMenuExpanded by remember { mutableStateOf(false) }
    val selectedProject = projects.firstOrNull { it.id == selectedProjectId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(stringResource(R.string.frame_save_design)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (projects.isEmpty()) {
                    AppText(
                        stringResource(R.string.frame_no_projects_for_save),
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Box {
                        AppButton(
                            label = selectedProject?.name ?: stringResource(R.string.frame_save_project),
                            onClick = { projectMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            style = AppButtonStyle.Outline
                        )
                        DropdownMenu(
                            expanded = projectMenuExpanded,
                            onDismissRequest = { projectMenuExpanded = false }
                        ) {
                            for (project in projects) {
                                DropdownMenuItem(
                                    text = { AppText(project.name) },
                                    onClick = {
                                        selectedProjectId = project.id
                                        projectMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { AppText(stringResource(R.string.frame_save_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // The only way to keep the saved frame and add a second one: a plain Save replaces the record this
                // page wrote or opened last, so without this button a second frame is unreachable. Same label as the
                // slab dialog's, so one action has one text across the app.
                if (onSaveAsNew != null) {
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        enabled = name.isNotBlank() && projects.any { it.id == selectedProjectId },
                        onClick = { onSaveAsNew(selectedProjectId, name.trim()) },
                        style = AppButtonStyle.Text,
                        fillMaxWidth = false
                    )
                }
                AppButton(
                    label = stringResource(R.string.save),
                    enabled = name.isNotBlank() && projects.any { it.id == selectedProjectId },
                    onClick = { onSave(selectedProjectId, name.trim()) },
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        },
        dismissButton = {
            AppButton(
                label = stringResource(R.string.cancel),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

@Composable
internal fun FrameOpenDesignDialog(
    designs: List<Design>,
    projects: List<Project>,
    onDismiss: () -> Unit,
    onOpen: (designId: Long) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(stringResource(R.string.frame_open_design)) },
        text = {
            if (designs.isEmpty()) {
                AppText(stringResource(R.string.frame_no_saved_designs))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(designs, key = { it.id }) { design ->
                        val projectName = projects.firstOrNull { it.id == design.projectId }?.name
                        ListItem(
                            headlineContent = {
                                AppText(design.name, fontWeight = FontWeight.SemiBold)
                            },
                            supportingContent = {
                                AppText(
                                    buildString {
                                        append(dateFormat.format(design.createdAt))
                                        if (!projectName.isNullOrBlank()) append(" • $projectName")
                                        append(" • ${design.codeUsed}")
                                    },
                                    fontSize = 12.sp
                                )
                            },
                            leadingContent = {
                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                            },
                            modifier = Modifier.clickable { onOpen(design.id) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            AppButton(
                label = stringResource(R.string.cancel),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

// ============================================================================
// Tab 0: Drawing
// ============================================================================
@Composable
private fun DrawingTab(
    modifier: Modifier = Modifier,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    memberLoads: List<MemberLoad>,
    nodalLoads: List<NodalLoad>,
    result: FrameAnalysisResult?,
    diagramType: DiagramType,
    selectedMemberId: Int?,
    modelLoadVersion: Int,
    viewModel: FrameAnalysisViewModel,
    activeResultView: FrameViewType = FrameViewType.BMD,
    editorMode: Int,
    onEditorModeChange: (Int) -> Unit,
    onMemberTap: (Int) -> Unit = {}
) {
    var viewMode by remember { mutableIntStateOf(0) }
    val slabs by viewModel.slabs.observeAsState(emptyList())
    // FIX: Sync local viewMode with ViewModel so it survives tab switches
    val vmViewMode by viewModel.drawingViewMode.observeAsState(0)
    LaunchedEffect(vmViewMode) { viewMode = vmViewMode }
    val settingsVal by viewModel.settings.observeAsState(FrameAnalysisSettings())
    val steelFyVal by viewModel.steelFy.observeAsState(355.0)
    val viewModes = listOf(
        stringResource(R.string.frame_view_frame_en) to stringResource(R.string.frame_view_frame_ar),
        stringResource(R.string.frame_view_long_section_en) to stringResource(R.string.frame_view_long_section_ar),
        stringResource(R.string.frame_view_cross_section_en) to stringResource(R.string.frame_view_cross_section_ar),
        stringResource(R.string.frame_view_plan_en) to stringResource(R.string.frame_view_plan_ar)
    )

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = Color(0xFFF5F7FA)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = editorMode == 0,
                    onClick = { onEditorModeChange(0) },
                    label = { AppText(stringResource(R.string.frame_modeler_tab), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF1565C0),
                        selectedLabelColor = Color.White
                    )
                )
                Spacer(modifier = Modifier.width(6.dp))
                FilterChip(
                    selected = editorMode == 1,
                    onClick = { onEditorModeChange(1) },
                    label = { AppText(stringResource(R.string.frame_modeler_view_tab), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF1565C0),
                        selectedLabelColor = Color.White
                    )
                )
                Spacer(modifier = Modifier.weight(1f))
                AppText(
                    text = stringResource(R.string.frame_modeler_short_hint),
                    fontSize = 9.sp,
                    color = Color.Gray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (editorMode == 0) {
            FrameModelerTab(
                modifier = Modifier.fillMaxSize(),
                nodes = nodes,
                members = members,
                nodalLoads = nodalLoads,
                memberLoads = memberLoads,
                slabs = slabs,

                externalFitRequest = modelLoadVersion,
                viewModel = viewModel
            )
            return@Column
        }

        // Design Code & Steel Fy selector
        Surface(
            color = Color(0xFFE3F2FD),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // The label and the steel grade take one line, and the code chips take the next one at full width.
                // Sharing a line put three chips in the width left between the label and the grade, which wrapped
                // them onto three rows on a phone: the selector grew by about 250 dp, the canvas below it lost that
                // height, and the start panel's template cards were cut off the bottom of the canvas.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppText(stringResource(R.string.frame_design_code_label), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0))
                    Spacer(modifier = Modifier.weight(1f))
                    AppText("fy=${String.format(java.util.Locale.ROOT, "%.0f", steelFyVal)} MPa", fontSize = 11.sp, color = Color.Gray)
                }
                WrappingChipRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 2.dp)
                ) {
                    for (code in DesignCode.entries) {
                        FilterChip(
                            selected = settingsVal.designCode == code,
                            onClick = { viewModel.updateDesignCode(code) },
                            label = { AppText(code.displayName, fontSize = 11.sp) },
                            modifier = Modifier.padding(end = 4.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF1565C0),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                // One chip, two materials: the selection runs a concrete code and a steel code, so the page names
                // both instead of leaving the engineer to infer which steel code came with the chip.
                AppText(
                    stringResource(
                        R.string.frame_design_code_pair,
                        when (settingsVal.designCode) {
                            DesignCode.ECP -> "ECP 203"
                            DesignCode.ACI -> "ACI 318"
                            DesignCode.SBC -> "SBC 304"
                        },
                        SteelCodeEdition.of(settingsVal.designCode)
                    ),
                    fontSize = 11.sp,
                    color = Color(0xFF1565C0),
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
                )
                // Chapter 18 scope. Both are inputs, so they sit with the frame's other settings and are reachable
                // before a solve: the engineer designates the frame, and nothing here infers the designation from the
                // member types or from the SBC 301 seismic system. Both default to not designated and no system,
                // which checks nothing.
                // The label takes its own line and the chips take the next one at full width. Sharing a line gave the
                // flow only the width left between the label and the margin: on a phone the four chips wrapped onto a
                // second row, and the label - centred beside a two-row block - landed between the rows, so the block
                // read as a heading with a stray chip under it instead of one question with four answers.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 2.dp)
                ) {
                    AppText(
                        stringResource(R.string.frame_ch18_scope_label),
                        fontSize = AppFontSize.Small, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0)
                    )
                    WrappingChipRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                    ) {
                        FilterChip(
                            selected = settingsVal.isPartOfSfrs,
                            onClick = { viewModel.setSfrsDesignation(!settingsVal.isPartOfSfrs) },
                            label = { AppText(stringResource(R.string.frame_ch18_sfrs), fontSize = AppFontSize.Caption) },
                            modifier = Modifier.padding(end = 4.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF1565C0),
                                selectedLabelColor = Color.White
                            )
                        )
                        // Tapping the selected system chip clears it, so "no system" is reachable without a
                        // separate control.
                        for (code in listOf("C4", "C5", "C6")) {
                            FilterChip(
                                selected = settingsVal.seismicSystemCode == code,
                                onClick = {
                                    viewModel.setSeismicSystemCode(
                                        if (settingsVal.seismicSystemCode == code) "" else code
                                    )
                                },
                                label = { AppText(code, fontSize = AppFontSize.Caption) },
                                modifier = Modifier.padding(end = 4.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF1565C0),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
                AppText(
                    stringResource(R.string.frame_ch18_scope_note),
                    fontSize = AppFontSize.Tiny,
                    color = Color.Gray,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
                )
            }
        }

        // View mode selector
        Surface(
            color = Color(0xFF1565C0).copy(alpha = 0.1f),
            modifier = Modifier.fillMaxWidth()
        ) {
            ScrollableTabRow(
                selectedTabIndex = viewMode,
                containerColor = Color.Transparent,
                contentColor = Color(0xFF1565C0),
                edgePadding = 8.dp,
                divider = {}
            ) {
                viewModes.forEachIndexed { index, (en, ar) ->
                    Tab(
                        selected = viewMode == index,
                        onClick = {
                            viewMode = index
                            viewModel.setDrawingViewMode(index)
                        },
                        text = {
                            AppText(
                                if (com.civileg.app.ui.compose.components.common.isArabicUi()) ar else en,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            FrameDrawingCanvas(
                nodes = nodes,
                members = members,
                memberLoads = memberLoads,
                nodalLoads = nodalLoads,
                result = result,
                diagramType = diagramType,
                selectedMemberId = selectedMemberId,
                onMemberTap = { memberId ->
                    viewModel.setSelectedMember(memberId)
                    onMemberTap(memberId)
                },
                viewMode = viewMode,
                frameView = activeResultView
            )

            // Before a model exists the canvas has nothing to draw, so the start screen is what the user meets there.
            // No placement button on this page: its canvas is the read-only drawing view, with no tool that places a
            // member, so a door here would open onto nothing. The frames route does not open this screen either - it
            // opens FrameWorkspaceScreen, which owns the canvas tools, the exports and the member cards - and nothing
            // navigates here today. If this page is kept it belongs inside the workspace page as its analysis view,
            // not in place of it: routing here instead of there is what took the member tool off the page a user
            // reaches. Its panel offers the two template cards it can actually honour.
            if (nodes.isEmpty()) {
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
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Counters for the model on the canvas, drawn only once there is a model. While the canvas is empty both
            // counts are zero, the start panel already says there is no model, and this card sits in the same
            // top-start corner the panel's own title occupies, so on a short canvas it covered that title instead of
            // adding anything.
            if (nodes.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.9f))
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        AppText("${stringResource(R.string.frame_tab_nodes)}: ${nodes.size}  |  ${stringResource(R.string.frame_tab_members)}: ${members.size}", fontSize = 11.sp, color = Color.Gray)
                        if (result?.hasResults == true) {
                            AppText(
                                stringResource(R.string.frame_info_solved, memberLoads.size + nodalLoads.size),
                                fontSize = 11.sp, color = Color(0xFF1565C0), fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// Tab 1: Nodes
// ============================================================================
@Composable
internal fun NodesTab(
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    viewModel: FrameAnalysisViewModel
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingNode by remember { mutableStateOf<FrameNode?>(null) }
    var editX by remember { mutableStateOf("") }
    var editY by remember { mutableStateOf("") }
    var editSupport by remember { mutableStateOf(SupportType.Free) }
    var editTransCount by remember { mutableIntStateOf(0) }
    var editTransWidth by remember { mutableStateOf("") }
    var editTransDepth by remember { mutableStateOf("") }
    val jointSettings by viewModel.settings.observeAsState(FrameAnalysisSettings())

    Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppText(stringResource(R.string.frame_nodes_count, nodes.size), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            AppButton(
                label = stringResource(R.string.frame_add_node),
                onClick = {
                    editX = ""
                    editY = ""
                    editSupport = SupportType.Free
                    editTransCount = 0
                    editTransWidth = ""
                    editTransDepth = ""
                    editingNode = null
                    showAddDialog = true
                },
                fillMaxWidth = false,
                icon = Icons.Default.Add,
                containerOverride = FrameActionBlue,
                contentOverride = onColorFor(FrameActionBlue)
            )
        }

        if (nodes.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.AddLocation, contentDescription = null, modifier = Modifier.size(48.dp), tint = Color.Gray)
                    Spacer(modifier = Modifier.height(8.dp))
                    AppText(stringResource(R.string.frame_no_nodes), color = Color.Gray)
                    AppText(stringResource(R.string.frame_add_or_template), color = Color.Gray, fontSize = 12.sp)
                }
            }
            return@Column
        }

        // Node list header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFE3F2FD))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            AppText(stringResource(R.string.frame_node_id_header), modifier = Modifier.width(40.dp), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            AppText(stringResource(R.string.frame_x_m_header), modifier = Modifier.width(60.dp), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            AppText(stringResource(R.string.frame_y_m_header), modifier = Modifier.width(60.dp), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            AppText(stringResource(R.string.frame_support), modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            AppText("", modifier = Modifier.width(60.dp))
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(nodes, key = { it.id }) { node ->
                val isConnected = members.any { it.nodeI == node.id || it.nodeJ == node.id }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isConnected) Modifier else Modifier.background(Color(0xFFFFF8E1)))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppText("${node.id}", modifier = Modifier.width(40.dp), fontWeight = FontWeight.Bold)
                    AppText("${node.x}", modifier = Modifier.width(60.dp))
                    AppText("${node.y}", modifier = Modifier.width(60.dp))
                    AppText(node.support.displayName, modifier = Modifier.weight(1f), fontSize = 12.sp)
                    IconButton(onClick = {
                        editingNode = node
                        editX = node.x.toString()
                        editY = node.y.toString()
                        editSupport = node.support
                        val tb = jointSettings.jointTransverseBeams.firstOrNull { it.nodeId == node.id }
                        editTransCount = tb?.count ?: 0
                        editTransWidth = tb?.widthMm?.let { if (it > 0) it.toString() else "" } ?: ""
                        editTransDepth = tb?.depthMm?.let { if (it > 0) it.toString() else "" } ?: ""
                        showAddDialog = true
                    }) {
                        Icon(Icons.Default.Edit, stringResource(R.string.frame_edit), modifier = Modifier.size(18.dp), tint = Color(0xFF1565C0))
                    }
                }
                HorizontalDivider()
            }
        }
    }

    // Add/Edit Dialog
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { AppText(if (editingNode != null) stringResource(R.string.frame_edit_node) else stringResource(R.string.frame_add_node_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = editX, onValueChange = { editX = it },
                        label = { AppText(stringResource(R.string.frame_x_m)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editY, onValueChange = { editY = it },
                        label = { AppText(stringResource(R.string.frame_y_m)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    AppText(stringResource(R.string.frame_support_type), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    for (st in SupportType.entries) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(2.dp)) {
                            RadioButton(
                                selected = editSupport == st,
                                onClick = { editSupport = st }
                            )
                            AppText(st.displayName, fontSize = 13.sp)
                        }
                    }
                    if (editingNode != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        AppText(stringResource(R.string.frame_joint_transverse_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        AppText(stringResource(R.string.frame_joint_transverse_hint), fontSize = 11.sp, color = Color.Gray)
                        Row {
                            val labels = listOf(
                                R.string.frame_joint_transverse_none,
                                R.string.frame_joint_transverse_one,
                                R.string.frame_joint_transverse_both
                            )
                            for ((n, res) in labels.withIndex()) {
                                FilterChip(
                                    selected = editTransCount == n,
                                    onClick = { editTransCount = n },
                                    label = { AppText(stringResource(res), fontSize = 12.sp) },
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                        }
                        if (editTransCount > 0) {
                            OutlinedTextField(
                                value = editTransWidth, onValueChange = { editTransWidth = it },
                                label = { AppText(stringResource(R.string.frame_joint_transverse_width)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            // The depth is what lets the area rule run on a transverse beam. Left blank, the joint
                            // is judged on width and the result row says so.
                            OutlinedTextField(
                                value = editTransDepth, onValueChange = { editTransDepth = it },
                                label = { AppText(stringResource(R.string.frame_joint_transverse_depth)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        AppText(stringResource(R.string.frame_joint_face_note), fontSize = 11.sp, color = Color.Gray)
                    }
                }
            },
            confirmButton = {
                AppButton(
                    label = stringResource(R.string.save),
                    fillMaxWidth = false,
                    style = AppButtonStyle.Text,
                    onClick = {
                        val x = editX.toDoubleOrNull() ?: return@AppButton
                        val y = editY.toDoubleOrNull() ?: return@AppButton
                        if (editingNode != null) {
                            viewModel.updateNode(editingNode!!.id, x, y, editSupport)
                            viewModel.setJointTransverseBeams(
                                editingNode!!.id, editTransCount, editTransWidth.toDoubleOrNull() ?: 0.0,
                                editTransDepth.toDoubleOrNull() ?: 0.0
                            )
                            showAddDialog = false
                        } else {
                            // A joint at an occupied coordinate is refused by the model, which says why; the dialog
                            // stays open so the typed numbers are not lost.
                            if (viewModel.addNode(x, y, editSupport) != null) showAddDialog = false
                        }
                    }
                )
            },
            dismissButton = {
                AppButton(
                    label = stringResource(R.string.cancel),
                    onClick = { showAddDialog = false },
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        )
    }
}

// ============================================================================
// Tab 2: Members
// ============================================================================
/**
 * The out-of-plane buckling length a member editor field carries, in mm, or null when the field holds nothing usable.
 *
 * A steel member is saved only with this value: it is the only place the length is entered, and a steel column with no
 * buckling length has no slenderness to check - the design says NOT ASSESSED rather than printing a capacity that
 * reads as a pass. Zero, a negative number, a blank and anything that is not a number are all "not entered".
 */
internal fun steelBucklingLengthMm(text: String): Double? =
    text.trim().toDoubleOrNull()?.takeIf { it > 0.0 }

@Composable
internal fun MembersTab(
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    settings: FrameAnalysisSettings,
    viewModel: FrameAnalysisViewModel
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editNodeI by remember { mutableStateOf("") }
    var editNodeJ by remember { mutableStateOf("") }
    var editMaterial by remember { mutableStateOf(FrameMaterialType.Concrete) }
    var editMemberType by remember { mutableStateOf(FrameMemberType.Beam) }
    var editName by remember { mutableStateOf("") }
    var editWidth by remember { mutableStateOf("250") }
    var editDepth by remember { mutableStateOf("500") }
    var editFcu by remember { mutableStateOf("25") }
    var editFy by remember { mutableStateOf("400") }
    var editSteelSection by remember { mutableStateOf(SteelFrameDesign.AUTO_SECTION) }
    var steelSectionExpanded by remember { mutableStateOf(false) }
    // The out-of-plane buckling length of a steel member, kept as text like the other member inputs and required, not
    // optional with a hidden default: a steel column with no buckling length has no slenderness to check, and the
    // design prints NOT ASSESSED instead of a squash capacity that would read as a pass.
    var editOutOfPlaneHe by remember { mutableStateOf("") }
    var editOutOfPlaneHeMissing by remember { mutableStateOf(false) }
    val steelSections = remember { SteelTables.getAllSections() }
    var editingMemberId by remember { mutableStateOf<Int?>(null) }

    fun openMemberEditor(member: FrameMember) {
        editingMemberId = member.id
        editNodeI = member.nodeI.toString()
        editNodeJ = member.nodeJ.toString()
        editMaterial = member.materialType
        editMemberType = member.memberType
        editName = member.name
        val section = member.concreteSection
        editWidth = section?.width?.toString() ?: "250"
        editDepth = section?.depth?.toString() ?: "500"
        editFcu = section?.fcu?.toString() ?: "25"
        editFy = section?.fy?.toString() ?: "400"
        editSteelSection = member.steelSectionName
            ?.takeUnless { SteelFrameDesign.isAutoSection(it) }
            ?: SteelFrameDesign.AUTO_SECTION
        steelSectionExpanded = false
        editOutOfPlaneHe = member.outOfPlaneHeMm?.let { "%.0f".format(it) } ?: ""
        editOutOfPlaneHeMissing = false
        showAddDialog = true
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppText(stringResource(R.string.frame_members_count, members.size), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            AppButton(
                label = stringResource(R.string.frame_add_member),
                onClick = {
                    editNodeI = ""; editNodeJ = ""; editMaterial = FrameMaterialType.Concrete
                    editMemberType = FrameMemberType.Beam; editName = ""
                    editWidth = "250"; editDepth = "500"; editFcu = "25"; editFy = "400"
                    editSteelSection = SteelFrameDesign.AUTO_SECTION; editingMemberId = null
                    steelSectionExpanded = false
                    editOutOfPlaneHe = ""; editOutOfPlaneHeMissing = false
                    showAddDialog = true
                },
                fillMaxWidth = false,
                icon = Icons.Default.Add,
                containerOverride = FrameActionBlue,
                contentOverride = onColorFor(FrameActionBlue)
            )
        }

        if (members.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Straighten, null, modifier = Modifier.size(48.dp), tint = Color.Gray)
                    Spacer(modifier = Modifier.height(8.dp))
                    AppText(stringResource(R.string.frame_no_members), color = Color.Gray)
                }
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(members, key = { it.id }) { member ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (member.materialType == FrameMaterialType.Concrete)
                            Color(0xFFE3F2FD) else Color(0xFFFFF3E0)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            AppText("#${member.id} - ${member.name.ifEmpty { stringResource(R.string.frame_no_name) }}", fontWeight = FontWeight.Bold)
                            AppText(
                                "${stringResource(R.string.frame_member_format, member.nodeI, member.nodeJ)}  |  ${member.memberType.displayName}  |  ${member.materialType.displayName}",
                                fontSize = 11.sp, color = Color.Gray
                            )
                            if (member.materialType == FrameMaterialType.Concrete && member.concreteSection != null) {
                                AppText(
                                    "b=${member.concreteSection!!.width} h=${member.concreteSection!!.depth} f'c=${member.concreteSection!!.fcu}",
                                    fontSize = 10.sp, color = Color(0xFF1565C0)
                                )
                            } else if (member.materialType == FrameMaterialType.Steel) {
                                AppText(
                                    member.steelSectionName
                                        ?.takeUnless { SteelFrameDesign.isAutoSection(it) }
                                        ?: stringResource(R.string.frame_steel_section_auto),
                                    fontSize = 10.sp,
                                    color = Color(0xFFE65100)
                                )
                            }
                        }
                        IconButton(onClick = { openMemberEditor(member) }) {
                            Icon(Icons.Default.Edit, stringResource(R.string.frame_edit), tint = Color(0xFF1565C0), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { viewModel.removeMember(member.id) }) {
                            Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = Color.Red.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    // Add/Edit Member Dialog
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = {
                editingMemberId = null
                showAddDialog = false
            },
            title = { AppText(if (editingMemberId != null) stringResource(R.string.frame_edit_member) else stringResource(R.string.frame_add_member_title)) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        OutlinedTextField(
                            value = editNodeI, onValueChange = { editNodeI = it },
                            label = { AppText(stringResource(R.string.frame_node_i)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = editNodeJ, onValueChange = { editNodeJ = it },
                            label = { AppText(stringResource(R.string.frame_node_j)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(value = editName, onValueChange = { editName = it },
                            label = { AppText(stringResource(R.string.frame_member_name_hint)) }, modifier = Modifier.fillMaxWidth())
                    }
                    item {
                        AppText(stringResource(R.string.frame_material_type), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Row {
                            for (mt in FrameMaterialType.entries) {
                                FilterChip(
                                    selected = editMaterial == mt,
                                    onClick = { editMaterial = mt },
                                    label = { AppText(mt.displayName, fontSize = 12.sp) },
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                        }
                    }
                    item {
                        AppText(stringResource(R.string.frame_member_type), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Row {
                            for (mtype in FrameMemberType.entries) {
                                FilterChip(
                                    selected = editMemberType == mtype,
                                    onClick = { editMemberType = mtype },
                                    label = { AppText(mtype.displayName, fontSize = 12.sp) },
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                        }
                    }
                    if (editMaterial == FrameMaterialType.Concrete) {
                        item {
                            AppText(stringResource(R.string.frame_concrete_section_props), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = editWidth, onValueChange = { editWidth = it },
                                    label = { AppText(stringResource(R.string.frame_b_mm_label)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f))
                                OutlinedTextField(value = editDepth, onValueChange = { editDepth = it },
                                    label = { AppText(stringResource(R.string.frame_h_mm_label)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f))
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = editFcu, onValueChange = { editFcu = it },
                                    label = { AppText(stringResource(R.string.frame_fc_mpa_label)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f))
                                OutlinedTextField(value = editFy, onValueChange = { editFy = it },
                                    label = { AppText(stringResource(R.string.frame_fy_mpa_label)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        item {
                            val isAutoSection = SteelFrameDesign.isAutoSection(editSteelSection)
                            AppText(stringResource(R.string.frame_steel_section), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Box {
                                AppButton(
                                    label = if (isAutoSection) stringResource(R.string.frame_steel_section_auto) else editSteelSection,
                                    onClick = { steelSectionExpanded = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    style = AppButtonStyle.Outline,
                                    fontSize = 12.sp
                                )
                                DropdownMenu(
                                    expanded = steelSectionExpanded,
                                    onDismissRequest = { steelSectionExpanded = false },
                                    modifier = Modifier.heightIn(max = 300.dp)
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            AppText(
                                                stringResource(R.string.frame_steel_section_auto),
                                                fontSize = 11.sp
                                            )
                                        },
                                        onClick = {
                                            editSteelSection = SteelFrameDesign.AUTO_SECTION
                                            steelSectionExpanded = false
                                        }
                                    )
                                    for (section in steelSections) {
                                        DropdownMenuItem(
                                            text = {
                                                AppText(
                                                    "${section.name}  (${section.depth.toInt()}×${section.width.toInt()})",
                                                    fontSize = 11.sp
                                                )
                                            },
                                            onClick = {
                                                editSteelSection = section.name
                                                steelSectionExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            // Required on the steel path: the value goes to the member through the same setter the
                            // concrete slenderness card uses, so one field feeds every check that reads it.
                            OutlinedTextField(
                                value = editOutOfPlaneHe,
                                onValueChange = { editOutOfPlaneHe = it; editOutOfPlaneHeMissing = false },
                                label = { AppText(stringResource(R.string.frame_slender_out_of_plane_he_label)) },
                                singleLine = true,
                                isError = editOutOfPlaneHeMissing,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                ),
                                supportingText = {
                                    AppText(
                                        stringResource(
                                            if (editOutOfPlaneHeMissing) R.string.frame_member_he_required_missing
                                            else R.string.frame_member_he_required
                                        )
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item {
                            val isAutoSection = SteelFrameDesign.isAutoSection(editSteelSection)
                            if (isAutoSection) {
                                AppText(
                                    stringResource(R.string.frame_steel_section_auto_hint),
                                    fontSize = 9.sp,
                                    color = Color.Gray
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            SteelSectionDrawing(
                                sectionName = if (isAutoSection) "IPE 300" else editSteelSection,
                                memberLengthMm = run {
                                    val ni = nodes.find { it.id == editNodeI.toIntOrNull() }
                                    val nj = nodes.find { it.id == editNodeJ.toIntOrNull() }
                                    if (ni != null && nj != null) {
                                        (hypot(nj.x - ni.x, nj.y - ni.y) * 1000.0)
                                            .takeIf { it > 1.0 } ?: 6000.0
                                    } else 6000.0
                                },
                                memberType = editMemberType,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                AppButton(
                    label = stringResource(R.string.save),
                    fillMaxWidth = false,
                    style = AppButtonStyle.Text,
                    onClick = {
                        val nI = editNodeI.toIntOrNull() ?: return@AppButton
                        val nJ = editNodeJ.toIntOrNull() ?: return@AppButton
                        val concreteSec = if (editMaterial == FrameMaterialType.Concrete)
                            ConcreteSectionProps(
                                width = editWidth.toDoubleOrNull() ?: 250.0,
                                depth = editDepth.toDoubleOrNull() ?: 500.0,
                                fcu = editFcu.toDoubleOrNull() ?: 25.0,
                                fy = editFy.toDoubleOrNull() ?: 400.0
                            ) else null
                        val steelSectionChoice = if (
                            editMaterial == FrameMaterialType.Steel &&
                            !SteelFrameDesign.isAutoSection(editSteelSection)
                        ) {
                            editSteelSection.trim()
                        } else null
                        // A steel member is saved only with its buckling length: the field is the only place the
                        // value is entered, so saving without it would store a member the design can only refuse.
                        val outOfPlaneHe = steelBucklingLengthMm(editOutOfPlaneHe)
                        if (editMaterial == FrameMaterialType.Steel && outOfPlaneHe == null) {
                            editOutOfPlaneHeMissing = true
                            return@AppButton
                        }
                        if (editingMemberId != null) {
                            val existing = members.find { it.id == editingMemberId }
                            if (existing != null) {
                                viewModel.updateMember(existing.copy(
                                    nodeI = nI, nodeJ = nJ, materialType = editMaterial,
                                    memberType = editMemberType, concreteSection = concreteSec,
                                    steelSectionName = steelSectionChoice,
                                    name = editName
                                ))
                                if (editMaterial == FrameMaterialType.Steel) {
                                    viewModel.setMemberOutOfPlaneHe(existing.id, outOfPlaneHe)
                                }
                            }
                        } else {
                            val newMemberId = viewModel.addMember(
                                nI, nJ, editMaterial, editMemberType, concreteSec, steelSectionChoice, editName
                            )
                            // A refused member (two joints at one point) keeps the dialog open with what was typed in
                            // it; the page says why the member was not made.
                            if (newMemberId == null) return@AppButton
                            if (editMaterial == FrameMaterialType.Steel) {
                                viewModel.setMemberOutOfPlaneHe(newMemberId, outOfPlaneHe)
                            }
                        }
                        editingMemberId = null
                        showAddDialog = false
                    }
                )
            },
            dismissButton = {
                AppButton(
                    label = stringResource(R.string.cancel),
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false,
                    onClick = {
                        editingMemberId = null
                        showAddDialog = false
                    }
                )
            }
        )
    }
}

// ============================================================================
// Tab 3: Loads
// ============================================================================
@Composable
internal fun LoadsTab(
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    nodalLoads: List<NodalLoad>,
    memberLoads: List<MemberLoad>,
    viewModel: FrameAnalysisViewModel
) {
    var showNodalDialog by remember { mutableStateOf(false) }
    var showMemberDialog by remember { mutableStateOf(false) }
    var loadTabIndex by remember { mutableIntStateOf(0) }

    // Nodal load dialog state
    var nlNodeId by remember { mutableStateOf("") }
    var nlFx by remember { mutableStateOf("0") }
    var nlFy by remember { mutableStateOf("-10") }
    var nlMz by remember { mutableStateOf("0") }
    var nlCase by remember { mutableStateOf("DL") }
    var mlCase by remember { mutableStateOf("DL") }

    // Member load dialog state
    var mlMemberId by remember { mutableStateOf("") }
    var mlType by remember { mutableStateOf(MemberLoadType.UDL) }
    var mlValue by remember { mutableStateOf("20") }
    var mlPosition by remember { mutableStateOf("0") }

    Column(modifier = Modifier.fillMaxSize()) {
        // Tab for Nodal vs Member loads
        TabRow(
            selectedTabIndex = loadTabIndex,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Tab(selected = loadTabIndex == 0, onClick = { loadTabIndex = 0 }, text = { AppText(stringResource(R.string.frame_nodal_loads_tab)) })
            Tab(selected = loadTabIndex == 1, onClick = { loadTabIndex = 1 }, text = { AppText(stringResource(R.string.frame_member_loads_tab)) })
        }

        if (loadTabIndex == 0) {
            // Nodal loads
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                AppText(stringResource(R.string.frame_nodal_loads), fontWeight = FontWeight.Bold)
                AppButton(
                    label = stringResource(R.string.add),
                    onClick = { showNodalDialog = true },
                    fillMaxWidth = false,
                    icon = Icons.Default.Add,
                    containerOverride = FrameActionBlue,
                    contentOverride = onColorFor(FrameActionBlue)
                )
            }
            if (nodalLoads.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppText(stringResource(R.string.frame_no_nodal_loads), color = Color.Gray) }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(nodalLoads) { index, load ->
                        Card(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    AppText(stringResource(R.string.frame_node_label, load.nodeId), fontWeight = FontWeight.Bold)
                                    AppText("Fx=${load.fx}, Fy=${load.fy} kN, M=${load.mz} kN.m", fontSize = 11.sp, color = Color.Gray)
                                }
                                IconButton(onClick = { viewModel.removeNodalLoad(index) }) {
                                    Icon(Icons.Default.Close, null, tint = Color.Red, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Member loads
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                AppText(stringResource(R.string.frame_member_loads), fontWeight = FontWeight.Bold)
                AppButton(
                    label = stringResource(R.string.add),
                    onClick = { showMemberDialog = true },
                    fillMaxWidth = false,
                    icon = Icons.Default.Add,
                    containerOverride = FrameActionBlue,
                    contentOverride = onColorFor(FrameActionBlue)
                )
            }
            if (memberLoads.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppText(stringResource(R.string.frame_no_member_loads), color = Color.Gray) }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(memberLoads) { index, load ->
                        Card(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    val mName = members.find { it.id == load.memberId }?.name ?: stringResource(R.string.frame_tab_members, load.memberId)
                                    AppText(stringResource(R.string.frame_on_member, mName, load.memberId), fontWeight = FontWeight.Bold)
                                    AppText("${load.loadType.displayName}: ${load.value} kN/m", fontSize = 11.sp, color = Color.Gray)
                                }
                                IconButton(onClick = { viewModel.removeMemberLoad(index) }) {
                                    Icon(Icons.Default.Close, null, tint = Color.Red, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Nodal Load Dialog
    if (showNodalDialog) {
        AlertDialog(
            onDismissRequest = { showNodalDialog = false },
            title = { AppText(stringResource(R.string.frame_load_nodal_title)) },
            text = {
                Column {
                    OutlinedTextField(value = nlNodeId, onValueChange = { nlNodeId = it },
                        label = { AppText(stringResource(R.string.frame_load_node_id)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(value = nlFx, onValueChange = { nlFx = it },
                        label = { AppText(stringResource(R.string.frame_load_fx)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(value = nlFy, onValueChange = { nlFy = it },
                        label = { AppText(stringResource(R.string.frame_load_fy)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(value = nlMz, onValueChange = { nlMz = it },
                        label = { AppText(stringResource(R.string.frame_load_mz)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    AppText(stringResource(R.string.frame_load_case), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row {
                        for (lc in listOf("DL", "LL", "WL")) {
                            FilterChip(selected = nlCase == lc, onClick = { nlCase = lc },
                                label = { AppText(lc, fontSize = 11.sp) }, modifier = Modifier.padding(end = 4.dp))
                        }
                    }
                }
            },
            confirmButton = {
                AppButton(
                    label = stringResource(R.string.add),
                    fillMaxWidth = false,
                    style = AppButtonStyle.Text,
                    onClick = {
                        val nid = nlNodeId.toIntOrNull() ?: return@AppButton
                        viewModel.addNodalLoad(nid, nlFx.toDoubleOrNull() ?: 0.0, nlFy.toDoubleOrNull() ?: 0.0, nlMz.toDoubleOrNull() ?: 0.0, nlCase)
                        showNodalDialog = false
                    }
                )
            },
            dismissButton = {
                AppButton(
                    label = stringResource(R.string.cancel),
                    onClick = { showNodalDialog = false },
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        )
    }

    // Member Load Dialog
    if (showMemberDialog) {
        AlertDialog(
            onDismissRequest = { showMemberDialog = false },
            title = { AppText(stringResource(R.string.frame_load_member_title)) },
            text = {
                Column {
                    OutlinedTextField(value = mlMemberId, onValueChange = { mlMemberId = it },
                        label = { AppText(stringResource(R.string.frame_load_member_id)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    AppText(stringResource(R.string.frame_load_type), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row {
                        for (lt in MemberLoadType.entries) {
                            FilterChip(selected = mlType == lt, onClick = { mlType = lt },
                                label = { AppText(lt.displayName, fontSize = 11.sp) }, modifier = Modifier.padding(end = 4.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(value = mlValue, onValueChange = { mlValue = it },
                        label = { AppText(stringResource(R.string.frame_load_value)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    if (mlType != MemberLoadType.UDL) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(value = mlPosition, onValueChange = { mlPosition = it },
                            label = { AppText(stringResource(R.string.frame_load_position)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(4.dp))
                    AppText(stringResource(R.string.frame_load_case), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row {
                        for (lc in listOf("DL", "LL", "WL")) {
                            FilterChip(selected = mlCase == lc, onClick = { mlCase = lc },
                                label = { AppText(lc, fontSize = 11.sp) }, modifier = Modifier.padding(end = 4.dp))
                        }
                    }
                }
            },
            confirmButton = {
                AppButton(
                    label = stringResource(R.string.add),
                    fillMaxWidth = false,
                    style = AppButtonStyle.Text,
                    onClick = {
                        val mid = mlMemberId.toIntOrNull() ?: return@AppButton
                        viewModel.addMemberLoad(mid, mlType, mlValue.toDoubleOrNull() ?: 0.0, mlPosition.toDoubleOrNull() ?: 0.0, mlCase)
                        showMemberDialog = false
                    }
                )
            },
            dismissButton = {
                AppButton(
                    label = stringResource(R.string.cancel),
                    onClick = { showMemberDialog = false },
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        )
    }
}

// ============================================================================
// Tab 4: Results
// ============================================================================
private fun frameMemberLengthMm(memberId: Int, nodes: List<FrameNode>, members: List<FrameMember>): Double {
    val member = members.find { it.id == memberId } ?: return 6000.0
    val nodeI = nodes.find { it.id == member.nodeI } ?: return 6000.0
    val nodeJ = nodes.find { it.id == member.nodeJ } ?: return 6000.0
    val lengthM = hypot(nodeJ.x - nodeI.x, nodeJ.y - nodeI.y)
    return if (lengthM > 0.0) lengthM * 1000.0 else 6000.0
}

@Composable
internal fun ResultsTab(
    result: FrameAnalysisResult?,
    concreteResults: List<ConcreteMemberDesignResult>,
    steelResults: List<SteelMemberDesignResult>,
    selectedMemberId: Int?,
    viewModel: FrameAnalysisViewModel
) {
    val nodes by viewModel.nodes.observeAsState(emptyList())
    val members by viewModel.members.observeAsState(emptyList())
    val settings by viewModel.settings.observeAsState(FrameAnalysisSettings())
    val selectedCombination by viewModel.selectedCombination.observeAsState()
    // The record's settings are what its verdict was computed under. While they are unreviewed, a member's pass is not
    // this record's pass, and the badges below say so; a failure stays a failure either way.
    val verdictTrusted by viewModel.verdictTrusted.observeAsState(true)
    Column(modifier = Modifier.fillMaxSize()) {
        // One chip per solved combination, plus the base solve. Nothing here is offered that the solver did not solve.
        val solved = result?.combinationSolves?.map { it.combination }.orEmpty()
        if (solved.isNotEmpty()) {
            CombinationSelector(
                combinations = solved,
                settings = settings.loadCombinations,
                selected = selectedCombination,
                onSelect = { viewModel.selectCombination(it) }
            )
        }
        // Which solve the numbers below come from, and which basis the verdicts were computed on. Both are read off
        // the result - designCombination says what the design actually ran on - never off the chip that was tapped, so
        // a per-combination verdict cannot be printed under the envelope's name or the other way round.
        result?.takeIf { it.isSolved }?.let { shown ->
            AppText(
                text = FrameDesignBasis.label(
                    com.civileg.app.utils.LocaleHelper.isArabic(), selectedCombination, shown
                ),
                // A qualifier about the block below it, not about one row in it: the Note role carries the size and
                // the muted colour, so this line adds no literal size of its own.
                role = AppTextRole.Note,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            ResultsTab(
                result = result,
                concreteResults = concreteResults,
                steelResults = steelResults,
                selectedMemberId = selectedMemberId,
                nodes = nodes,
                members = members,
                combinations = settings.loadCombinations,
                settings = settings,
                verdictTrusted = verdictTrusted,
                onJointTypeChange = { viewModel.setJointLoadingType(it) },
                onBracingChange = { viewModel.setColumnBracing(it) },
                onBracingChangeMinor = { viewModel.setColumnBracingMinor(it) },
                onOutOfPlaneHeChange = { id, he -> viewModel.setMemberOutOfPlaneHe(id, he) }
            )
        }
    }
}

/**
 * The combinations the analysis solved, with the base solve first. Selecting one shows that combination's own results;
 * the base solve is the unfactored model solve that the page has always shown.
 */
@Composable
private fun CombinationSelector(
    combinations: List<String>,
    settings: List<LoadCombinationFrame>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    // The chip prints the name in the page's language; the stored name stays the identity, so selection and the
    // per-combination results still match on the value the engine recorded.
    val arabic = com.civileg.app.utils.LocaleHelper.isArabic()
    fun label(name: String): String = settings.firstOrNull { it.name == name }?.displayName(arabic) ?: name
    WrappingChipRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { AppText(stringResource(R.string.frame_combination_base), fontSize = 11.sp) },
            modifier = Modifier.padding(end = 4.dp)
        )
        for (name in combinations) {
            FilterChip(
                selected = selected == name,
                onClick = { onSelect(name) },
                label = { AppText(label(name), fontSize = 11.sp) },
                modifier = Modifier.padding(end = 4.dp)
            )
        }
    }
}

@Composable
internal fun ResultsTab(
    result: FrameAnalysisResult?,
    concreteResults: List<ConcreteMemberDesignResult>,
    steelResults: List<SteelMemberDesignResult>,
    selectedMemberId: Int?,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    combinations: List<LoadCombinationFrame> = emptyList(),
    settings: FrameAnalysisSettings = FrameAnalysisSettings(),
    /**
     * False while a reopened record's settings are unreviewed. It may only take a pass away: an unsafe member keeps its
     * red badge and a member this route could not check keeps its neutral one.
     */
    verdictTrusted: Boolean = true,
    onJointTypeChange: (JointLoadingType) -> Unit = {},
    onBracingChange: (ColumnBracing) -> Unit = {},
    onBracingChangeMinor: (ColumnBracing) -> Unit = {},
    onOutOfPlaneHeChange: (Int, Double?) -> Unit = { _, _ -> }
) {
    if (result == null || !result.hasResults) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Analytics, null, modifier = Modifier.size(48.dp), tint = Color.Gray)
                Spacer(Modifier.height(8.dp))
                AppText(stringResource(R.string.frame_press_solve), color = Color.Gray, fontSize = 14.sp)
            }
        }
        return
    }

    var resultSubTab by remember { mutableIntStateOf(0) }
    val subTabs = buildList {
        add(stringResource(R.string.frame_result_displacements))
        add(stringResource(R.string.frame_result_reactions))
        if (concreteResults.isNotEmpty()) add(stringResource(R.string.frame_result_concrete_design))
        if (steelResults.isNotEmpty()) add(stringResource(R.string.frame_result_steel_design))
    }
    val concreteTabIndex = if (concreteResults.isNotEmpty()) 2 else -1
    val steelTabIndex = if (steelResults.isNotEmpty()) {
        if (concreteResults.isNotEmpty()) 3 else 2
    } else {
        -1
    }
    val activeSubTab = resultSubTab.coerceIn(0, (subTabs.size - 1).coerceAtLeast(0))

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeSubTab) {
            for ((i, title) in subTabs.withIndex()) {
                Tab(selected = activeSubTab == i, onClick = { resultSubTab = i }, text = { AppText(title, fontSize = 12.sp) })
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp)) {
        // Chapter 18 hangs off the solve, not off the concrete design subtab: a solved frame with no concrete member
        // still gets the block, and the block says why it checked nothing.
        item { Ch18Card(nodes, members, concreteResults, settings, result) }

        // === Displacements ===
        if (activeSubTab == 0) {
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(4.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF3E5F5))) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        AppText(stringResource(R.string.frame_node_displacements), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        for (nr in result.nodeResults.filter { it.nodeId in (nodes.map { it.id }) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                AppText(stringResource(R.string.frame_node_label_format, nr.nodeId), modifier = Modifier.width(50.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                AppText(stringResource(R.string.frame_disp_dx, nr.dx * 1000), modifier = Modifier.weight(1f), fontSize = 11.sp, textAlign = TextAlign.End)
                                AppText(stringResource(R.string.frame_disp_dy, nr.dy * 1000), modifier = Modifier.weight(1f), fontSize = 11.sp, textAlign = TextAlign.End)
                                AppText(stringResource(R.string.frame_disp_theta, nr.rz), modifier = Modifier.weight(1f), fontSize = 11.sp, textAlign = TextAlign.End)
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.3f))
                        }
                    }
                }
            }
        }

        // === Reactions ===
        if (activeSubTab == 1) {
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(4.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9))) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        AppText(stringResource(R.string.frame_reactions), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        for (nr in result.nodeResults.filter { abs(it.reactionFx) > 0.01 || abs(it.reactionFy) > 0.01 || abs(it.reactionMz) > 0.01 }) {
                            AppText(
                                stringResource(R.string.frame_reaction_format, nr.nodeId, nr.reactionFx, nr.reactionFy, nr.reactionMz),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Member end forces
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        AppText(stringResource(R.string.frame_internal_forces), fontWeight = FontWeight.Bold)
                        AppText(stringResource(R.string.frame_member_force_note), fontSize = 10.sp, color = Color.Gray)
                        AppText(stringResource(R.string.frame_first_order_note), fontSize = 10.sp, color = Color.Gray)
                        Spacer(Modifier.height(4.dp))
                        for (mf in result.memberEndForces) {
                            val mname = members.find { it.id == mf.memberId }?.name ?: stringResource(R.string.frame_member_label_format, mf.memberId)
                            AppText(stringResource(R.string.frame_member_force_header, mname, mf.memberId), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            AppText(stringResource(R.string.frame_member_end_i, -mf.fi_x, mf.fi_y, mf.mi_z), fontSize = 10.sp, color = Color.Gray)
                            AppText(stringResource(R.string.frame_member_end_j, mf.fj_x, mf.fj_y, mf.mj_z), fontSize = 10.sp, color = Color.Gray)
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        // === Concrete Design Results ===
        if (activeSubTab == concreteTabIndex && concreteResults.isNotEmpty()) {
            item {
                MemberTypeCard(result, nodes, members, settings)
                SlendernessCard(result, nodes, members, settings, onBracingChange, onBracingChangeMinor, onOutOfPlaneHeChange)
                JointsCard(result, concreteResults, nodes, members, settings, onJointTypeChange)
            }
            items(concreteResults) { cr ->
                val column = cr.column
                if (column != null) {
                    ColumnResultCard(cr, column, combinations, verdictTrusted)
                } else {
                    ConcreteBeamResultCard(cr, combinations, verdictTrusted)
                }
            }
        }

        // === Steel Design Results ===
        if (activeSubTab == steelTabIndex && steelResults.isNotEmpty()) {
            items(steelResults) { sr ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    colors = CardDefaults.cardColors(
                        // Three states: a member whose type needs a check this route cannot run is neutral, not red and
                        // not green, because neither a pass nor a failure was computed for it.
                        containerColor = when {
                            !sr.assessed -> MaterialTheme.colorScheme.surfaceVariant
                            !sr.isSafe -> Color(0xFFFFEBEE)
                            !verdictTrusted -> MaterialTheme.colorScheme.surfaceVariant
                            else -> Color(0xFFE8F5E9)
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                when {
                                    // Unchanged for both states that existed before the flag: a member that was not
                                    // checked and a member that failed both keep the warning icon.
                                    !sr.assessed || !sr.isSafe -> Icons.Default.Warning
                                    !verdictTrusted -> Icons.Default.RadioButtonUnchecked
                                    else -> Icons.Default.CheckCircle
                                },
                                null,
                                tint = when {
                                    !sr.assessed -> MaterialTheme.colorScheme.onSurfaceVariant
                                    !sr.isSafe -> Color(0xFFF44336)
                                    !verdictTrusted -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> Color(0xFF4CAF50)
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            AppText(stringResource(R.string.frame_result_member_id, sr.memberName, sr.memberId), fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(4.dp))
                        // The verdict in words, so a member this route could not check never reads as a computed failure.
                        AppText(
                            com.civileg.app.domain.calculations.SteelVerdictText.label(sr.assessed, sr.isSafe, verdictTrusted),
                            fontSize = AppFontSize.Small, fontWeight = FontWeight.Bold,
                            color = when {
                                !sr.assessed -> MaterialTheme.colorScheme.onSurfaceVariant
                                !sr.isSafe -> Color(0xFFC62828)
                                !verdictTrusted -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> Color(0xFF2E7D32)
                            }
                        )
                        if (!sr.assessed && sr.reason.isNotBlank()) {
                            AppText(sr.reason, fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (sr.klMm > 0.0) {
                            // The length the compression check actually used, on the card, because it is an input the
                            // user entered and not an assumption the engine made.
                            AppText("KL = ${sr.klMm.toInt()} mm", fontSize = AppFontSize.Caption, color = Color.Gray)
                        }
                        Spacer(Modifier.height(4.dp))
                        AppText(stringResource(R.string.frame_selected_section, sr.selectedSection), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                        AppText(stringResource(R.string.frame_steel_section_info, sr.sectionWeight, sr.sectionIx, sr.sectionSx), fontSize = 11.sp, color = Color.Gray)
                        Spacer(Modifier.height(2.dp))
                        AppText(stringResource(R.string.frame_max_forces, sr.maxMoment, sr.maxShear, sr.axialForce), fontSize = 11.sp)
                        GoverningCombinationLines(sr.forcesFromEnvelope, sr.governingMomentCombination, sr.governingShearCombination, sr.governingAxialCombination, combinations)
                        Spacer(Modifier.height(6.dp))
                        FrameSteelSectionDrawing(
                            result = sr,
                            memberLengthMm = frameMemberLengthMm(sr.memberId, nodes, members),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(230.dp)
                        )
                        Spacer(Modifier.height(4.dp))

                        Row { AppText(stringResource(R.string.frame_bending), fontSize = 11.sp); UtilizationBar(sr.flexuralUtilization, Modifier.weight(1f)) }
                        Spacer(Modifier.height(2.dp))
                        Row { AppText(stringResource(R.string.frame_shear_label), fontSize = 11.sp); UtilizationBar(sr.shearUtilization, Modifier.weight(1f)) }
                        Spacer(Modifier.height(2.dp))
                        Row { AppText(stringResource(R.string.frame_axial), fontSize = 11.sp); UtilizationBar(sr.axialUtilization, Modifier.weight(1f)) }
                        Spacer(Modifier.height(2.dp))
                        Row { AppText(stringResource(R.string.frame_combined), fontSize = 11.sp); UtilizationBar(sr.combinedUtilization, Modifier.weight(1f)) }

                        if (sr.warnings.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            for (w in sr.warnings) {
                                AppText("⚠ $w", fontSize = 10.sp, color = Color(0xFFF44336))
                            }
                        }
                    }
                }
            }
        }
    }
}
}

/** Which load combination drove M, V and N, and a plain note when they are not the same one. */
@Composable
private fun GoverningCombinationLines(
    fromEnvelope: Boolean,
    moment: String,
    shear: String,
    axial: String,
    combinations: List<LoadCombinationFrame>
) {
    if (!fromEnvelope) return
    val arabic = com.civileg.app.utils.LocaleHelper.isArabic()
    @Composable
    fun label(name: String): String {
        val c = combinations.firstOrNull { it.name == name } ?: return name
        val base = c.displayName(arabic)
        return if (c.requiresSpecialCheck) base + " " + stringResource(R.string.frame_combo_special_check) else base
    }
    AppText(stringResource(R.string.frame_governing_moment, label(moment)), fontSize = 10.sp, color = Color.Gray)
    AppText(stringResource(R.string.frame_governing_shear, label(shear)), fontSize = 10.sp, color = Color.Gray)
    AppText(stringResource(R.string.frame_governing_axial, label(axial)), fontSize = 10.sp, color = Color.Gray)
    if (moment != shear) {
        AppText(stringResource(R.string.frame_governing_differ), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
    }
}

/**
 * The highest ratio this bar will print as a value. Nothing in the app computes a utilisation above five and means it
 * as a measurement - the deepest overload a section can reach is a ratio, not a sentinel - so anything past this is
 * printed as a bound and not as a number.
 */
private const val UTILIZATION_PRINT_CEILING = 5.0

@Composable
/**
 * A utilisation bar and its number.
 *
 * The bar has always clamped at 1.5; the number never did, so whatever value reached this function was printed as a
 * measurement. That is how a 999.0 sentinel was drawn on a member card as "99900%": a number nobody computed, shown as
 * a ratio. Two rules now, and they hold for every call site at once:
 *  - a ratio that is not a number prints as "—", because the check produced no ratio to show;
 *  - a ratio past [UTILIZATION_PRINT_CEILING] prints as a bound, ">500%", which is true of any value past it and lets
 *    no sentinel hide inside a number a reader would take for a measurement.
 */
private fun UtilizationBar(ratio: Double, modifier: Modifier = Modifier) {
    val printable = ratio.isFinite()
    val clampedRatio = if (printable) ratio.coerceIn(0.0, 1.5) else 0.0
    val color = when {
        !printable || clampedRatio > 1.0 -> Color(0xFFF44336)
        clampedRatio <= 0.7 -> Color(0xFF4CAF50)
        else -> Color(0xFFFF9800)
    }
    val shown = when {
        !printable -> "—"
        ratio > UTILIZATION_PRINT_CEILING -> ">${(UTILIZATION_PRINT_CEILING * 100).toInt()}%"
        else -> "${String.format(java.util.Locale.ROOT, "%.0f", ratio * 100)}%"
    }
    Row(modifier = modifier.height(16.dp), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { clampedRatio.toFloat() / 1.5f },
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = Color.LightGray
        )
        Spacer(modifier = Modifier.width(8.dp))
        AppText(
            shown,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ResultsTabPreview() {
    CivilEngineerTheme {
        ResultsTab(
            result = FrameAnalysisResult(
                nodeResults = listOf(
                    NodeResult(nodeId = 1, dx = 0.001, dy = -0.002, rz = 0.01, reactionFx = 10.0, reactionFy = 50.0, reactionMz = 25.0)
                ),
                memberEndForces = listOf(
                    MemberEndForces(memberId = 1, fi_x = 10.0, fi_y = 20.0, mi_z = 30.0, fj_x = 10.0, fj_y = 20.0, mj_z = 30.0)
                ),
                isSolved = true
            ),
            concreteResults = listOf(
                // Preview sample data only. The flag is derived from the utilizations this sample carries, so the preview
                // never asserts a verdict that no check produced.
                ConcreteMemberDesignResult(
                    memberId = 1,
                    memberName = "Beam 1",
                    memberType = FrameMemberType.Beam,
                    section = ConcreteSectionProps(width = 250.0, depth = 500.0),
                    maxMoment = 45.0,
                    maxShear = 25.0,
                    axialForce = 10.0,
                    asRequired = 800.0,
                    asProvided = 1000.0,
                    barDia = 16.0,
                    numBarsTop = 2,
                    numBarsBot = 3,
                    asTop = 402.12,
                    asBot = 603.18,
                    stirrupDia = 8.0,
                    stirrupSpacing = 200.0,
                    momentUtilization = 0.85,
                    shearUtilization = 0.60,
                    isSafe = 0.85 <= 1.0 && 0.60 <= 1.0
                )
            ),
            steelResults = emptyList(),
            selectedMemberId = 1,
            nodes = listOf(
                FrameNode(id = 1, x = 0.0, y = 0.0, support = SupportType.Fixed),
                FrameNode(id = 2, x = 6.0, y = 0.0, support = SupportType.Fixed)
            ),
            members = listOf(
                FrameMember(id = 1, nodeI = 1, nodeJ = 2, name = "Beam 1")
            )
        )
    }
}


/**
 * Icon pill row under the title bar. Run is first. Every action the old overflow menu had is here,
 * with the same handlers; Export PDF shows only when there are results, as the menu item did.
 */
@Composable
internal fun FramePillBar(
    canRun: Boolean,
    hasResults: Boolean,
    onRun: () -> Unit,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onTemplatePortal: () -> Unit,
    onTemplateTwoStory: () -> Unit,
    onClearAll: () -> Unit,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit
) {
    Surface(color = Color(0xFFE3F2FD)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = onRun,
                enabled = canRun,
                label = { AppText(stringResource(R.string.frame_solve), fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            AssistChip(
                onClick = onSave,
                label = { AppText(stringResource(R.string.frame_pill_save), fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            AssistChip(
                onClick = onOpen,
                label = { AppText(stringResource(R.string.frame_pill_open), fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Box {
                var showTemplates by remember { mutableStateOf(false) }
                AssistChip(
                    onClick = { showTemplates = true },
                    label = { AppText(stringResource(R.string.frame_pill_templates), fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Dashboard, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                DropdownMenu(expanded = showTemplates, onDismissRequest = { showTemplates = false }) {
                    DropdownMenuItem(
                        text = { AppText(stringResource(R.string.frame_simple_portal_desc)) },
                        onClick = { showTemplates = false; onTemplatePortal() }
                    )
                    DropdownMenuItem(
                        text = { AppText(stringResource(R.string.frame_two_story_desc)) },
                        onClick = { showTemplates = false; onTemplateTwoStory() }
                    )
                }
            }
            AssistChip(
                onClick = onClearAll,
                label = { AppText(stringResource(R.string.frame_clear_all), fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            if (hasResults) {
                AssistChip(
                    onClick = onExportPdf,
                    label = { AppText(stringResource(R.string.frame_export_pdf), fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                AssistChip(
                    onClick = onExportCsv,
                    label = { AppText(stringResource(R.string.frame_export_csv), fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }
        }
    }
}


// ============================================================================
// SBC 304 chapter 18 member limits: every row the engine formed, and a named
// entry for every check it could not form. It hangs off the solve, not off any
// one result card, so a solved frame with no concrete member still gets it and
// it says why there is nothing to check. The row text comes from the engine, so
// the sentence on the card is the sentence the check produced.
// ============================================================================
@Composable
private fun Ch18Card(
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    concreteResults: List<ConcreteMemberDesignResult>,
    settings: FrameAnalysisSettings,
    result: FrameAnalysisResult
) {
    // The card's states come from the theme, the way the rest of the app takes them: a Colour each, resolved by
    // ThemeColors for the mode in force. A literal hex here is what the contrast ratchet counts, and holding both
    // palettes in one val would leave the type as Any, since the two objects share no supertype.
    val passColor = ThemeColors.safeColor()
    val failColor = ThemeColors.unsafeColor()
    val warnColor = ThemeColors.warningColor()
    val noteColor = ThemeColors.mutedColor()
    val ch18 = SbcCh18MemberLimits.check(
        nodes = nodes, members = members, designs = concreteResults,
        isPartOfSfrs = settings.isPartOfSfrs, seismicSystemCode = settings.seismicSystemCode
    )
    Card(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F8E9))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.frame_ch18_title), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small)
            Spacer(Modifier.height(4.dp))
            AppText(
                stringResource(
                    R.string.frame_ch18_scope_readout,
                    stringResource(if (settings.isPartOfSfrs) R.string.frame_ch18_yes else R.string.frame_ch18_no),
                    settings.seismicSystemCode.ifBlank { stringResource(R.string.frame_ch18_no_system) }
                ),
                fontSize = AppFontSize.Caption,
                color = Color(0xFF1565C0)
            )
            Spacer(Modifier.height(4.dp))
            if (!ch18.assessed) {
                AppText(
                    stringResource(R.string.frame_ch18_not_checked, ch18.reason),
                    fontSize = AppFontSize.Caption, color = Color(0xFFE65100)
                )
            } else {
                for (row in ch18.rows) {
                    AppText(
                        "${row.memberName} - ${row.text()}",
                        fontSize = AppFontSize.Caption,
                        color = if (row.passes) Color(0xFF2E7D32) else Color(0xFFC62828)
                    )
                }
                for (nf in ch18.notFormed) {
                    AppText(
                        stringResource(R.string.frame_ch18_not_formed, "${nf.memberName} - ${nf.item}: ${nf.reason}"),
                        fontSize = AppFontSize.Caption, color = Color(0xFFE65100)
                    )
                }
            }
            // 18.7.3.2, the strong-column/weak-beam ratio, at each joint. The demand it needs - a factored axial force
            // from a seismic combination - is what the frame's SBC 304 (5.3.1e) and (5.3.1g) rows provide, so this block
            // is formed from the same solves the rest of the page reads. It is shown only under SBC: the ratio is that
            // code's clause, and printing it on an ACI or ECP frame would name a rule the engineer did not select.
            if (settings.designCode == DesignCode.SBC) {
                Spacer(Modifier.height(6.dp))
                AppText(
                    stringResource(R.string.frame_ch18_scwb_title),
                    fontWeight = FontWeight.Bold, fontSize = AppFontSize.Caption
                )
                val strong = SbcCh18StrongColumn.check(
                    nodes = nodes, members = members, designs = concreteResults,
                    solves = result.combinationSolves, isPartOfSfrs = settings.isPartOfSfrs
                )
                if (!strong.assessed) {
                    val reasonPieces = strong.reasonPieces
                    AppText(
                        stringResource(
                            R.string.frame_ch18_not_checked,
                            if (com.civileg.app.utils.LocaleHelper.isArabic() && reasonPieces != null)
                                StrongColumnSentenceArabic.reason(reasonPieces) else strong.reason
                        ),
                        fontSize = AppFontSize.Caption, color = warnColor
                    )
                } else {
                    for (row in strong.rows) {
                        AppText(
                            stringResource(
                                R.string.frame_ch18_scwb_row,
                                row.nodeId,
                                String.format(java.util.Locale.ROOT, "%.1f", row.columnMomentKnM),
                                String.format(java.util.Locale.ROOT, "%.1f", row.beamMomentKnM),
                                String.format(java.util.Locale.ROOT, "%.2f", row.ratio),
                                stringResource(
                                    if (row.passes) R.string.frame_ch18_scwb_pass else R.string.frame_ch18_scwb_fail
                                ),
                                row.governingCombination
                            ),
                            fontSize = AppFontSize.Caption,
                            color = if (row.passes) passColor else failColor
                        )
                        val arabicSentences = com.civileg.app.utils.LocaleHelper.isArabic()
                        for ((index, nf) in row.notFormed.withIndex()) {
                            val piece = row.notFormedPieces.getOrNull(index)
                            AppText(
                                stringResource(
                                    R.string.frame_ch18_not_formed,
                                    if (arabicSentences && piece != null)
                                        StrongColumnSentenceArabic.notFormed(piece) else nf
                                ),
                                fontSize = AppFontSize.Tiny, color = warnColor
                            )
                        }
                        if (row.consequence.isNotBlank()) {
                            val consequencePieces = row.consequencePieces
                            AppText(
                                if (arabicSentences && consequencePieces != null)
                                    StrongColumnSentenceArabic.consequence(consequencePieces) else row.consequence,
                                fontSize = AppFontSize.Tiny, color = failColor
                            )
                        }
                    }
                    AppText(
                        stringResource(R.string.frame_ch18_scwb_note),
                        fontSize = AppFontSize.Tiny, color = noteColor
                    )
                }
            }
            // 18.8.4, joint shear, at each joint. The ratio above asks whether the columns are strong enough to push
            // the hinge into the beams; this asks whether the joint itself can take the shear the beam steel delivers
            // at 1.25 fy. Same solve, same card, and shown only under SBC for the same reason as the ratio.
            if (settings.designCode == DesignCode.SBC) {
                Spacer(Modifier.height(6.dp))
                AppText(
                    stringResource(R.string.frame_ch18_joint_title),
                    fontWeight = FontWeight.Bold, fontSize = AppFontSize.Caption
                )
                val joints = SbcCh18JointShear.check(
                    nodes = nodes, members = members, designs = concreteResults,
                    solves = result.combinationSolves, isPartOfSfrs = settings.isPartOfSfrs,
                    transverse = settings.jointTransverseBeams
                )
                if (!joints.assessed) {
                    AppText(
                        stringResource(R.string.frame_ch18_not_checked, joints.reason),
                        fontSize = AppFontSize.Caption, color = warnColor
                    )
                } else {
                    for (row in joints.rows) {
                        AppText(
                            stringResource(
                                R.string.frame_ch18_joint_row,
                                row.nodeId,
                                String.format(java.util.Locale.ROOT, "%.1f", row.demandKn),
                                String.format(java.util.Locale.ROOT, "%.1f", row.capacityKn),
                                String.format(java.util.Locale.ROOT, "%.1f", row.strengthFactor),
                                row.confinedSides,
                                stringResource(
                                    if (row.passes) R.string.frame_ch18_scwb_pass else R.string.frame_ch18_scwb_fail
                                ),
                                row.governingCombination
                            ),
                            fontSize = AppFontSize.Caption,
                            color = if (row.passes) passColor else failColor
                        )
                        for (nf in row.notFormed) {
                            AppText(
                                stringResource(R.string.frame_ch18_not_formed, nf),
                                fontSize = AppFontSize.Tiny, color = warnColor
                            )
                        }
                        if (row.consequence.isNotBlank()) {
                            AppText(row.consequence, fontSize = AppFontSize.Tiny, color = failColor)
                        }
                    }
                    AppText(
                        stringResource(R.string.frame_ch18_joint_note),
                        fontSize = AppFontSize.Tiny, color = noteColor
                    )
                }
            }
            // 18.6.4 and 18.7.5, the confinement and detailing of the hinge regions, against the hoops the design
            // carries. This is detailing, not strength: it changes nothing in the design, and it says whether the
            // design on the page meets the spacing and the amount the chapter asks for over the lengths where
            // yielding is expected. Shown only under SBC, like the two blocks above it.
            if (settings.designCode == DesignCode.SBC) {
                Spacer(Modifier.height(6.dp))
                AppText(
                    stringResource(R.string.frame_ch18_conf_title),
                    fontWeight = FontWeight.Bold, fontSize = AppFontSize.Caption
                )
                val confinement = SbcCh18Confinement.check(
                    nodes = nodes, members = members, designs = concreteResults,
                    isPartOfSfrs = settings.isPartOfSfrs
                )
                if (!confinement.assessed) {
                    // The frame is Arabic; its argument is the engine's English unless the result carries the pieces.
                    val reasonPieces = confinement.reasonPieces
                    AppText(
                        stringResource(
                            R.string.frame_ch18_not_checked,
                            if (com.civileg.app.utils.LocaleHelper.isArabic() && reasonPieces != null)
                                ConfinementSentenceArabic.reason(reasonPieces) else confinement.reason
                        ),
                        fontSize = AppFontSize.Caption, color = warnColor
                    )
                } else {
                    for (row in confinement.rows) {
                        val confined = row.spacingPasses && row.amountPasses
                        AppText(
                            stringResource(
                                R.string.frame_ch18_conf_row,
                                row.memberName,
                                String.format(java.util.Locale.ROOT, "%.0f", row.providedSpacingMm),
                                String.format(java.util.Locale.ROOT, "%.0f", row.maxSpacingMm),
                                if (row.isColumn) String.format(java.util.Locale.ROOT, "%.5f", row.providedRatio) else "-",
                                if (row.isColumn) String.format(java.util.Locale.ROOT, "%.5f", row.requiredRatio) else "-",
                                stringResource(if (confined) R.string.frame_ch18_scwb_pass else R.string.frame_ch18_scwb_fail)
                            ),
                            fontSize = AppFontSize.Caption,
                            color = if (confined) passColor else failColor
                        )
                        // The frame is Arabic in Arabic mode; its three slots are the engine's English prose unless the
                        // row carries the pieces the prose was formed from. Then the same sentence is worded here, and
                        // the prose stays what the sheet and the PDF read.
                        val pieces = row.basisPieces
                        val arabicBasis = com.civileg.app.utils.LocaleHelper.isArabic() && pieces != null
                        AppText(
                            stringResource(
                                R.string.frame_ch18_conf_basis,
                                if (arabicBasis) ConfinementNoteArabic.zoneBasis(pieces!!) else row.zoneBasis,
                                if (arabicBasis) ConfinementNoteArabic.spacingBasis(pieces!!) else row.spacingBasis,
                                when {
                                    !row.isColumn -> stringResource(R.string.frame_ch18_conf_no_amount)
                                    arabicBasis && pieces!!.amount != null ->
                                        ConfinementNoteArabic.ratioBasis(pieces.amount!!)
                                    else -> row.ratioBasis
                                }
                            ),
                            fontSize = AppFontSize.Tiny, color = noteColor
                        )
                        // Index-parallel with the prose list: the same sentences as pieces, worded here when the
                        // row carries them and the locale is Arabic. The prose stays what the sheet and the PDF read.
                        val arabicSentences = com.civileg.app.utils.LocaleHelper.isArabic()
                        for ((index, nf) in row.notFormed.withIndex()) {
                            val piece = row.notFormedPieces.getOrNull(index)
                            AppText(
                                stringResource(
                                    R.string.frame_ch18_not_formed,
                                    if (arabicSentences && piece != null)
                                        ConfinementSentenceArabic.notFormed(piece) else nf
                                ),
                                fontSize = AppFontSize.Tiny, color = warnColor
                            )
                        }
                        if (row.consequence.isNotBlank()) {
                            val consequencePieces = row.consequencePieces
                            AppText(
                                if (arabicSentences && consequencePieces != null)
                                    ConfinementSentenceArabic.consequence(consequencePieces) else row.consequence,
                                fontSize = AppFontSize.Tiny, color = failColor
                            )
                        }
                    }
                    AppText(
                        stringResource(R.string.frame_ch18_conf_note),
                        fontSize = AppFontSize.Tiny, color = noteColor
                    )
                }
            }
            // 18.8.3, the hoops inside the joint itself. The confinement block above covers the hinge regions either
            // side of it; this is the joint, where 18.8.3.2 allows half the amount and 150 mm of spacing when beams
            // confine all four faces - a branch the row prints, not a number it assumes.
            if (settings.designCode == DesignCode.SBC) {
                Spacer(Modifier.height(6.dp))
                AppText(
                    stringResource(R.string.frame_ch18_jt_title),
                    fontWeight = FontWeight.Bold, fontSize = AppFontSize.Caption
                )
                val jointHoops = SbcCh18Confinement.checkJoints(
                    nodes = nodes, members = members, designs = concreteResults,
                    transverse = settings.jointTransverseBeams, isPartOfSfrs = settings.isPartOfSfrs
                )
                if (!jointHoops.assessed) {
                    val reasonPieces = jointHoops.reasonPieces
                    AppText(
                        stringResource(
                            R.string.frame_ch18_not_checked,
                            if (com.civileg.app.utils.LocaleHelper.isArabic() && reasonPieces != null)
                                ConfinementSentenceArabic.reason(reasonPieces) else jointHoops.reason
                        ),
                        fontSize = AppFontSize.Caption, color = warnColor
                    )
                } else {
                    for (row in jointHoops.rows) {
                        val hoopOk = row.spacingPasses && row.amountPasses
                        AppText(
                            stringResource(
                                R.string.frame_ch18_jt_row,
                                row.nodeId,
                                row.columnName,
                                String.format(java.util.Locale.ROOT, "%.0f", row.providedSpacingMm),
                                String.format(java.util.Locale.ROOT, "%.0f", row.maxSpacingMm),
                                String.format(java.util.Locale.ROOT, "%.5f", row.providedRatio),
                                String.format(java.util.Locale.ROOT, "%.5f", row.requiredRatio),
                                stringResource(if (hoopOk) R.string.frame_ch18_scwb_pass else R.string.frame_ch18_scwb_fail)
                            ),
                            fontSize = AppFontSize.Caption,
                            color = if (hoopOk) passColor else failColor
                        )
                        // Same rule as the confinement row: the frame is Arabic, the branch is worded when the row
                        // carries it, and the prose is what the sheet and the PDF read.
                        val reductionPieces = row.reductionPieces
                        AppText(
                            stringResource(
                                R.string.frame_ch18_jt_basis,
                                if (com.civileg.app.utils.LocaleHelper.isArabic() && reductionPieces != null)
                                    ConfinementNoteArabic.reductionBasis(reductionPieces) else row.reductionBasis,
                                String.format(java.util.Locale.ROOT, "%.5f", row.unreducedRatio)
                            ),
                            fontSize = AppFontSize.Tiny, color = noteColor
                        )
                        // Index-parallel with the prose list: the same sentences as pieces, worded here when the
                        // row carries them and the locale is Arabic. The prose stays what the sheet and the PDF read.
                        val arabicSentences = com.civileg.app.utils.LocaleHelper.isArabic()
                        for ((index, nf) in row.notFormed.withIndex()) {
                            val piece = row.notFormedPieces.getOrNull(index)
                            AppText(
                                stringResource(
                                    R.string.frame_ch18_not_formed,
                                    if (arabicSentences && piece != null)
                                        ConfinementSentenceArabic.notFormed(piece) else nf
                                ),
                                fontSize = AppFontSize.Tiny, color = warnColor
                            )
                        }
                        if (row.consequence.isNotBlank()) {
                            val consequencePieces = row.consequencePieces
                            AppText(
                                if (arabicSentences && consequencePieces != null)
                                    ConfinementSentenceArabic.consequence(consequencePieces) else row.consequence,
                                fontSize = AppFontSize.Tiny, color = failColor
                            )
                        }
                    }
                    AppText(
                        stringResource(R.string.frame_ch18_jt_note),
                        fontSize = AppFontSize.Tiny, color = noteColor
                    )
                }
            }
            AppText(stringResource(R.string.frame_ch18_still_missing), fontSize = AppFontSize.Tiny, color = Color.Gray)
        }
    }
}

// ============================================================================
// Joints card: classification (Table 6-15) and joint shear (Eq 6-57, 6-58)
// ============================================================================
@Composable
private fun JointsCard(
    result: FrameAnalysisResult,
    concreteResults: List<ConcreteMemberDesignResult>,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    settings: FrameAnalysisSettings,
    onJointTypeChange: (JointLoadingType) -> Unit
) {
    val joints = JointClassifier.classifyAll(nodes, members, settings.jointLoadingType, settings.jointTransverseBeams)
    Card(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F8E9))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.frame_joints_title), fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            AppText(stringResource(R.string.frame_joint_type_label), fontSize = 12.sp)
            Row {
                FilterChip(
                    selected = settings.jointLoadingType == JointLoadingType.TypeI,
                    onClick = { onJointTypeChange(JointLoadingType.TypeI) },
                    label = { AppText(stringResource(R.string.frame_joint_type_i), fontSize = 12.sp) },
                    modifier = Modifier.padding(end = 4.dp)
                )
                FilterChip(
                    selected = settings.jointLoadingType == JointLoadingType.TypeII,
                    onClick = { onJointTypeChange(JointLoadingType.TypeII) },
                    label = { AppText(stringResource(R.string.frame_joint_type_ii), fontSize = 12.sp) }
                )
            }
            if (settings.jointLoadingType == JointLoadingType.TypeII) {
                AppText(stringResource(R.string.frame_joint_type_ii_note), fontSize = 11.sp, color = Color(0xFFE65100))
            }
            AppText(stringResource(R.string.frame_joint_type_input_note), fontSize = 11.sp, color = Color.Gray)
            AppText(stringResource(R.string.frame_joint_face_note), fontSize = 11.sp, color = Color.Gray)
            AppText(stringResource(R.string.frame_joint_quc_zero), fontSize = 11.sp, color = Color.Gray)
            AppText(stringResource(R.string.frame_joint_app_grouping), fontSize = 11.sp, color = Color.Gray)


            for (j in joints) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                val level = stringResource(if (j.columnContinuesAbove) R.string.frame_joint_floor else R.string.frame_joint_roof)
                val conf = stringResource(
                    when (j.confinement) {
                        JointConfinement.FourSides -> R.string.frame_joint_conf_four
                        JointConfinement.ThreeSides -> R.string.frame_joint_conf_three
                        JointConfinement.Other -> R.string.frame_joint_conf_other
                    }
                )
                val type = stringResource(
                    if (j.loadingType == JointLoadingType.TypeI) R.string.frame_joint_type_i else R.string.frame_joint_type_ii
                )
                AppText(
                    stringResource(R.string.frame_joint_node_fmt, j.nodeId) + " - " + level + " - " + conf + " - " + type,
                    fontWeight = FontWeight.Bold, fontSize = 12.sp
                )
                AppText(stringResource(R.string.frame_joint_kj_fmt, j.kj), fontSize = 12.sp)
                // Which reading produced kj, and where the two readings disagree. The numbers come from the
                // classification; the words live in both language files.
                val faceAreaTxt = String.format(Locale.US, "%.0f", j.columnFaceAreaMm2)
                val minAreaTxt = String.format(Locale.US, "%.0f", j.minConfiningBeamAreaMm2)
                val gainedSides = (j.areaConfinedSides - j.widthConfinedSides).coerceAtLeast(0)
                val lostSides = (j.widthConfinedSides - j.areaConfinedSides).coerceAtLeast(0)
                val basisHead = stringResource(R.string.frame_joint_conf_basis_head_fmt, faceAreaTxt, minAreaTxt)
                val basisTail = when {
                    gainedSides > 0 -> stringResource(R.string.frame_joint_conf_basis_gained_fmt, gainedSides)
                    lostSides > 0 -> stringResource(R.string.frame_joint_conf_basis_lost_fmt, lostSides)
                    else -> stringResource(R.string.frame_joint_conf_basis_agree)
                }
                val basisNote = if (j.transverseJudgedOnWidth)
                    " " + stringResource(R.string.frame_joint_conf_basis_transverse_width) else ""
                // The screen keeps the numbers - the chip above says how many sides, kj is printed - and the sentence
                // that explains which reading produced them sits behind the help control, closed. Ahmed's rule: no
                // prose on the design screens; the full sentence is in the control and in the PDF.
                AppCollapsedNotes(
                    title = stringResource(R.string.frame_joint_conf_basis_title),
                    summary = stringResource(
                        R.string.frame_joint_conf_sides_fmt, j.areaConfinedSides, j.widthConfinedSides
                    ),
                    notes = listOf(basisHead + " " + basisTail + basisNote)
                )
                val sc = JointClassifier.shearCheck(j, nodes, members, concreteResults, result.loadEnvelopes, settings.designCode)
                if (!sc.assessed) {
                    val why = stringResource(
                        when (sc.reason) {
                            JointShearReason.EcpOnly -> R.string.frame_joint_reason_ecp_only
                            JointShearReason.NodeMissing -> R.string.frame_joint_reason_node_missing
                            JointShearReason.NoInPlaneBeam -> R.string.frame_joint_reason_no_beam
                            JointShearReason.BeamNotDesigned -> R.string.frame_joint_reason_not_designed
                            JointShearReason.BeamWiderThanColumn -> R.string.frame_joint_reason_beam_wider
                            null -> R.string.frame_joint_reason_no_beam
                        }
                    )
                    AppText(stringResource(R.string.frame_joint_not_assessed, why), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    AppText(stringResource(R.string.frame_joint_demand_fmt, sc.demand57aKn, sc.demand57bKn, sc.demandKn), fontSize = 12.sp)
                    AppText(stringResource(R.string.frame_joint_capacity_fmt, sc.capacityKn, sc.bjMm, sc.ajMm2), fontSize = 12.sp)
                    AppText(
                        stringResource(R.string.frame_joint_util_fmt, sc.utilization),
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (sc.passes) Color(0xFF2E7D32) else Color(0xFFC62828)
                    )
                }
            }
        }
    }
}


// ============================================================================
// Member type card: column or wall (6-4-1, 6-5-1), deep beam (6-3-2), small axial force (6-4-1 (ج))
// ============================================================================
@Composable
private fun MemberTypeCard(
    result: FrameAnalysisResult,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    settings: FrameAnalysisSettings
) {
    val checks = MemberTypeClassifier.classifyAll(nodes, members, result.loadEnvelopes, settings.designCode)
    Card(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8EAF6))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.frame_mtype_title), fontWeight = FontWeight.Bold)
            AppText(stringResource(R.string.frame_mtype_note), fontSize = 11.sp, color = Color.Gray)
            for (c in checks) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                AppText(stringResource(R.string.frame_mtype_member_fmt, c.memberId), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (!c.assessed) {
                    val why = stringResource(
                        when (c.reason) {
                            MemberTypeReason.EcpOnly -> R.string.frame_mtype_reason_ecp_only
                            MemberTypeReason.NotConcrete -> R.string.frame_mtype_reason_not_concrete
                            MemberTypeReason.Brace -> R.string.frame_mtype_reason_brace
                            MemberTypeReason.NoGeometry, null -> R.string.frame_mtype_reason_geometry
                        }
                    )
                    AppText(stringResource(R.string.frame_mtype_not_assessed, why), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    continue
                }
                when (c.kind) {
                    MemberKind.Column -> {
                        AppText(stringResource(R.string.frame_mtype_column_fmt, c.sectionRatio), fontSize = 12.sp)
                        val comp = c.maxCompressionKn
                        AppText(
                            if (comp == null) stringResource(R.string.frame_mtype_axial_none_fmt, c.smallAxialLimitKn)
                            else if (c.treatedAsFlexural) stringResource(R.string.frame_mtype_axial_small_fmt, comp, c.smallAxialLimitKn)
                            else stringResource(R.string.frame_mtype_axial_large_fmt, comp, c.smallAxialLimitKn),
                            fontSize = 12.sp
                        )
                    }
                    MemberKind.Wall -> {
                        AppText(stringResource(R.string.frame_mtype_wall_fmt, c.sectionRatio), fontSize = 12.sp)
                        AppText(
                            stringResource(if (c.wallThicknessOk == true) R.string.frame_mtype_wall_thick_ok else R.string.frame_mtype_wall_thick_short),
                            fontSize = 12.sp
                        )
                    }
                    MemberKind.Beam -> {
                        if (c.aci) {
                            AppText(stringResource(R.string.frame_mtype_beam_aci_fmt, c.spanOverOverallDepth), fontSize = AppFontSize.Small)
                            AppText(stringResource(R.string.frame_mtype_span_h_aci_fmt, c.clearSpanMm, c.overallDepthMm), fontSize = AppFontSize.Caption, color = ThemeColors.mutedColor())
                            AppText(stringResource(R.string.frame_mtype_aci_b_not_assessed), fontSize = AppFontSize.Caption, color = ThemeColors.mutedColor())
                        } else {
                            AppText(stringResource(R.string.frame_mtype_beam_fmt, c.spanOverDepth), fontSize = 12.sp)
                            AppText(stringResource(R.string.frame_mtype_span_d_fmt, c.spanMm, c.effectiveDepthMm), fontSize = 11.sp, color = Color.Gray)
                        }
                    }
                    MemberKind.DeepBeam -> {
                        if (c.aci) {
                            AppText(stringResource(R.string.frame_mtype_deep_aci_fmt, c.spanOverOverallDepth), fontSize = AppFontSize.Small)
                            AppText(stringResource(R.string.frame_mtype_span_h_aci_fmt, c.clearSpanMm, c.overallDepthMm), fontSize = AppFontSize.Caption, color = ThemeColors.mutedColor())
                            AppText(stringResource(R.string.frame_mtype_aci_b_not_assessed), fontSize = AppFontSize.Caption, color = ThemeColors.mutedColor())
                            AppText(stringResource(R.string.frame_mtype_aci_deep_design), fontSize = AppFontSize.Small)
                        } else {
                            AppText(stringResource(R.string.frame_mtype_deep_fmt, c.spanOverDepth), fontSize = 12.sp)
                            AppText(stringResource(R.string.frame_mtype_span_d_fmt, c.spanMm, c.effectiveDepthMm), fontSize = 11.sp, color = Color.Gray)
                            AppText(
                                stringResource(
                                    when (c.simplifiedDesignAllowed) {
                                        true -> R.string.frame_mtype_deep_simple_ok
                                        false -> R.string.frame_mtype_deep_simple_no
                                        null -> R.string.frame_mtype_deep_simple_mixed
                                    }
                                ),
                                fontSize = 12.sp
                            )
                        }
                    }
                    null -> {}
                }
                if (c.disagrees) {
                    AppText(stringResource(R.string.frame_mtype_disagrees), fontSize = 12.sp, color = Color(0xFFE65100))
                }
            }
        }
    }
}


// ============================================================================
// Column slenderness card (6-4-2, 6-4-4, 6-4-5, Tables 6-7, 6-8)
// ============================================================================
/**
 * The out-of-plane effective length of one member, in mm. It keeps its own text and commits on focus loss or Done, never on
 * each keystroke: a committed value drops the result it invalidates, which swaps the tab, so committing per character would
 * take the field out from under the cursor on the first one. Clearing the field and leaving it commits null, which is the
 * "not entered" state: the in-plane design stays, the column has no pass, and the reason is printed.
 */
@Composable
private fun OutOfPlaneHeField(
    memberId: Int,
    declaredHeMm: Double?,
    onCommit: (Double?) -> Unit
) {
    var text by remember(memberId) { mutableStateOf(declaredHeMm?.let { "%.0f".format(it) } ?: "") }
    var hadFocus by remember(memberId) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val commit = {
        val parsed = text.trim().toDoubleOrNull()?.takeIf { it > 0.0 }
        // Nothing changed: a user tapping through the card must not lose a solved result for nothing.
        if (parsed != declaredHeMm) onCommit(parsed)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { AppText(stringResource(R.string.frame_slender_out_of_plane_he_label), fontSize = 11.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            commit()
            focusManager.clearFocus()
        }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .onFocusChanged { state ->
                if (state.isFocused) {
                    hadFocus = true
                } else if (hadFocus) {
                    hadFocus = false
                    commit()
                }
            }
    )
}

@Composable
private fun SlendernessCard(
    result: FrameAnalysisResult,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    settings: FrameAnalysisSettings,
    onBracingChange: (ColumnBracing) -> Unit,
    onBracingChangeMinor: (ColumnBracing) -> Unit,
    onOutOfPlaneHeChange: (Int, Double?) -> Unit
) {
    val checks = SlendernessClassifier.classifyAll(nodes, members, result.loadEnvelopes, settings.columnBracing, settings.designCode)
    if (checks.isEmpty()) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.frame_slender_title), fontWeight = FontWeight.Bold)
            AppText(stringResource(R.string.frame_slender_bracing_label), fontSize = 12.sp)
            Row {
                FilterChip(
                    selected = settings.columnBracing == ColumnBracing.Braced,
                    onClick = { onBracingChange(ColumnBracing.Braced) },
                    label = { AppText(stringResource(R.string.frame_slender_braced), fontSize = 12.sp) },
                    modifier = Modifier.padding(end = 4.dp)
                )
                FilterChip(
                    selected = settings.columnBracing == ColumnBracing.Unbraced,
                    onClick = { onBracingChange(ColumnBracing.Unbraced) },
                    label = { AppText(stringResource(R.string.frame_slender_unbraced), fontSize = 12.sp) }
                )
            }
            AppText(stringResource(R.string.frame_slender_bracing_minor_label), fontSize = 12.sp)
            Row {
                FilterChip(
                    selected = settings.columnBracingMinor == ColumnBracing.Braced,
                    onClick = { onBracingChangeMinor(ColumnBracing.Braced) },
                    label = { AppText(stringResource(R.string.frame_slender_braced), fontSize = 12.sp) },
                    modifier = Modifier.padding(end = 4.dp)
                )
                FilterChip(
                    selected = settings.columnBracingMinor == ColumnBracing.Unbraced,
                    onClick = { onBracingChangeMinor(ColumnBracing.Unbraced) },
                    label = { AppText(stringResource(R.string.frame_slender_unbraced), fontSize = 12.sp) }
                )
            }
            AppText(stringResource(R.string.frame_slender_bracing_minor_note), fontSize = 11.sp, color = Color.Gray)
            AppText(stringResource(R.string.frame_slender_bracing_note), fontSize = 11.sp, color = Color.Gray)
            AppText(stringResource(R.string.frame_slender_assumptions), fontSize = 11.sp, color = Color.Gray)
            for (c in checks) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                AppText(stringResource(R.string.frame_slender_member_fmt, c.memberId), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (!c.assessed) {
                    val why = stringResource(
                        when (c.reason) {
                            SlendernessReason.EcpOnly -> R.string.frame_slender_reason_ecp_only
                            SlendernessReason.NotConcrete -> R.string.frame_slender_reason_not_concrete
                            SlendernessReason.Wall -> R.string.frame_slender_reason_wall
                            SlendernessReason.NotVertical -> R.string.frame_slender_reason_not_vertical
                            SlendernessReason.NoGeometry -> R.string.frame_slender_reason_geometry
                            SlendernessReason.EndRatioUndefined, null -> R.string.frame_slender_reason_alpha
                        }
                    )
                    AppText(stringResource(R.string.frame_slender_not_assessed, why), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    continue
                }
                if (c.exemptSmallAxial) {
                    AppText(stringResource(R.string.frame_slender_exempt), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    if (c.hoMm <= 0.0) continue   // lambda could not be formed; the exemption still stands
                }
                if (settings.designCode == DesignCode.SBC) {
                    // SBC 304 6.2.5 is one threshold, not a band between two limits: 6.2.5(a) gives kl/r <= 22 to a
                    // column not braced against sidesway, 6.2.5(b) gives kl/r <= 34 + 12(M1/M2) to a braced one, and
                    // 6.2.5(c) caps that at 40. Crossing it does not forbid the column; it means the second-order
                    // analysis has to be carried out. So this row prints the clause's own arithmetic as the limit and
                    // says which side of it the column is on. The rows below are ECP's: the end-stiffness ratios, the
                    // pair of effective-length equations and the two tables do not exist on this code, and printing
                    // them with a default in them read as a value the code had produced.
                    AppText(stringResource(R.string.frame_slender_sbc_ho_fmt, c.hoMm), fontSize = AppFontSize.Small)
                    AppText(
                        stringResource(R.string.frame_slender_sbc_r_fmt, c.tMm, c.radiusOfGyrationMm),
                        fontSize = AppFontSize.Small
                    )
                    AppText(
                        stringResource(R.string.frame_slender_sbc_lambda_fmt, c.heMm, c.radiusOfGyrationMm, c.lambda),
                        fontSize = AppFontSize.Small
                    )
                    c.limitBasis?.let {
                        AppText(stringResource(R.string.frame_slender_sbc_limit_fmt, it), fontSize = AppFontSize.Small)
                    }
                    val neglect = c.slendernessClass == SlendernessClass.Short
                    AppText(
                        stringResource(if (neglect) R.string.frame_slender_sbc_neglect else R.string.frame_slender_sbc_consider),
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (neglect) ThemeColors.safeColor() else ThemeColors.warningColor()
                    )
                } else {
                    AppText(stringResource(R.string.frame_slender_ho_alpha_fmt, c.hoMm, c.alphaI, c.alphaJ), fontSize = 12.sp)
                    AppText(
                        stringResource(
                            if (c.bracing == ColumnBracing.Braced) R.string.frame_slender_he_braced_fmt else R.string.frame_slender_he_unbraced_fmt,
                            c.heFormulaAMm, c.heFormulaBMm, c.heMm
                        ),
                        fontSize = 12.sp
                    )
                    AppText(stringResource(R.string.frame_slender_lambda_fmt, c.heMm, c.tMm, c.lambda, c.shortLimit, c.maxLimit), fontSize = 12.sp)
                    when (if (c.exemptSmallAxial) null else c.slendernessClass) {
                        SlendernessClass.Short -> AppText(stringResource(R.string.frame_slender_short), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                        SlendernessClass.Slender -> AppText(stringResource(R.string.frame_slender_slender), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                        SlendernessClass.NotPermitted -> AppText(stringResource(R.string.frame_slender_not_permitted), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFC62828))
                        null -> {}
                    }
                }
                // The other direction. Its effective length is entered here: the frame's end-stiffness ratios belong to
                // the plane, so a length derived from them would be a guess presented as a declaration.
                val member = members.find { it.id == c.memberId }
                val widthMm = member?.concreteSection?.width ?: 0.0
                val declaredHe = member?.outOfPlaneHeMm?.takeIf { it > 0.0 }
                if (!c.exemptSmallAxial && c.hoMm > 0.0 && widthMm > 0.0) {
                    OutOfPlaneHeField(
                        memberId = c.memberId,
                        declaredHeMm = declaredHe,
                        onCommit = { onOutOfPlaneHeChange(c.memberId, it) }
                    )
                    if (declaredHe == null) {
                        AppText(stringResource(R.string.frame_slender_out_not_entered), fontSize = 12.sp, color = Color(0xFFE65100))
                    } else {
                        val minorBraced = settings.columnBracingMinor == ColumnBracing.Braced
                        val lambdaB = if (settings.designCode == DesignCode.ECP) declaredHe / widthMm
                                      else declaredHe / (widthMm / sqrt(12.0))
                        val lim = EcpColumnRules.slendernessLimits(minorBraced)
                        AppText(
                            stringResource(
                                R.string.frame_slender_out_of_plane_fmt,
                                declaredHe, widthMm, lambdaB, lim.shortLimit, lim.maxLimit
                            ),
                            fontSize = 12.sp
                        )
                        when {
                            lambdaB > lim.maxLimit + 1e-9 -> AppText(stringResource(R.string.frame_slender_out_not_permitted), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFC62828))
                            lambdaB > lim.shortLimit + 1e-9 -> AppText(stringResource(R.string.frame_slender_out_slender), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                            else -> AppText(stringResource(R.string.frame_slender_out_short), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                        }
                    }
                }
            }
        }
    }
}


// ============================================================================
// Concrete member cards. A column is designed from the analysis at the concurrent (M, N) pairs the frame produced, so its
// card prints column rows only: no bottom/top bars, no rho_min on b*d. A member with no design carries the input it is
// missing and no numbers.
// ============================================================================
@Composable
private fun ConcreteBeamResultCard(
    cr: ConcreteMemberDesignResult,
    combinations: List<LoadCombinationFrame>,
    verdictTrusted: Boolean = true
) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    colors = CardDefaults.cardColors(
                        // A pass on an unreviewed record is not this record's pass: it reads neutral, and only a pass
                        // is ever taken away. A failure keeps its red whatever the flag says.
                        containerColor = when {
                            !cr.isSafe -> Color(0xFFFFEBEE)
                            !verdictTrusted -> MaterialTheme.colorScheme.surfaceVariant
                            else -> Color(0xFFE8F5E9)
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                when {
                                    !cr.isSafe -> Icons.Default.Warning
                                    !verdictTrusted -> Icons.Default.RadioButtonUnchecked
                                    else -> Icons.Default.CheckCircle
                                },
                                contentDescription = null,
                                tint = when {
                                    !cr.isSafe -> Color(0xFFF44336)
                                    !verdictTrusted -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> Color(0xFF4CAF50)
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        AppText(stringResource(R.string.frame_result_member_id, cr.memberName, cr.memberId), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        AppText(stringResource(R.string.frame_concrete_section_info, cr.section.width, cr.section.depth, cr.section.fcu), fontSize = 11.sp, color = Color.Gray)
                        Spacer(Modifier.height(2.dp))
                        AppText(stringResource(R.string.frame_max_forces, cr.maxMoment, cr.maxShear, cr.axialForce), fontSize = 11.sp)
                        GoverningCombinationLines(cr.forcesFromEnvelope, cr.governingMomentCombination, cr.governingShearCombination, cr.governingAxialCombination, combinations)
                        Spacer(Modifier.height(4.dp))
                        AppText(stringResource(R.string.frame_reinforcement_required, cr.asRequired), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0))
                        if (cr.numBarsBot > 0) {
                            // A column carries its cage in the bottom field (there is no top row for a column), so the
                            // word follows the member: calling a column's bars "bottom" reads as a beam's row.
                            AppText(
                                stringResource(
                                    if (cr.column != null) R.string.frame_reinforcement_cage else R.string.frame_reinforcement_bottom,
                                    cr.numBarsBot, cr.barDia.toInt(), cr.asBot
                                ),
                                fontSize = 11.sp
                            )
                        }
                        if (cr.numBarsTop > 0) {
                            AppText(stringResource(R.string.frame_reinforcement_top, cr.numBarsTop, cr.barDia.toInt(), cr.asTop), fontSize = 11.sp)
                        }
                        if (cr.stirrupDia > 0) {
                            AppText(stringResource(R.string.frame_stirrups, cr.stirrupDia.toInt(), cr.stirrupSpacing.toInt()), fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        FrameRebarSectionDrawing(
                            result = cr,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                        )
                        Spacer(Modifier.height(4.dp))

                        // Utilization bars. A check that could not be formed prints its reason instead of a bar: a
                        // bar at 99900% was a sentinel drawn as a measurement over a section the card above it had
                        // already refused to design.
                        val momentReason = cr.momentNotAssessedReason
                        if (momentReason != null) {
                            // The theme's error colour, not a literal: the contrast ratchet counts every hardcoded
                            // colour in the app, and a new one is a baseline move nobody asked for.
                            AppText(momentReason, fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                        } else {
                            Row {
                                AppText(stringResource(R.string.frame_bending), fontSize = 11.sp)
                                UtilizationBar(cr.momentUtilization, Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        val shearReason = cr.shearNotAssessedReason
                        if (shearReason != null) {
                            // The same rule the moment row above follows: a check that was not formed says so in
                            // words, and never prints a ratio - this row used to draw a bar from the 999.0 sentinel.
                            AppText(shearReason, fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                        } else {
                            Row {
                                AppText(stringResource(R.string.frame_shear_label), fontSize = 11.sp)
                                UtilizationBar(cr.shearUtilization, Modifier.weight(1f))
                            }
                        }

                        if (cr.warnings.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            for (w in cr.warnings) {
                                AppText("⚠ $w", fontSize = 10.sp, color = Color(0xFFF44336))
                            }
                        }
                    }
                }
}

@Composable
private fun ColumnResultCard(
    cr: ConcreteMemberDesignResult,
    col: FrameColumnDesign,
    combinations: List<LoadCombinationFrame>,
    verdictTrusted: Boolean = true
) {
    val arabic = com.civileg.app.utils.LocaleHelper.isArabic()
    Card(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                !col.isSafe -> Color(0xFFFFEBEE)
                !verdictTrusted -> MaterialTheme.colorScheme.surfaceVariant
                else -> Color(0xFFE8F5E9)
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when {
                        !col.isSafe -> Icons.Default.Warning
                        !verdictTrusted -> Icons.Default.RadioButtonUnchecked
                        else -> Icons.Default.CheckCircle
                    },
                    contentDescription = null,
                    tint = when {
                        !col.isSafe -> Color(0xFFF44336)
                        !verdictTrusted -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> Color(0xFF4CAF50)
                    },
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(
                    stringResource(R.string.frame_result_member_id, cr.memberName, cr.memberId),
                    fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(stringResource(R.string.frame_column_tag), fontSize = 11.sp, color = Color.Gray)
            }
            Spacer(Modifier.height(4.dp))

            if (!col.assessed) {
                // The check could not run: name the input, print no row and no verdict.
                AppText(col.reason, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }

            AppText(
                stringResource(R.string.frame_concrete_section_info, cr.section.width, cr.section.depth, cr.section.fcu),
                fontSize = 11.sp, color = Color.Gray
            )
            Spacer(Modifier.height(2.dp))

            if (col.governingCombination.isNotEmpty()) {
                AppText(
                    stringResource(
                        R.string.frame_column_pair_fmt,
                        col.axialKn, col.momentKnM, col.governingCombination, col.governingEnd
                    ),
                    fontSize = 11.sp, fontWeight = FontWeight.Bold
                )
            }
            if (col.maddKnM > 0.0) {
                AppText(
                    stringResource(R.string.frame_column_madd_fmt, col.maddKnM, col.designMomentKnM),
                    fontSize = 11.sp, color = Color(0xFF6A1B9A)
                )
            }
            if (col.slendernessClass != null) {
                val className = stringResource(
                    when (col.slendernessClass) {
                        SlendernessClass.Short -> R.string.frame_slender_short
                        SlendernessClass.Slender -> R.string.frame_slender_slender
                        SlendernessClass.NotPermitted -> R.string.frame_slender_not_permitted
                    }
                )
                AppText(
                    stringResource(R.string.frame_column_slenderness_fmt, className, col.lambda),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = when (col.slendernessClass) {
                        SlendernessClass.Short -> Color(0xFF2E7D32)
                        SlendernessClass.Slender -> Color(0xFFE65100)
                        SlendernessClass.NotPermitted -> Color(0xFFC62828)
                    }
                )
                if (col.slendernessBasis.isNotEmpty()) {
                    AppText(stringResource(R.string.frame_column_basis_fmt, col.slendernessBasis), fontSize = 10.sp, color = Color.Gray)
                }
            }

            if (col.numBars > 0) {
                Spacer(Modifier.height(4.dp))
                AppText(
                    stringResource(R.string.frame_column_steel_fmt, col.numBars, col.barDia.toInt(), col.asProvidedMm2, col.asRequiredMm2),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0)
                )
                if (col.tiesDia > 0.0) {
                    AppText(stringResource(R.string.frame_column_ties_fmt, col.tiesDia.toInt(), col.tiesSpacingMm.toInt()), fontSize = 11.sp)
                }
                Spacer(Modifier.height(6.dp))
                FrameRebarSectionDrawing(
                    result = cr,
                    modifier = Modifier.fillMaxWidth().height(200.dp)
                )
                Spacer(Modifier.height(4.dp))

                Row {
                    AppText(stringResource(R.string.frame_column_pm), fontSize = 11.sp)
                    UtilizationBar(col.pmUtilization, Modifier.weight(1f))
                }
                if (col.axialAssessed) {
                    Spacer(Modifier.height(2.dp))
                    Row {
                        AppText(stringResource(R.string.frame_axial), fontSize = 11.sp)
                        UtilizationBar(col.axialUtilization, Modifier.weight(1f))
                    }
                    AppText(
                        stringResource(R.string.frame_column_axial_fmt, col.axialCapacityKn, col.axialUtilization * 100.0),
                        fontSize = 10.sp, color = Color.Gray
                    )
                }
                if (col.shearComputed) {
                    Spacer(Modifier.height(2.dp))
                    Row {
                        AppText(stringResource(R.string.frame_shear_label), fontSize = 11.sp)
                        UtilizationBar(col.shearUtilization, Modifier.weight(1f))
                    }
                    AppText(
                        stringResource(R.string.frame_column_shear_fmt, col.shearKn, col.shearUtilization * 100.0),
                        fontSize = 10.sp, color = Color.Gray
                    )
                }
            }

            if (col.codeNotes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                for (n in col.codeNotes) {
                    AppText(n, fontSize = 9.sp, color = Color.Gray)
                }
            }
            if (col.warnings.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                for (w in col.warnings) {
                    AppText("⚠ $w", fontSize = 10.sp, color = Color(0xFFF44336))
                }
            }
        }
    }
}
