package com.civileg.app.ui.compose.screens

import android.content.Intent
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider

import com.civileg.app.R
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.MemberLoadType
import com.civileg.app.domain.entities.NodalLoad
import com.civileg.app.domain.entities.SlabDistribution
import com.civileg.app.ui.compose.components.drawings.SteelSectionDrawing
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.domain.entities.SlabPanel
import com.civileg.app.domain.entities.SupportType
import com.civileg.app.domain.entities.orderQuadJoints
import com.civileg.app.domain.calculations.SteelFrameDesign
import com.civileg.app.domain.modeler.ModelerLayerVisibility
import com.civileg.app.utils.FrameDxfExporter
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.utils.SteelTables
import com.civileg.app.viewmodel.FrameAnalysisViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private fun t(ar: String, en: String): String = if (LocaleHelper.isArabic()) ar else en

private data class GridOption(val labelAr: String, val labelEn: String, val mm: Int)

private val gridOptions = listOf(
    GridOption("1 م", "1 m", 1000),
    GridOption("100 مم", "100 mm", 100),
    GridOption("10 مم", "10 mm", 10),
    GridOption("1 مم", "1 mm", 1)
)

private val snapOptions = listOf(
    GridOption("إيقاف", "Off", 0),
    GridOption("1 م", "1 m", 1000),
    GridOption("100 مم", "100 mm", 100),
    GridOption("10 مم", "10 mm", 10),
    GridOption("1 مم", "1 mm", 1)
)

@Composable
fun FrameModelerTab(
    modifier: Modifier = Modifier,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    nodalLoads: List<NodalLoad>,
    memberLoads: List<MemberLoad>,
    slabs: List<SlabPanel>,

    externalFitRequest: Int = 0,
    viewModel: FrameAnalysisViewModel
) {
    var tool by rememberSaveable { mutableStateOf(ModelerTool.Select) }
    var supportType by rememberSaveable { mutableStateOf(SupportType.Pin) }
    var gridMm by rememberSaveable { mutableIntStateOf(1000) }
    var snapMm by rememberSaveable { mutableIntStateOf(100) }
    var pendingStart by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingSlabNodes by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var memberDragPreview by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var additiveSelection by remember { mutableStateOf(false) }
    var clipboardVersion by remember { mutableIntStateOf(0) }
    var fitRequest by remember { mutableIntStateOf(0) }
    var viewport by remember { mutableStateOf(ModelerViewport()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var cursorWorld by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var layerMask by rememberSaveable { mutableIntStateOf(ModelerLayerVisibility.ALL) }
    var toolbarExpanded by rememberSaveable { mutableStateOf(true) }
    val layers = ModelerLayerVisibility.fromMask(layerMask)
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val rootFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        rootFocusRequester.requestFocus()
    }

    LaunchedEffect(viewport, canvasSize, gridMm, layers) {
        if (canvasSize.width > 0 && canvasSize.height > 0) {
            viewModel.updateModelerSceneView(
                scale = viewport.scale,
                panX = viewport.panX,
                panY = viewport.panY,
                width = canvasSize.width,
                height = canvasSize.height,
                gridMm = gridMm,
                layers = layers
            )
        }
    }

    LaunchedEffect(externalFitRequest) {
        if (externalFitRequest > 0) fitRequest++
    }

    var loadNodeTarget by remember { mutableStateOf<Int?>(null) }
    var loadMemberTarget by remember { mutableStateOf<Int?>(null) }
    var editingNodalLoad by remember { mutableStateOf<Pair<Int, NodalLoad>?>(null) }
    var editingMemberLoad by remember { mutableStateOf<Pair<Int, MemberLoad>?>(null) }
    var hingeTarget by remember { mutableStateOf<FrameMember?>(null) }
    var editingMemberProps by remember { mutableStateOf<FrameMember?>(null) }
    var slabDraft by remember { mutableStateOf<List<Int>?>(null) }
    var editSlabTarget by remember { mutableStateOf<SlabPanel?>(null) }

    val selectedNodeIds by viewModel.selectedNodeIds.observeAsState(emptySet())
    val selectedMemberIds by viewModel.selectedMemberIds.observeAsState(emptySet())
    val selectedNodeId = selectedNodeIds.singleOrNull()
    val selectedMemberId = selectedMemberIds.singleOrNull()
    val dimensions by viewModel.dimensions.observeAsState(emptyList())
    val historyVersion by viewModel.historyState.observeAsState(0)
    val context = LocalContext.current
    val exportScope = rememberCoroutineScope()
    var isDxfExporting by remember { mutableStateOf(false) }
    val exportDxfLabel = stringResource(R.string.frame_export_dxf)
    val shareDxfLabel = stringResource(R.string.frame_share_dxf)
    val dxfSubject = stringResource(R.string.frame_dxf_subject)
    val dxfErrorFormat = stringResource(R.string.frame_dxf_error)

    val hint = when (tool) {
        ModelerTool.Select -> t("اضغط على عقدة أو عضو أو بلاطة للتحديد", "Tap a joint, member, or slab to select")
        ModelerTool.Pan -> t("اسحب بإصبع أو إصبعين للتحريك، وقرّب بإصبعين للتكبير", "Drag to pan and pinch to zoom")
        ModelerTool.Move -> t(
            "اسحب عقدة بإصبع، وبإصبعين للتحريك/التكبير",
            "Drag a joint, or use two fingers to pan/zoom"
        )
        ModelerTool.Joint -> t("اضغط على الشبكة لإضافة عقدة", "Tap the grid to add a joint")
        ModelerTool.Member -> if (pendingStart == null) {
            t("اختر عقدة البداية، أو اسحب منها؛ بإصبعين للتحريك/التكبير", "Pick or drag from the start joint; two fingers pan/zoom")
        } else {
            t("اختر عقدة النهاية", "Pick the end joint")
        }
        ModelerTool.Support -> t("اختر العقدة ثم نوع الاستناد بالأعلى", "Pick a joint, then choose the support type above")
        ModelerTool.Hinge -> t("اضغط على العضو لضبط المفاصل", "Tap a member to edit its end releases")
        ModelerTool.NodalLoad -> t("اضغط على عقدة لإضافة حمل", "Tap a joint to add a nodal load")
        ModelerTool.MemberLoad -> t("اضغط على عضو لإضافة حمل", "Tap a member to add a member load")
        ModelerTool.Slab -> t("اختر 4 عقد للبلاطة بالترتيب", "Pick 4 joints for the slab")
        ModelerTool.Erase -> t("اضغط على عنصر لحذفه", "Tap an element to delete it")
    }

    fun zoomBy(factor: Float) {
        if (canvasSize.width == 0 || canvasSize.height == 0) return
        val cx = canvasSize.width / 2f
        val cy = canvasSize.height / 2f
        val newScale = (viewport.scale * factor).coerceIn(2f, 30000f)
        val wx = (cx - viewport.panX) / viewport.scale
        val wy = (viewport.panY - cy) / viewport.scale
        viewport = ModelerViewport(
            scale = newScale,
            panX = cx - wx * newScale,
            panY = cy + wy * newScale
        )
    }

    fun handleShortcut(event: KeyEvent): Boolean {
        when (event.key) {
            Key.ShiftLeft, Key.ShiftRight, Key.CtrlLeft, Key.CtrlRight -> {
                additiveSelection = event.type == KeyEventType.KeyDown
                return false
            }
        }
        if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed) return false
        return when (event.key) {
            Key.Z -> {
                if (event.isShiftPressed) viewModel.redo() else viewModel.undo()
                true
            }
            Key.Y -> {
                viewModel.redo()
                true
            }
            Key.C -> {
                viewModel.copySelection()
                clipboardVersion++
                true
            }
            Key.V -> {
                viewModel.pasteClipboard()
                true
            }
            Key.A -> {
                viewModel.selectAll()
                true
            }
            else -> false
        }
    }

    fun handleTap(tap: ModelerTap) {
        when (tool) {
            ModelerTool.Pan -> {
                // Pan mode: tap does not change selection or add elements
            }
            ModelerTool.Select -> {
                if (tap.nodeId != null) {
                    viewModel.selectNode(tap.nodeId, additiveSelection)
                } else if (tap.memberId != null) {
                    viewModel.selectMember(tap.memberId, additiveSelection)
                } else if (tap.panelId != null) {
                    editSlabTarget = slabs.find { it.id == tap.panelId }
                } else if (!additiveSelection) {
                    viewModel.clearSelection()
                }
            }
            ModelerTool.Move -> {
                if (tap.nodeId != null) {
                    viewModel.selectNode(tap.nodeId)
                }
            }
            ModelerTool.Joint -> {
                if (tap.nodeId == null) {
                    val id = viewModel.addNode(tap.worldX, tap.worldY)
                    viewModel.selectNode(id)
                } else {
                    viewModel.selectNode(tap.nodeId)
                }
            }
            ModelerTool.Member -> {
                val nodeId = tap.nodeId ?: return
                val start = pendingStart
                if (start == null) {
                    pendingStart = nodeId
                } else {
                    if (start != nodeId) {
                        val a = nodes.find { it.id == start }
                        val b = nodes.find { it.id == nodeId }
                        val type = if (a != null && b != null && abs(a.x - b.x) < 1e-6) {
                            FrameMemberType.Column
                        } else {
                            FrameMemberType.Beam
                        }
                        val id = viewModel.addMemberBetween(start, nodeId, type)
                        id?.let { viewModel.selectMember(it) }
                    }
                    pendingStart = null
                }
            }
            ModelerTool.Support -> tap.nodeId?.let {
                viewModel.setNodeSupport(it, supportType)
                viewModel.selectNode(it)
            }
            ModelerTool.Hinge -> tap.memberId?.let { id ->
                hingeTarget = members.find { it.id == id }
            }
            ModelerTool.NodalLoad -> tap.nodeId?.let { loadNodeTarget = it }
            ModelerTool.MemberLoad -> tap.memberId?.let { loadMemberTarget = it }
            ModelerTool.Slab -> {
                val id = tap.nodeId ?: return
                val current = pendingSlabNodes
                val next = if (current.contains(id)) {
                    current - id
                } else {
                    (current + id).distinct()
                }
                if (next.size == 4) {
                    val ordered = orderQuadJoints(next, nodes)
                    slabDraft = ordered
                    pendingSlabNodes = ordered
                } else {
                    pendingSlabNodes = next
                }
            }
            ModelerTool.Erase -> {
                val removedLabel = when {
                    tap.nodeId != null -> t("العقدة ${tap.nodeId}", "joint ${tap.nodeId}")
                    tap.memberId != null -> t("العضو ${tap.memberId}", "member ${tap.memberId}")
                    tap.panelId != null -> t("البلاطة ${tap.panelId}", "slab ${tap.panelId}")
                    else -> null
                }
                when {
                    tap.nodeId != null -> viewModel.removeNode(tap.nodeId)
                    tap.memberId != null -> viewModel.removeMember(tap.memberId)
                    tap.panelId != null -> viewModel.removeSlabPanel(tap.panelId)
                }
                if (removedLabel != null) {
                    viewModel.clearSelection()
                    snackbarScope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = t("تم حذف $removedLabel", "Deleted $removedLabel"),
                            actionLabel = t("تراجع", "Undo"),
                            duration = SnackbarDuration.Long
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undo()
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { handleShortcut(it) }
    ) {
        UnknownLoadCaseBanner(nodalLoads, memberLoads, slabs) { from, to -> viewModel.remapLoadCase(from, to) }
        Surface(color = Color(0xFFE3F2FD)) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { toolbarExpanded = !toolbarExpanded }) {
                        Icon(
                            imageVector = if (toolbarExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (toolbarExpanded) {
                                t("إخفاء أدوات النمذجة", "Hide modeling tools")
                            } else {
                                t("إظهار أدوات النمذجة", "Show modeling tools")
                            },
                            tint = Color(0xFF1565C0)
                        )
                    }
                    AppText(
                        text = toolLabel(tool),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1565C0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 2.dp, end = 8.dp)
                    )
                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = historyVersion >= 0 && viewModel.canUndo
                    ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = t("تراجع", "Undo"), tint = Color(0xFF1565C0)) }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = historyVersion >= 0 && viewModel.canRedo
                    ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = t("إعادة", "Redo"), tint = Color(0xFF1565C0)) }
                    IconButton(onClick = { fitRequest++ }) {
                        Icon(Icons.Default.FitScreen, contentDescription = t("ملاءمة العرض", "Fit view"), tint = Color(0xFF1565C0))
                    }
                    IconButton(
                        enabled = nodes.isNotEmpty() && !isDxfExporting,
                        onClick = {
                            isDxfExporting = true
                            exportScope.launch(Dispatchers.IO) {
                                try {
                                    val file = FrameDxfExporter.generateFrameDxf(
                                        context = context,
                                        nodes = nodes,
                                        members = members,
                                        nodalLoads = nodalLoads,
                                        memberLoads = memberLoads,
                                        slabs = slabs,
                                        dimensions = dimensions,
                                        layers = layers
                                    )
                                    withContext(Dispatchers.Main) {
                                        try {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.provider",
                                                file
                                            )
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/octet-stream"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_SUBJECT, dxfSubject)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, shareDxfLabel))
                                        } catch (e: Exception) {
                                            Toast.makeText(
                                                context,
                                                dxfErrorFormat.format(e.message ?: ""),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                        isDxfExporting = false
                                    }
                                } catch (e: Throwable) {
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(
                                            context,
                                            dxfErrorFormat.format(e.message ?: ""),
                                            Toast.LENGTH_LONG
                                        ).show()
                                        isDxfExporting = false
                                    }
                                }
                            }
                        }
                    ) {
                        if (isDxfExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF1565C0)
                            )
                        } else {
                            Icon(
                                Icons.Default.FileDownload,
                                contentDescription = exportDxfLabel,
                                tint = Color(0xFF1565C0)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = tool == ModelerTool.Support,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppText(
                            t("نوع الاستناد:", "Support:"),
                            fontSize = 11.sp,
                            color = Color(0xFF1565C0),
                            fontWeight = FontWeight.Bold
                        )
                        for (st in SupportType.entries) {
                            FilterChip(
                                selected = supportType == st,
                                onClick = { supportType = st },
                                label = { AppText(st.displayName, fontSize = 10.sp) },
                                modifier = Modifier.padding(horizontal = 2.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF2E7D32),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = toolbarExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    viewModel.copySelection()
                                    clipboardVersion++
                                },
                                enabled = selectedNodeIds.isNotEmpty() || selectedMemberIds.isNotEmpty()
                            ) { Icon(Icons.Default.ContentCopy, contentDescription = t("نسخ", "Copy"), tint = Color(0xFF1565C0)) }
                            IconButton(
                                onClick = { viewModel.pasteClipboard() },
                                enabled = clipboardVersion >= 0 && viewModel.hasClipboard()
                            ) { Icon(Icons.Default.ContentPaste, contentDescription = t("لصق", "Paste"), tint = Color(0xFF1565C0)) }
                            Spacer(Modifier.width(4.dp))
                            IconButton(onClick = { zoomBy(1.35f) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Add, contentDescription = t("تكبير", "Zoom in"), tint = Color(0xFF1565C0))
                            }
                            Spacer(Modifier.width(4.dp))
                            IconButton(onClick = { zoomBy(1f / 1.35f) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Remove, contentDescription = t("تصغير", "Zoom out"), tint = Color(0xFF1565C0))
                            }
                            Spacer(Modifier.width(10.dp))
                            ToolChip(t("تحديد", "Select"), ModelerTool.Select, tool) { tool = it; pendingStart = null }
                            ToolChip(t("تحريك العرض", "Pan"), ModelerTool.Pan, tool) { tool = it; pendingStart = null }
                            ToolChip(t("تحريك", "Move"), ModelerTool.Move, tool) { tool = it; pendingStart = null }
                            ToolChip(t("عقدة", "Joint"), ModelerTool.Joint, tool) { tool = it; pendingStart = null }
                            ToolChip(t("عضو", "Member"), ModelerTool.Member, tool) { tool = it }
                            ToolChip(t("استناد", "Support"), ModelerTool.Support, tool) { tool = it; pendingStart = null }
                            ToolChip(t("مفصل", "Hinge"), ModelerTool.Hinge, tool) { tool = it; pendingStart = null }
                            ToolChip(t("حمل عقدة", "Nodal load"), ModelerTool.NodalLoad, tool) { tool = it; pendingStart = null }
                            ToolChip(t("حمل عضو", "Member load"), ModelerTool.MemberLoad, tool) { tool = it; pendingStart = null }
                            ToolChip(t("بلاطة", "Slab"), ModelerTool.Slab, tool) { tool = it; pendingStart = null }
                            ToolChip(t("حذف", "Erase"), ModelerTool.Erase, tool) { tool = it; pendingStart = null }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GridDropdown(
                                label = t("الشبكة", "Grid"),
                                options = gridOptions,
                                selectedMm = gridMm,
                                onSelect = { gridMm = it }
                            )
                            Spacer(Modifier.width(6.dp))
                            GridDropdown(
                                label = t("الالتقاط", "Snap"),
                                options = snapOptions,
                                selectedMm = snapMm,
                                onSelect = { snapMm = it }
                            )
                            Spacer(Modifier.width(6.dp))
                            LayerDropdown(
                                layers = layers,
                                onToggle = { mask -> layerMask = mask }
                            )
                            Spacer(Modifier.width(10.dp))
                            AppText(
                                text = t(
                                    "النموذج: ${nodes.size} عقدة / ${members.size} عضو / ${slabs.size} بلاطة",
                                    "Model: ${nodes.size} joints / ${members.size} members / ${slabs.size} slabs"
                                ),
                                fontSize = 10.sp,
                                color = Color.Gray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { canvasSize = it }
        ) {
            FrameModelerCanvas(
                nodes = nodes,
                members = members,
                nodalLoads = nodalLoads,
                memberLoads = memberLoads,
                slabs = slabs,
                layers = layers,
                dimensions = dimensions,
                selectedNodeIds = selectedNodeIds,
                selectedMemberIds = selectedMemberIds,
                tool = tool,
                pendingStartNodeId = pendingStart,
                pendingSlabNodeIds = pendingSlabNodes,
                memberDragPreview = memberDragPreview,
                gridSizeMm = gridMm,
                snapMm = snapMm,
                viewport = viewport,
                onViewportChange = { viewport = it },
                onTap = ::handleTap,
                onMarqueeSelect = { minX, minY, maxX, maxY, additive ->
                    val nodeIds = nodes
                        .filter { it.x in minX..maxX && it.y in minY..maxY }
                        .map { it.id }
                        .toSet()
                    val memberIds = members
                        .filter { member ->
                            val a = nodes.find { it.id == member.nodeI }
                            val b = nodes.find { it.id == member.nodeJ }
                            a != null && b != null &&
                                a.x in minX..maxX && a.y in minY..maxY &&
                                b.x in minX..maxX && b.y in minY..maxY
                        }
                        .map { it.id }
                        .toSet()
                    if (additive) {
                        viewModel.setSelection(
                            selectedNodeIds + nodeIds,
                            selectedMemberIds + memberIds
                        )
                    } else {
                        viewModel.setSelection(nodeIds, memberIds)
                    }
                },
                additiveSelection = additiveSelection,
                onCursorWorldChange = { cursorWorld = it },
                onNodeDragStart = { id ->
                    viewModel.beginNodeDrag()
                    viewModel.selectNode(id)
                },
                onNodeDrag = { id, x, y -> viewModel.dragNode(id, x, y) },
                onNodeDragEnd = { viewModel.endNodeDrag() },
                onNodeDragCancel = { viewModel.cancelNodeDrag() },
                onMemberDragStart = { nodeId ->
                    pendingStart = nodeId
                    memberDragPreview = null
                    viewModel.clearSelection()
                },
                onMemberDragUpdate = { x, y ->
                    if (pendingStart != null) memberDragPreview = x to y
                },
                onMemberDragEnd = { endNodeId, x, y ->
                    val startNodeId = pendingStart
                    val startNode = nodes.find { it.id == startNodeId }
                    if (startNodeId != null && startNode != null &&
                        kotlin.math.hypot(x - startNode.x, y - startNode.y) > 1e-6
                    ) {
                        val endId = endNodeId ?: viewModel.addNode(x, y)
                        if (endId != startNodeId) {
                            val endNode = nodes.find { it.id == endId }
                            val isColumn = if (endNode != null) {
                                abs(startNode.x - endNode.x) < 1e-6
                            } else {
                                abs(startNode.x - x) < 1e-6
                            }
                            val memberId = viewModel.addMemberBetween(
                                startNodeId,
                                endId,
                                if (isColumn) FrameMemberType.Column else FrameMemberType.Beam
                            )
                            if (memberId != null) {
                                viewModel.selectMember(memberId)
                            }
                        }
                    }
                    pendingStart = null
                    memberDragPreview = null
                },
                onMemberDragCancel = {
                    pendingStart = null
                    memberDragPreview = null
                },
                fitRequest = fitRequest
            )

            var hintExpanded by rememberSaveable { mutableStateOf(false) }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clickable { hintExpanded = !hintExpanded },
                shape = RoundedCornerShape(8.dp),
                color = Color.White.copy(alpha = if (hintExpanded) 0.92f else 0.6f),
                shadowElevation = 1.dp
            ) {
                if (hintExpanded) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        AppText(hint, fontSize = 11.sp, color = Color(0xFF37474F), fontWeight = FontWeight.Medium)
                        AppText(
                            text = t(
                                "الشبكة: ${gridLabel(gridMm)} • الالتقاط: ${snapLabel(snapMm)}",
                                "Grid: ${gridLabel(gridMm)} • Snap: ${snapLabel(snapMm)}"
                            ),
                            fontSize = 9.sp,
                            color = Color.Gray
                        )
                        AppText(t("اضغط للإخفاء", "Tap to hide"), fontSize = 9.sp, color = Color(0xFF1565C0))
                    }
                } else {
                    Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = t("إظهار تلميح الأداة", "Show tool hint"),
                            tint = Color(0xFF546E7A),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 76.dp)
            )

            if (nodes.isEmpty()) {
                Card(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.95f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppText(t("ابدأ الرسم", "Start drawing"), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(4.dp))
                        AppText(
                            t(
                                "اختر أداة «عقدة» وانقر على الشبكة، ثم ارسم الأعضاء.",
                                "Choose the Joint tool and tap the grid, then draw members."
                            ),
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }
            }

            if (tool == ModelerTool.Select) {
                val selectedNode = nodes.find { it.id == selectedNodeId }
                val selectedMember = members.find { it.id == selectedMemberId }
                when {
                    selectedNode != null -> NodeInspector(
                        node = selectedNode,
                        nodalLoads = nodalLoads.withIndex()
                            .filter { it.value.nodeId == selectedNode.id },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                        onUpdate = { x, y -> viewModel.updateNode(selectedNode.id, x, y, selectedNode.support) },
                        onSupportChange = { support ->
                            viewModel.updateNode(selectedNode.id, selectedNode.x, selectedNode.y, support)
                        },
                        onEditNodalLoad = { index, load -> editingNodalLoad = index to load },
                        onDeleteNodalLoad = { index -> viewModel.removeNodalLoad(index) },
                        onDelete = {
                            viewModel.removeNode(selectedNode.id)
                            viewModel.clearSelection()
                        },
                        onDismiss = { viewModel.clearSelection() }
                    )
                    selectedMember != null -> MemberInspector(
                        member = selectedMember,
                        length = memberLength(selectedMember, nodes),
                        memberLoads = memberLoads.withIndex()
                            .filter { it.value.memberId == selectedMember.id },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                        onReleaseI = {
                            viewModel.updateMemberReleases(
                                selectedMember.id, !selectedMember.releaseI, selectedMember.releaseJ
                            )
                        },
                        onReleaseJ = {
                            viewModel.updateMemberReleases(
                                selectedMember.id, selectedMember.releaseI, !selectedMember.releaseJ
                            )
                        },
                        onEditMemberLoad = { index, load -> editingMemberLoad = index to load },
                        onDeleteMemberLoad = { index -> viewModel.removeMemberLoad(index) },
                        onEditProperties = { editingMemberProps = selectedMember },
                        onDelete = {
                            viewModel.removeMember(selectedMember.id)
                            viewModel.clearSelection()
                        },
                        onDismiss = { viewModel.clearSelection() }
                    )
                }
            }
        }

        Surface(color = Color(0xFFECEFF1)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val cursor = cursorWorld
                AppText(
                    text = if (cursor != null) {
                        String.format(
                            java.util.Locale.ROOT,
                            "X: %.3f m    Y: %.3f m",
                            cursor.first,
                            cursor.second
                        )
                    } else {
                        "X: —    Y: —"
                    },
                    fontSize = 10.sp,
                    color = Color(0xFF37474F),
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(14.dp))
                AppText(
                    text = t(
                        "تكبير ${String.format(java.util.Locale.ROOT, "%.0f", viewport.scale / 60f * 100f)}%",
                        "Zoom ${String.format(java.util.Locale.ROOT, "%.0f", viewport.scale / 60f * 100f)}%"
                    ),
                    fontSize = 10.sp,
                    color = Color.Gray
                )
                Spacer(Modifier.width(14.dp))
                AppText(
                    text = t(
                        "شبكة ${gridLabel(gridMm)} • التقاط ${snapLabel(snapMm)}",
                        "Grid ${gridLabel(gridMm)} • Snap ${snapLabel(snapMm)}"
                    ),
                    fontSize = 10.sp,
                    color = Color.Gray
                )
                Spacer(Modifier.width(14.dp))
                AppText(
                    text = t(
                        "${nodes.size} عقدة / ${members.size} عضو / ${slabs.size} بلاطة",
                        "${nodes.size} joints / ${members.size} members / ${slabs.size} slabs"
                    ),
                    fontSize = 10.sp,
                    color = Color(0xFF1565C0),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    loadNodeTarget?.let { nodeId ->
        NodalLoadDialog(
            nodeId = nodeId,
            onDismiss = { loadNodeTarget = null },
            onConfirm = { fx, fy, mz, loadCase ->
                viewModel.addNodalLoad(nodeId, fx, fy, mz, loadCase)
                loadNodeTarget = null
            }
        )
    }

    loadMemberTarget?.let { memberId ->
        MemberLoadDialog(
            memberId = memberId,
            onDismiss = { loadMemberTarget = null },
            onConfirm = { type, value, position, loadCase ->
                viewModel.addMemberLoad(memberId, type, value, position, loadCase)
                loadMemberTarget = null
            }
        )
    }

    editingNodalLoad?.let { (index, load) ->
        NodalLoadDialog(
            nodeId = load.nodeId,
            initial = load,
            onDismiss = { editingNodalLoad = null },
            onConfirm = { fx, fy, mz, loadCase ->
                viewModel.updateNodalLoad(
                    index,
                    load.copy(fx = fx, fy = fy, mz = mz, loadCase = loadCase)
                )
                editingNodalLoad = null
            }
        )
    }

    editingMemberLoad?.let { (index, load) ->
        MemberLoadDialog(
            memberId = load.memberId,
            initial = load,
            onDismiss = { editingMemberLoad = null },
            onConfirm = { type, value, position, loadCase ->
                viewModel.updateMemberLoad(
                    index,
                    load.copy(loadType = type, value = value, position = position, loadCase = loadCase)
                )
                editingMemberLoad = null
            }
        )
    }

    editingMemberProps?.let { member ->
        MemberPropertiesDialog(
            member = member,
            memberLengthM = memberLength(member, nodes),
            onDismiss = { editingMemberProps = null },
            onSave = { updated ->
                viewModel.updateMember(updated)
                editingMemberProps = null
            }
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

    slabDraft?.let { ids ->
        SlabDialog(
            onDismiss = {
                slabDraft = null
                pendingSlabNodes = emptyList()
            },
            onConfirm = { thickness, load, loadCase, distribution ->
                val id = viewModel.addSlabPanel(
                    nodeIds = ids,
                    loadKNm2 = load,
                    loadCase = loadCase,
                    thicknessMm = thickness,
                    distribution = distribution
                )
                if (id != null) {
                    slabDraft = null
                    pendingSlabNodes = emptyList()
                    tool = ModelerTool.Select
                }
            }
        )
    }

    editSlabTarget?.let { panel ->
        EditSlabDialog(
            panel = panel,
            onDismiss = { editSlabTarget = null },
            onSave = { updated ->
                viewModel.updateSlabPanel(updated)
                editSlabTarget = null
            },
            onDelete = {
                viewModel.removeSlabPanel(panel.id)
            }
        )
    }
}

@Composable
private fun MemberPropsDialog(
    member: FrameMember,
    onDismiss: () -> Unit,
    onSave: (FrameMember) -> Unit
) {
    var material by remember(member) { mutableStateOf(member.materialType) }
    var type by remember(member) { mutableStateOf(member.memberType) }
    var widthMm by remember(member) {
        mutableStateOf(member.concreteSection?.width?.let(::formatCoord) ?: "250")
    }
    var depthMm by remember(member) {
        mutableStateOf(member.concreteSection?.depth?.let(::formatCoord) ?: "500")
    }
    var steelSection by remember(member) {
        mutableStateOf(member.steelSectionName ?: SteelFrameDesign.AUTO_SECTION)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(t("خصائص العضو ${member.id}", "Member ${member.id} properties")) },
        text = {
            Column {
                AppText(t("المادة", "Material"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = material == FrameMaterialType.Concrete,
                        onClick = { material = FrameMaterialType.Concrete },
                        label = { AppText(t("خرسانة", "Concrete"), fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = material == FrameMaterialType.Steel,
                        onClick = { material = FrameMaterialType.Steel },
                        label = { AppText(t("حديد", "Steel"), fontSize = 11.sp) }
                    )
                }
                Spacer(Modifier.height(6.dp))
                AppText(t("نوع العضو", "Member type"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (mt in FrameMemberType.entries) {
                        FilterChip(
                            selected = type == mt,
                            onClick = { type = mt },
                            label = { AppText(mt.name, fontSize = 10.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (material == FrameMaterialType.Concrete) {
                    Row {
                        NumberField(widthMm, { widthMm = it }, t("العرض (مم)", "Width (mm)"), Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        NumberField(depthMm, { depthMm = it }, t("الارتفاع (مم)", "Depth (mm)"), Modifier.weight(1f))
                    }
                } else {
                    OutlinedTextField(
                        value = steelSection,
                        onValueChange = { steelSection = it },
                        label = { AppText(t("المقطع الحديدي", "Steel Section")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            AppButton(
                label = t("حفظ", "Save"),
                fillMaxWidth = false,
                style = AppButtonStyle.Text,
                onClick = {
                    val w = widthMm.toDoubleOrNull() ?: 250.0
                    val d = depthMm.toDoubleOrNull() ?: 500.0
                    val updated = member.copy(
                        materialType = material,
                        memberType = type,
                        concreteSection = if (material == FrameMaterialType.Concrete) ConcreteSectionProps(w, d) else null,
                        steelSectionName = if (material == FrameMaterialType.Steel) {
                            steelSection.trim().takeUnless { SteelFrameDesign.isAutoSection(it) }
                        } else null
                    )
                    onSave(updated)
                }
            )
        },
        dismissButton = {
            AppButton(
                label = t("إلغاء", "Cancel"),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

@Composable
private fun NodeInspector(
    node: FrameNode,
    nodalLoads: List<IndexedValue<NodalLoad>>,
    modifier: Modifier = Modifier,
    onUpdate: (Double, Double) -> Unit,
    onSupportChange: (SupportType) -> Unit,
    onEditNodalLoad: (Int, NodalLoad) -> Unit,
    onDeleteNodalLoad: (Int) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var xText by remember(node.id, node.x) { mutableStateOf(formatCoord(node.x)) }
    var yText by remember(node.id, node.y) { mutableStateOf(formatCoord(node.y)) }
    // A press of Apply always answers: it moves the joint, or it says why it did not.
    var coordError by remember(node.id) { mutableStateOf<String?>(null) }
    Card(
        modifier = modifier.widthIn(max = 430.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.97f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    t("العقدة ${node.id}", "Joint ${node.id}"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color(0xFF1565C0)
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = Color.Gray)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumberField(xText, { xText = it }, "X (m)", Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                NumberField(yText, { yText = it }, "Y (m)", Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                AppButton(
                    label = t("تطبيق", "Apply"),
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false,
                    fontSize = 12.sp,
                    onClick = {
                        val x = xText.trim().replace(',', '.').toDoubleOrNull()
                        if (x == null) {
                            coordError = t("أدخل إحداثي X للعقدة (م) قبل التطبيق.", "Enter the joint X coordinate (m) before applying.")
                            return@AppButton
                        }
                        val y = yText.trim().replace(',', '.').toDoubleOrNull()
                        if (y == null) {
                            coordError = t("أدخل إحداثي Y للعقدة (م) قبل التطبيق.", "Enter the joint Y coordinate (m) before applying.")
                            return@AppButton
                        }
                        if (x == node.x && y == node.y) {
                            coordError = t("العقدة على هذه الإحداثيات بالفعل.", "The joint is already at these coordinates.")
                            return@AppButton
                        }
                        coordError = null
                        onUpdate(x, y)
                    }
                )
            }
            coordError?.let { message ->
                AppText(
                    text = message,
                    fontSize = 10.sp,
                    color = Color(0xFFB3261E)
                )
            }
            Spacer(Modifier.height(4.dp))
            AppText(t("الاستناد", "Support"), fontSize = 10.sp, color = Color.Gray)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (st in SupportType.entries) {
                    FilterChip(
                        selected = node.support == st,
                        onClick = { onSupportChange(st) },
                        label = { AppText(st.displayName, fontSize = 9.sp) },
                        modifier = Modifier.padding(horizontal = 2.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF2E7D32),
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
            if (nodalLoads.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                AppText(t("أحمال العقدة", "Joint loads"), fontSize = 10.sp, color = Color.Gray)
                for (entry in nodalLoads.take(3)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            "${entry.value.loadCase}: " +
                                "Fx=${fmtLoad(entry.value.fx)}  " +
                                "Fy=${fmtLoad(entry.value.fy)}  " +
                                "Mz=${fmtLoad(entry.value.mz)}",
                            fontSize = 9.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onEditNodalLoad(entry.index, entry.value) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = Color(0xFF1565C0), modifier = Modifier.size(15.dp))
                        }
                        IconButton(
                            onClick = { onDeleteNodalLoad(entry.index) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFC62828), modifier = Modifier.size(15.dp))
                        }
                    }
                }
                if (nodalLoads.size > 3) {
                    AppText(t("+${nodalLoads.size - 3} أحمال أخرى", "+${nodalLoads.size - 3} more"), fontSize = 9.sp, color = Color.Gray)
                }
            }
            AppButton(
                label = t("حذف العقدة", "Delete joint"),
                onClick = onDelete,
                style = AppButtonStyle.Text,
                fillMaxWidth = false,
                icon = Icons.Default.Delete,
                contentOverride = Color(0xFFC62828),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun MemberInspector(
    member: FrameMember,
    length: Double,
    memberLoads: List<IndexedValue<MemberLoad>>,
    modifier: Modifier = Modifier,
    onReleaseI: () -> Unit,
    onReleaseJ: () -> Unit,
    onEditMemberLoad: (Int, MemberLoad) -> Unit,
    onDeleteMemberLoad: (Int) -> Unit,
    onEditProperties: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = modifier.widthIn(max = 430.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.97f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    t("العضو ${member.id}", "Member ${member.id}"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color(0xFF1565C0)
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onEditProperties, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = null, tint = Color(0xFF1565C0), modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = Color.Gray)
                }
            }
            AppText(
                t(
                    "من ${member.nodeI} إلى ${member.nodeJ} • الطول ${"%.3f".format(length)} م",
                    "Joint ${member.nodeI} → ${member.nodeJ} • ${"%.3f".format(length)} m"
                ),
                fontSize = 10.sp,
                color = Color.Gray
            )
            AppText(
                "${member.materialType.name} • ${member.memberType.name}" +
                    (member.concreteSection?.takeIf { member.materialType == FrameMaterialType.Concrete }
                        ?.let { " • ${it.width.toInt()}×${it.depth.toInt()}" } ?: "") +
                    (if (member.materialType == FrameMaterialType.Steel) {
                        " • " + (member.steelSectionName
                            ?.takeUnless { SteelFrameDesign.isAutoSection(it) }
                            ?: t("تلقائي", "Auto"))
                    } else ""),
                fontSize = 10.sp,
                color = Color.Gray
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = member.releaseI,
                    onClick = onReleaseI,
                    label = { AppText(t("مفصل I", "Hinge I"), fontSize = 9.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFF57C00),
                        selectedLabelColor = Color.White
                    )
                )
                Spacer(Modifier.width(4.dp))
                FilterChip(
                    selected = member.releaseJ,
                    onClick = onReleaseJ,
                    label = { AppText(t("مفصل J", "Hinge J"), fontSize = 9.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFF57C00),
                        selectedLabelColor = Color.White
                    )
                )
            }
            if (memberLoads.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                AppText(t("أحمال العضو", "Member loads"), fontSize = 10.sp, color = Color.Gray)
                for (entry in memberLoads.take(3)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            "${entry.value.loadCase}: ${entry.value.loadType.name} " +
                                "${fmtLoad(entry.value.value)} @ ${fmtLoad(entry.value.position)}m",
                            fontSize = 9.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onEditMemberLoad(entry.index, entry.value) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = Color(0xFF1565C0), modifier = Modifier.size(15.dp))
                        }
                        IconButton(
                            onClick = { onDeleteMemberLoad(entry.index) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFC62828), modifier = Modifier.size(15.dp))
                        }
                    }
                }
                if (memberLoads.size > 3) {
                    AppText(t("+${memberLoads.size - 3} أحمال أخرى", "+${memberLoads.size - 3} more"), fontSize = 9.sp, color = Color.Gray)
                }
            }
            AppButton(
                label = t("حذف العضو", "Delete member"),
                onClick = onDelete,
                style = AppButtonStyle.Text,
                fillMaxWidth = false,
                icon = Icons.Default.Delete,
                contentOverride = Color(0xFFC62828),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun MemberPropertiesDialog(
    member: FrameMember,
    memberLengthM: Double,
    onDismiss: () -> Unit,
    onSave: (FrameMember) -> Unit
) {
    var memberType by remember(member.id) { mutableStateOf(member.memberType) }
    var materialType by remember(member.id) { mutableStateOf(member.materialType) }
    val existingSection = member.concreteSection ?: ConcreteSectionProps(250.0, 500.0)
    var width by remember(member.id) { mutableStateOf(formatCoord(existingSection.width)) }
    var depth by remember(member.id) { mutableStateOf(formatCoord(existingSection.depth)) }
    var fcu by remember(member.id) { mutableStateOf(formatCoord(existingSection.fcu)) }
    var fy by remember(member.id) { mutableStateOf(formatCoord(existingSection.fy)) }
    var cover by remember(member.id) { mutableStateOf(formatCoord(existingSection.cover)) }
    val steelSections = remember { SteelTables.getAllSections() }
    var steelSectionName by remember(member.id) {
        mutableStateOf(member.steelSectionName ?: SteelFrameDesign.AUTO_SECTION)
    }
    var steelExpanded by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    val widthValue = width.toDoubleOrNull()
    val depthValue = depth.toDoubleOrNull()
    val fcuValue = fcu.toDoubleOrNull()
    val fyValue = fy.toDoubleOrNull()
    val coverValue = cover.toDoubleOrNull()
    val concreteValid = widthValue != null && widthValue > 0.0 &&
        depthValue != null && depthValue > 0.0 &&
        fcuValue != null && fcuValue > 0.0 &&
        fyValue != null && fyValue > 0.0 &&
        coverValue != null && coverValue >= 0.0
    val isValid = if (materialType == FrameMaterialType.Concrete) {
        concreteValid
    } else {
        steelSectionName.isNotBlank()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(t("خصائص العضو ${member.id}", "Member ${member.id} properties")) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(scrollState)
            ) {
                AppText(t("نوع العضو", "Member type"), fontSize = 10.sp, color = Color.Gray)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (type in FrameMemberType.entries) {
                        FilterChip(
                            selected = memberType == type,
                            onClick = { memberType = type },
                            label = { AppText(type.displayName, fontSize = 10.sp) },
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                AppText(t("المادة", "Material"), fontSize = 10.sp, color = Color.Gray)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    for (material in FrameMaterialType.entries) {
                        FilterChip(
                            selected = materialType == material,
                            onClick = { materialType = material },
                            label = { AppText(material.displayName, fontSize = 10.sp) },
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }
                }

                if (materialType == FrameMaterialType.Concrete) {
                    Spacer(Modifier.height(6.dp))
                    Row {
                        NumberField(width, { width = it }, t("العرض b (مم)", "Width b (mm)"), Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        NumberField(depth, { depth = it }, t("العمق h (مم)", "Depth h (mm)"), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row {
                        NumberField(fcu, { fcu = it }, t("fcu (MPa)", "fcu (MPa)"), Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        NumberField(fy, { fy = it }, t("fy (MPa)", "fy (MPa)"), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    NumberField(cover, { cover = it }, t("الغطاء (مم)", "Cover (mm)"), Modifier.fillMaxWidth())
                } else {
                    val isAutoSection = SteelFrameDesign.isAutoSection(steelSectionName)
                    Spacer(Modifier.height(6.dp))
                    Box {
                        AppButton(
                            label = if (isAutoSection) t("تلقائي", "Auto") else steelSectionName,
                            onClick = { steelExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            style = AppButtonStyle.Outline,
                            fontSize = 12.sp
                        )
                        DropdownMenu(
                            expanded = steelExpanded,
                            onDismissRequest = { steelExpanded = false },
                            modifier = Modifier.heightIn(max = 300.dp)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    AppText(
                                        t("تلقائي - اختيار أفضل قطاع", "Auto - select optimal section"),
                                        fontSize = 11.sp
                                    )
                                },
                                onClick = {
                                    steelSectionName = SteelFrameDesign.AUTO_SECTION
                                    steelExpanded = false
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
                                        steelSectionName = section.name
                                        steelExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    AppText(
                        t(
                            "تُؤخذ خصائص القطاع من جدول القطاعات القياسي.",
                            "Section properties are taken from the standard steel table."
                        ),
                        fontSize = 9.sp,
                        color = Color.Gray
                    )
                    if (isAutoSection) {
                        AppText(
                            t(
                                "سيُختار القطاع الأمثل تلقائياً عند التحليل.",
                                "The optimal section is selected automatically during analysis."
                            ),
                            fontSize = 9.sp,
                            color = Color.Gray
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    SteelSectionDrawing(
                        sectionName = if (isAutoSection) "IPE 300" else steelSectionName,
                        memberLengthMm = (memberLengthM * 1000.0).let { if (it > 1.0) it else 6000.0 },
                        memberType = memberType,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                    )
                }
            }
        },
        confirmButton = {
            AppButton(
                label = t("حفظ", "Save"),
                fillMaxWidth = false,
                style = AppButtonStyle.Text,
                enabled = isValid,
                onClick = {
                    val section = if (materialType == FrameMaterialType.Concrete) {
                        ConcreteSectionProps(
                            width = widthValue ?: existingSection.width,
                            depth = depthValue ?: existingSection.depth,
                            fcu = fcuValue ?: existingSection.fcu,
                            fy = fyValue ?: existingSection.fy,
                            cover = coverValue ?: existingSection.cover
                        )
                    } else {
                        member.concreteSection ?: existingSection
                    }
                    onSave(
                        member.copy(
                            memberType = memberType,
                            materialType = materialType,
                            concreteSection = section,
                            steelSectionName = if (materialType == FrameMaterialType.Steel) {
                                steelSectionName.trim()
                                    .takeUnless { SteelFrameDesign.isAutoSection(it) }
                            } else {
                                null
                            }
                        )
                    )
                }
            )
        },
        dismissButton = {
            AppButton(
                label = t("إلغاء", "Cancel"),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

private fun memberLength(member: FrameMember, nodes: List<FrameNode>): Double {
    val a = nodes.find { it.id == member.nodeI } ?: return 0.0
    val b = nodes.find { it.id == member.nodeJ } ?: return 0.0
    return kotlin.math.hypot(b.x - a.x, b.y - a.y)
}

private fun toolLabel(tool: ModelerTool): String = when (tool) {
    ModelerTool.Select -> t("تحديد", "Select")
    ModelerTool.Pan -> t("تحريك العرض", "Pan")
    ModelerTool.Move -> t("تحريك", "Move")
    ModelerTool.Joint -> t("عقدة", "Joint")
    ModelerTool.Member -> t("عضو", "Member")
    ModelerTool.Support -> t("استناد", "Support")
    ModelerTool.Hinge -> t("مفصل", "Hinge")
    ModelerTool.NodalLoad -> t("حمل عقدة", "Nodal load")
    ModelerTool.MemberLoad -> t("حمل عضو", "Member load")
    ModelerTool.Slab -> t("بلاطة", "Slab")
    ModelerTool.Erase -> t("حذف", "Erase")
}

private fun fmtLoad(value: Double): String = formatCoord(value)

private fun formatCoord(value: Double): String =
    if (kotlin.math.abs(value - kotlin.math.round(value)) < 1e-6) {
        kotlin.math.round(value).toInt().toString()
    } else {
        "%.3f".format(value)
    }

@Composable
private fun ToolChip(
    label: String,
    value: ModelerTool,
    selected: ModelerTool,
    onClick: (ModelerTool) -> Unit
) {
    FilterChip(
        selected = selected == value,
        onClick = { onClick(value) },
        label = { AppText(label, fontSize = 10.sp, maxLines = 1) },
        modifier = Modifier.padding(horizontal = 2.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Color(0xFF1565C0),
            selectedLabelColor = Color.White
        )
    )
}

@Composable
private fun GridDropdown(
    label: String,
    options: List<GridOption>,
    selectedMm: Int,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val option = options.find { it.mm == selectedMm } ?: options.first()
    Box {
        AssistChip(
            onClick = { expanded = true },
            label = {
                AppText(
                    "$label: ${if (LocaleHelper.isArabic()) option.labelAr else option.labelEn}",
                    fontSize = 10.sp
                )
            }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (o in options) {
                DropdownMenuItem(
                    text = {
                        AppText(if (LocaleHelper.isArabic()) o.labelAr else o.labelEn, fontSize = 12.sp)
                    },
                    onClick = {
                        expanded = false
                        onSelect(o.mm)
                    }
                )
            }
        }
    }
}

@Composable
private fun LayerDropdown(
    layers: ModelerLayerVisibility,
    onToggle: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val mask = layers.toMask()
    val items = listOf(
        Triple(t("الشبكة", "Grid"), ModelerLayerVisibility.GRID, layers.grid),
        Triple(t("العقد", "Joints"), ModelerLayerVisibility.JOINTS, layers.joints),
        Triple(t("الأعضاء", "Members"), ModelerLayerVisibility.MEMBERS, layers.members),
        Triple(t("الاستنادات", "Supports"), ModelerLayerVisibility.SUPPORTS, layers.supports),
        Triple(t("الأحمال", "Loads"), ModelerLayerVisibility.LOADS, layers.loads),
        Triple(t("البلاطات", "Slabs"), ModelerLayerVisibility.SLABS, layers.slabs),
        Triple(t("الأبعاد", "Dimensions"), ModelerLayerVisibility.DIMENSIONS, layers.dimensions)
    )
    Box {
        AssistChip(
            onClick = { expanded = true },
            label = { AppText(t("الطبقات", "Layers"), fontSize = 10.sp) },
            leadingIcon = {
                Icon(
                    Icons.Default.Layers,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for ((label, bit, enabled) in items) {
                DropdownMenuItem(
                    text = { AppText(label, fontSize = 12.sp) },
                    trailingIcon = {
                        if (enabled) Icon(Icons.Default.Check, contentDescription = null)
                    },
                    onClick = { onToggle(mask xor bit) }
                )
            }
            DropdownMenuItem(
                text = {
                    AppText(
                        t("إظهار الكل", "Show all"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                onClick = { onToggle(ModelerLayerVisibility.ALL) }
            )
        }
    }
}

private fun gridLabel(mm: Int): String =
    if (mm >= 1000) "${mm / 1000} m" else "$mm mm"

private fun snapLabel(mm: Int): String =
    if (mm == 0) "Off" else gridLabel(mm)

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label, fontSize = 12.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = modifier
    )
}

@Composable
private fun NodalLoadDialog(
    nodeId: Int,
    initial: NodalLoad? = null,
    onDismiss: () -> Unit,
    onConfirm: (Double, Double, Double, String) -> Unit
) {
    var fx by remember(initial) { mutableStateOf(initial?.fx?.let(::formatCoord) ?: "0") }
    var fy by remember(initial) { mutableStateOf(initial?.fy?.let(::formatCoord) ?: "-10") }
    var mz by remember(initial) { mutableStateOf(initial?.mz?.let(::formatCoord) ?: "0") }
    var loadCase by remember(initial) { mutableStateOf(validLoadCaseOrDl(initial?.loadCase)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            AppText(
                if (initial == null) t("حمل عقدة $nodeId", "Nodal load at joint $nodeId")
                else t("تعديل حمل العقدة $nodeId", "Edit load at joint $nodeId")
            )
        },
        text = {
            Column {
                Row {
                    NumberField(fx, { fx = it }, "Fx (kN)", Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    NumberField(fy, { fy = it }, t("Fy (kN)", "Fy (kN)"), Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Row {
                    NumberField(mz, { mz = it }, t("Mz (kN·m)", "Mz (kN·m)"), Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    LoadCaseChips(loadCase, { loadCase = it })
                }
            }
        },
        confirmButton = {
            AppButton(
                label = if (initial == null) t("إضافة", "Add") else t("تحديث", "Update"),
                fillMaxWidth = false,
                style = AppButtonStyle.Text,
                onClick = {
                    onConfirm(
                        fx.toDoubleOrNull() ?: 0.0,
                        fy.toDoubleOrNull() ?: 0.0,
                        mz.toDoubleOrNull() ?: 0.0,
                        loadCase.ifBlank { "DL" }
                    )
                }
            )
        },
        dismissButton = {
            AppButton(
                label = t("إلغاء", "Cancel"),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

@Composable
private fun MemberLoadDialog(
    memberId: Int,
    initial: MemberLoad? = null,
    onDismiss: () -> Unit,
    onConfirm: (MemberLoadType, Double, Double, String) -> Unit
) {
    var loadType by remember(initial) { mutableStateOf(initial?.loadType ?: MemberLoadType.UDL) }
    var value by remember(initial) { mutableStateOf(initial?.value?.let(::formatCoord) ?: "20") }
    var position by remember(initial) { mutableStateOf(initial?.position?.let(::formatCoord) ?: "0") }
    var loadCase by remember(initial) { mutableStateOf(validLoadCaseOrDl(initial?.loadCase)) }
    var typeExpanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            AppText(
                if (initial == null) t("حمل عضو $memberId", "Member load $memberId")
                else t("تعديل حمل العضو $memberId", "Edit member load $memberId")
            )
        },
        text = {
            Column {
                Box {
                    AppButton(
                        label = when (loadType) {
                            MemberLoadType.UDL -> t("حمل موزع منتظم", "Uniform load")
                            MemberLoadType.PointLoad -> t("حمل مركز", "Point load")
                            MemberLoadType.Moment -> t("عزم", "Moment")
                            MemberLoadType.LinearVarying -> t("موزع متغير", "Varying load")
                            MemberLoadType.Trapezoidal -> t("شبه منحرف (بلاطة)", "Trapezoidal (slab)")
                        },
                        onClick = { typeExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        style = AppButtonStyle.Outline,
                        fontSize = 12.sp
                    )
                    DropdownMenu(expanded = typeExpanded, onDismissRequest = { typeExpanded = false }) {
                        for (type in MemberLoadType.entries) {
                            DropdownMenuItem(
                                text = {
                                    AppText(
                                        when (type) {
                                            MemberLoadType.UDL -> t("حمل موزع منتظم", "Uniform load")
                                            MemberLoadType.PointLoad -> t("حمل مركز", "Point load")
                                            MemberLoadType.Moment -> t("عزم", "Moment")
                                            MemberLoadType.LinearVarying -> t("موزع متغير", "Varying load")
                                            MemberLoadType.Trapezoidal -> t("شبه منحرف (بلاطة)", "Trapezoidal (slab)")
                                        },
                                        fontSize = 12.sp
                                    )
                                },
                                onClick = {
                                    typeExpanded = false
                                    loadType = type
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row {
                    NumberField(value, { value = it }, t("القيمة", "Value"), Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    NumberField(position, { position = it }, t("الموقع (م)", "Position (m)"), Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                LoadCaseChips(loadCase, { loadCase = it })
            }
        },
        confirmButton = {
            AppButton(
                label = if (initial == null) t("إضافة", "Add") else t("تحديث", "Update"),
                fillMaxWidth = false,
                style = AppButtonStyle.Text,
                onClick = {
                    onConfirm(
                        loadType,
                        value.toDoubleOrNull() ?: 0.0,
                        position.toDoubleOrNull() ?: 0.0,
                        loadCase.ifBlank { "DL" }
                    )
                }
            )
        },
        dismissButton = {
            AppButton(
                label = t("إلغاء", "Cancel"),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

@Composable
private fun HingeDialog(
    member: FrameMember,
    onDismiss: () -> Unit,
    onConfirm: (Boolean, Boolean) -> Unit
) {
    var releaseI by remember { mutableStateOf(member.releaseI) }
    var releaseJ by remember { mutableStateOf(member.releaseJ) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(t("مفاصل العضو ${member.id}", "Member ${member.id} releases")) },
        text = {
            Column {
                Row(
                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = releaseI, role = Role.Switch, onValueChange = { releaseI = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(checked = releaseI, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    AppText(t("مفصل عند العقدة ${member.nodeI}", "Hinge at joint ${member.nodeI}"), fontSize = 12.sp)
                }
                Row(
                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = releaseJ, role = Role.Switch, onValueChange = { releaseJ = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(checked = releaseJ, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    AppText(t("مفصل عند العقدة ${member.nodeJ}", "Hinge at joint ${member.nodeJ}"), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            AppButton(
                label = t("تطبيق", "Apply"),
                fillMaxWidth = false,
                style = AppButtonStyle.Text,
                onClick = { onConfirm(releaseI, releaseJ) }
            )
        },
        dismissButton = {
            AppButton(
                label = t("إلغاء", "Cancel"),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

@Composable
private fun SlabDialog(
    onDismiss: () -> Unit,
    onConfirm: (Double, Double, String, SlabDistribution) -> Unit
) {
    var thickness by remember { mutableStateOf("200") }
    var load by remember { mutableStateOf("10") }
    var loadCase by remember { mutableStateOf("DL") }
    var distribution by remember { mutableStateOf(SlabDistribution.TwoWay) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(t("بلاطة جديدة", "New slab panel")) },
        text = {
            Column {
                Row {
                    NumberField(thickness, { thickness = it }, t("السماكة (مم)", "Thickness (mm)"), Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    NumberField(load, { load = it }, t("الحمل (kN/m²)", "Load (kN/m²)"), Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                LoadCaseChips(loadCase, { loadCase = it })
                Spacer(Modifier.height(8.dp))
                AppText(t("توزيع الحمل", "Load distribution"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = distribution == SlabDistribution.OneWay,
                        onClick = { distribution = SlabDistribution.OneWay },
                        label = { AppText(t("اتجاه واحد", "One-way"), fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = distribution == SlabDistribution.TwoWay,
                        onClick = { distribution = SlabDistribution.TwoWay },
                        label = { AppText(t("اتجاهين", "Two-way"), fontSize = 11.sp) }
                    )
                }
            }
        },
        confirmButton = {
            AppButton(
                label = t("إضافة", "Add"),
                fillMaxWidth = false,
                style = AppButtonStyle.Text,
                onClick = {
                    onConfirm(
                        thickness.toDoubleOrNull() ?: 200.0,
                        load.toDoubleOrNull() ?: 10.0,
                        loadCase.ifBlank { "DL" },
                        distribution
                    )
                }
            )
        },
        dismissButton = {
            AppButton(
                label = t("إلغاء", "Cancel"),
                onClick = onDismiss,
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
        }
    )
}

@Composable
private fun EditSlabDialog(
    panel: SlabPanel,
    onDismiss: () -> Unit,
    onSave: (SlabPanel) -> Unit,
    onDelete: () -> Unit
) {
    var thickness by remember { mutableStateOf(panel.thicknessMm.toString()) }
    var load by remember { mutableStateOf(panel.loadKNm2.toString()) }
    var loadCase by remember { mutableStateOf(validLoadCaseOrDl(panel.loadCase)) }
    var distribution by remember { mutableStateOf(panel.distribution) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(t("بلاطة ${panel.id}", "Slab ${panel.id}")) },
        text = {
            Column {
                Row {
                    NumberField(thickness, { thickness = it }, t("السماكة (مم)", "Thickness (mm)"), Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    NumberField(load, { load = it }, t("الحمل (kN/m²)", "Load (kN/m²)"), Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                LoadCaseChips(loadCase, { loadCase = it })
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = distribution == SlabDistribution.OneWay,
                        onClick = { distribution = SlabDistribution.OneWay },
                        label = { AppText(t("اتجاه واحد", "One-way"), fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = distribution == SlabDistribution.TwoWay,
                        onClick = { distribution = SlabDistribution.TwoWay },
                        label = { AppText(t("اتجاهين", "Two-way"), fontSize = 11.sp) }
                    )
                }
            }
        },
        confirmButton = {
            AppButton(
                label = t("حفظ", "Save"),
                fillMaxWidth = false,
                style = AppButtonStyle.Text,
                onClick = {
                    onSave(
                        panel.copy(
                            thicknessMm = thickness.toDoubleOrNull() ?: panel.thicknessMm,
                            loadKNm2 = load.toDoubleOrNull() ?: panel.loadKNm2,
                            loadCase = loadCase.ifBlank { panel.loadCase },
                            distribution = distribution
                        )
                    )
                }
            )
        },
        dismissButton = {
            Row {
                AppButton(
                    label = t("حذف", "Delete"),
                    onClick = onDelete,
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false,
                    icon = Icons.Default.Delete,
                    contentOverride = Color(0xFFC62828)
                )
                AppButton(
                    label = t("إلغاء", "Cancel"),
                    onClick = onDismiss,
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        }
    )
}


private val knownLoadCases = listOf("DL", "LL", "WL")

/** A saved label that is not DL, LL or WL shows as DL in an edit dialog: the selected chip is visible. */
private fun validLoadCaseOrDl(label: String?): String =
    label?.trim()?.uppercase()?.takeIf { it in knownLoadCases } ?: "DL"

@Composable
private fun LoadCaseChips(selected: String, onSelect: (String) -> Unit) {
    Column {
        AppText(stringResource(R.string.frame_load_case), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row {
            for (lc in knownLoadCases) {
                FilterChip(
                    selected = selected == lc,
                    onClick = { onSelect(lc) },
                    label = { AppText(lc, fontSize = 11.sp) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
    }
}

/** Offers a one-tap remap for load-case labels that are not DL, LL or WL (e.g. in a saved model). */
@Composable
private fun UnknownLoadCaseBanner(
    nodalLoads: List<NodalLoad>,
    memberLoads: List<MemberLoad>,
    slabs: List<SlabPanel>,
    onRemap: (from: String, to: String) -> Unit
) {
    val unknown = (nodalLoads.map { it.loadCase } + memberLoads.map { it.loadCase } + slabs.map { it.loadCase })
        .map { it.trim() }
        .filter { it.uppercase() !in knownLoadCases }
        .distinct()
    if (unknown.isEmpty()) return
    Surface(color = Color(0xFFFFF3E0)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            for (label in unknown) {
                AppText(
                    stringResource(R.string.frame_unknown_load_case_format, label),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100)
                )
                Row {
                    for (lc in knownLoadCases) {
                        AssistChip(
                            onClick = { onRemap(label, lc) },
                            label = { AppText(lc, fontSize = 11.sp) },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
