package com.civileg.app.viewmodel

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.viewModelScope
import com.civileg.app.R
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.DesignType
import com.civileg.app.db.FrameSettingsCodec
import com.civileg.app.domain.calculations.ConcreteFrameDesign
import com.civileg.app.domain.calculations.FrameAnalysisEngine
import com.civileg.app.domain.calculations.SteelFrameDesign
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.modeler.FrameModelValidator
import com.civileg.app.domain.modeler.FrameSceneView
import com.civileg.app.domain.modeler.ModelerClipboard
import com.civileg.app.domain.modeler.FrameValidationIssue
import com.civileg.app.domain.modeler.ModelerLayerVisibility
import com.civileg.app.domain.modeler.SlabLoadDistributor
import com.civileg.app.domain.modeler.TransverseBeamLoadTransfer
import com.civileg.app.utils.ArabicClauseRefs
import com.google.gson.JsonParser
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import com.civileg.app.domain.calculations.InputGuard
import kotlin.math.hypot

@HiltViewModel
class FrameAnalysisViewModel @Inject constructor(
    application: Application,
    private val designRepository: DesignRepository
) : AndroidViewModel(application) {

    // === Frame Data (mutable state) ===
    private val _nodes = MutableLiveData<List<FrameNode>>(emptyList())
    private val _members = MutableLiveData<List<FrameMember>>(emptyList())
    private val _nodalLoads = MutableLiveData<List<NodalLoad>>(emptyList())
    private val _memberLoads = MutableLiveData<List<MemberLoad>>(emptyList())
    private val _secondaryBeams = MutableLiveData<List<TransverseSecondaryBeam>>(emptyList())
    private val _slabs = MutableLiveData<List<SlabPanel>>(emptyList())
    private val _dimensions = MutableLiveData<List<Dimension>>(emptyList())
    private val _settings = MutableLiveData(FrameAnalysisSettings())
    private val _steelFy = MutableLiveData(355.0)

    // === Model edit refusals ===

    /**
     * A model edit the page refused, in the terms the engineer needs in order to act on it.
     * A refusal is a notice rather than a silent no-op: a canvas that drops a tap reads as a canvas that lost it, and
     * the engineer's next move is to try again rather than to look at the model. The page turns each of these into a
     * sentence in the page's own language.
     */
    sealed interface ModelNotice {
        /** A joint already holds this coordinate; [existingId] is the one that does. */
        data class DuplicateJoint(val existingId: Int) : ModelNotice

        /** A member was asked for between two joints at one point, so it would have no length. */
        data object ZeroLengthMember : ModelNotice
    }

    private val _modelNotice = MutableLiveData<ModelNotice?>(null)
    val modelNotice: LiveData<ModelNotice?> get() = _modelNotice

    /** Clears the notice once the page has shown it, so the same refusal can be shown again on the next attempt. */
    fun clearModelNotice() {
        _modelNotice.value = null
    }

    // === Multi-selection state ===
    private val _selectedNodeIds = MutableLiveData<Set<Int>>(emptySet())
    private val _selectedMemberIds = MutableLiveData<Set<Int>>(emptySet())

    val nodes: LiveData<List<FrameNode>> get() = _nodes
    val members: LiveData<List<FrameMember>> get() = _members
    val nodalLoads: LiveData<List<NodalLoad>> get() = _nodalLoads
    val memberLoads: LiveData<List<MemberLoad>> get() = _memberLoads
    val secondaryBeams: LiveData<List<TransverseSecondaryBeam>> get() = _secondaryBeams
    val slabs: LiveData<List<SlabPanel>> get() = _slabs
    val dimensions: LiveData<List<Dimension>> get() = _dimensions
    val settings: LiveData<FrameAnalysisSettings> get() = _settings
    val steelFy: LiveData<Double> get() = _steelFy
    val selectedNodeIds: LiveData<Set<Int>> get() = _selectedNodeIds
    val selectedMemberIds: LiveData<Set<Int>> get() = _selectedMemberIds

    // === Undo / Redo ===
    private data class ModelSnapshot(
        val nodes: List<FrameNode>,
        val members: List<FrameMember>,
        val nodalLoads: List<NodalLoad>,
        val memberLoads: List<MemberLoad>,
        val slabs: List<SlabPanel>,
        val secondaryBeams: List<TransverseSecondaryBeam>,
        val dimensions: List<Dimension>,
        val selectedNodeIds: Set<Int>,
        val selectedMemberIds: Set<Int>
    )

    private val undoStack = ArrayDeque<ModelSnapshot>()
    private val redoStack = ArrayDeque<ModelSnapshot>()
    private var nodeDragSnapshot: ModelSnapshot? = null
    private var restoringHistory = false
    private val _historyState = MutableLiveData(0)

    /** Increments whenever undo/redo availability changes; UI can observe it. */
    val historyState: LiveData<Int> get() = _historyState

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    private fun snapshot() = ModelSnapshot(
        _nodes.value ?: emptyList(),
        _members.value ?: emptyList(),
        _nodalLoads.value ?: emptyList(),
        _memberLoads.value ?: emptyList(),
        _slabs.value ?: emptyList(),
        _secondaryBeams.value.orEmpty(),
        _dimensions.value ?: emptyList(),
        _selectedNodeIds.value ?: emptySet(),
        _selectedMemberIds.value ?: emptySet()
    )

    private fun recordUndo() {
        if (restoringHistory) return
        undoStack.addLast(snapshot())
        while (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear()
        _historyState.value = (_historyState.value ?: 0) + 1
        invalidateResults()
    }

    private fun invalidateResults() {
        _result.value = null
        _concreteResults.value = emptyList()
        _steelResults.value = emptyList()
        _errorMessage.value = null
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(snapshot())
        restore(previous)
        _historyState.value = (_historyState.value ?: 0) + 1
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(snapshot())
        restore(next)
        _historyState.value = (_historyState.value ?: 0) + 1
    }

    private fun restore(s: ModelSnapshot) {
        restoringHistory = true
        _nodes.value = s.nodes
        _members.value = s.members
        _nodalLoads.value = s.nodalLoads
        _memberLoads.value = s.memberLoads
        _slabs.value = s.slabs
        _secondaryBeams.value = s.secondaryBeams
        _dimensions.value = s.dimensions
        _selectedNodeIds.value = s.selectedNodeIds
        _selectedMemberIds.value = s.selectedMemberIds
        _result.value = null
        _concreteResults.value = emptyList()
        _steelResults.value = emptyList()
        _selectedMemberId.value = null
        restoringHistory = false
    }

    /** Set once per drag when a move was refused, so a drag says why once instead of on every pointer move. */
    private var dragRefusalNoticed = false

    fun beginNodeDrag() {
        dragRefusalNoticed = false
        if (nodeDragSnapshot == null) {
            nodeDragSnapshot = snapshot()
        }
    }

    fun dragNode(nodeId: Int, x: Double, y: Double) {
        val current = _nodes.value?.toMutableList() ?: return
        val index = current.indexOfFirst { it.id == nodeId }
        if (index < 0) return
        // A joint is not dragged onto another joint: the drag stops where the two stop being distinct, and the page
        // says why once. Merging them silently would delete a joint the engineer did not ask to delete.
        val occupied = current.firstOrNull {
            it.id != nodeId && hypot(it.x - x, it.y - y) <= FrameModelValidator.DUPLICATE_TOLERANCE_M
        }
        if (occupied != null) {
            if (!dragRefusalNoticed) {
                dragRefusalNoticed = true
                _modelNotice.value = ModelNotice.DuplicateJoint(occupied.id)
            }
            return
        }
        val node = current[index]
        if (node.x == x && node.y == y) return
        current[index] = node.copy(x = x, y = y)
        _nodes.value = current
        invalidateResults()
    }

    fun endNodeDrag() {
        dragRefusalNoticed = false
        val before = nodeDragSnapshot ?: return
        nodeDragSnapshot = null
        if (before.nodes != snapshot().nodes) {
            undoStack.addLast(before)
            while (undoStack.size > 60) undoStack.removeFirst()
            redoStack.clear()
            _historyState.value = (_historyState.value ?: 0) + 1
        }
    }

    fun cancelNodeDrag() {
        val before = nodeDragSnapshot ?: return
        nodeDragSnapshot = null
        restore(before)
    }

    // === Results ===
    private val _result = MutableLiveData<FrameAnalysisResult?>()
    val result: LiveData<FrameAnalysisResult?> get() = _result

    /** The combination the page is showing, or null for the base solve. */
    private val _selectedCombination = MutableLiveData<String?>(null)
    val selectedCombination: LiveData<String?> get() = _selectedCombination

    /**
     * What every result surface reads: the base solve, or the chosen combination's own solve. Both sources are the
     * same analysis, so selecting a combination changes no number and runs no design.
     */
    val displayResult: LiveData<FrameAnalysisResult?> = MediatorLiveData<FrameAnalysisResult?>().apply {
        val recompute = {
            value = _result.value?.forCombination(_selectedCombination.value)
        }
        addSource(_result) { recompute() }
        addSource(_selectedCombination) { recompute() }
    }

    fun selectCombination(name: String?) {
        _selectedCombination.value = name
    }

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> get() = _isLoading

    private val _activeDiagramType = MutableLiveData(DiagramType.BMD)
    val activeDiagramType: LiveData<DiagramType> get() = _activeDiagramType

    private val _selectedMemberId = MutableLiveData<Int?>(null)
    val selectedMemberId: LiveData<Int?> get() = _selectedMemberId

    @Volatile
    private var modelerSceneView: FrameSceneView? = null

    fun updateModelerSceneView(
        scale: Float,
        panX: Float,
        panY: Float,
        width: Int,
        height: Int,
        gridMm: Int,
        layers: ModelerLayerVisibility = ModelerLayerVisibility()
    ) {
        val view = FrameSceneView(scale, panX, panY, width, height, gridMm, layers)
        if (view.isValid) modelerSceneView = view
    }

    // FIX: Persist drawing view mode across tab switches (was previously local to DrawingTab,
    // causing it to reset to Frame view every time user navigated away and back).
    private val _drawingViewMode = MutableLiveData(0)  // 0=Frame, 1=Long.Section, 2=Cross Section, 3=Plan
    val drawingViewMode: LiveData<Int> get() = _drawingViewMode

    fun setDrawingViewMode(mode: Int) {
        _drawingViewMode.value = mode.coerceIn(0, 3)
    }

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> get() = _errorMessage

    private val _validationIssues = MutableLiveData<List<FrameValidationIssue>>(emptyList())
    val validationIssues: LiveData<List<FrameValidationIssue>> get() = _validationIssues

    fun clearValidationIssues() {
        _validationIssues.value = emptyList()
    }

    // === Multi-selection Methods ===
    fun selectNode(nodeId: Int, addToSelection: Boolean = false) {
        if (addToSelection) {
            _selectedNodeIds.value = (_selectedNodeIds.value ?: emptySet()) + nodeId
        } else {
            _selectedNodeIds.value = setOf(nodeId)
        }
        _selectedMemberIds.value = emptySet()
    }

    fun selectMember(memberId: Int, addToSelection: Boolean = false) {
        if (addToSelection) {
            _selectedMemberIds.value = (_selectedMemberIds.value ?: emptySet()) + memberId
        } else {
            _selectedMemberIds.value = setOf(memberId)
        }
        _selectedNodeIds.value = emptySet()
    }

    fun toggleNodeSelection(nodeId: Int) {
        _selectedNodeIds.value = if ((_selectedNodeIds.value ?: emptySet()).contains(nodeId)) {
            (_selectedNodeIds.value ?: emptySet()) - nodeId
        } else {
            (_selectedNodeIds.value ?: emptySet()) + nodeId
        }
        _selectedMemberIds.value = emptySet()
    }

    fun toggleMemberSelection(memberId: Int) {
        _selectedMemberIds.value = if ((_selectedMemberIds.value ?: emptySet()).contains(memberId)) {
            (_selectedMemberIds.value ?: emptySet()) - memberId
        } else {
            (_selectedMemberIds.value ?: emptySet()) + memberId
        }
        _selectedNodeIds.value = emptySet()
    }

    fun clearSelection() {
        _selectedNodeIds.value = emptySet()
        _selectedMemberIds.value = emptySet()
    }

    fun selectAllNodes() {
        val allIds = _nodes.value?.let { it.map { it.id }.toSet() } ?: emptySet()
        _selectedNodeIds.value = allIds
        _selectedMemberIds.value = emptySet()
    }

    fun selectAllMembers() {
        val allIds = _members.value?.let { it.map { it.id }.toSet() } ?: emptySet()
        _selectedMemberIds.value = allIds
        _selectedNodeIds.value = emptySet()
    }

    fun selectAll() {
        selectAllNodes()
        val allMemberIds = _members.value?.let { it.map { it.id }.toSet() } ?: emptySet()
        _selectedMemberIds.value = allMemberIds
    }

    fun getSelectedNodes(): List<FrameNode> {
        val ids = _selectedNodeIds.value ?: emptySet()
        return _nodes.value?.filter { it.id in ids } ?: emptyList()
    }

    fun getSelectedMembers(): List<FrameMember> {
        val ids = _selectedMemberIds.value ?: emptySet()
        return _members.value?.filter { it.id in ids } ?: emptyList()
    }

    fun setSelection(nodeIds: Set<Int>, memberIds: Set<Int>) {
        _selectedNodeIds.value = nodeIds
        _selectedMemberIds.value = memberIds
    }

    // === Clipboard for Copy/Paste ===
    private var clipboard: ModelerClipboard.Content? = null
    private var pasteCount = 0

    fun copySelection() {
        val content = ModelerClipboard.capture(
            nodes = _nodes.value.orEmpty(),
            members = _members.value.orEmpty(),
            nodalLoads = _nodalLoads.value.orEmpty(),
            memberLoads = _memberLoads.value.orEmpty(),
            slabs = _slabs.value.orEmpty(),
            selectedNodeIds = _selectedNodeIds.value.orEmpty(),
            selectedMemberIds = _selectedMemberIds.value.orEmpty(),
            secondaryBeams = _secondaryBeams.value.orEmpty()
        )
        // A copy with nothing selected must not silently wipe a previous clipboard.
        if (!content.isEmpty) {
            clipboard = content
            pasteCount = 0
        }
    }

    fun pasteClipboard(): Boolean {
        val content = clipboard ?: return false
        val result = ModelerClipboard.paste(
            content = content,
            existingNodes = _nodes.value.orEmpty(),
            existingMembers = _members.value.orEmpty(),
            existingSlabs = _slabs.value.orEmpty(),
            offsetMeters = PASTE_OFFSET_METERS * (pasteCount + 1),
            existingSecondaryBeams = _secondaryBeams.value.orEmpty()
        )
        if (result.isEmpty) return false

        recordUndo()
        _nodes.value = _nodes.value.orEmpty() + result.nodes
        _members.value = _members.value.orEmpty() + result.members
        _nodalLoads.value = _nodalLoads.value.orEmpty() + result.nodalLoads
        _memberLoads.value = _memberLoads.value.orEmpty() + result.memberLoads
        _slabs.value = _slabs.value.orEmpty() + result.slabs
        _secondaryBeams.value = _secondaryBeams.value.orEmpty() + result.secondaryBeams
        _selectedNodeIds.value = result.nodes.map { it.id }.toSet()
        _selectedMemberIds.value = result.members.map { it.id }.toSet()
        pasteCount++
        regenerateDimensions()
        return true
    }

    fun hasClipboard(): Boolean = clipboard != null

    private val _designNotice = MutableLiveData<FrameDesignNotice?>()
    val designNotice: LiveData<FrameDesignNotice?> get() = _designNotice

    /**
     * The record that was just opened, as far as its settings go: which keys it states, which it never wrote, and
     * which it wrote in a form that could not be read. Null when the record stated every setting.
     *
     * The frames page shows these so the engineer reviews what is missing before trusting a verdict; until it does,
     * [verdictTrusted] stays false and nothing should present a recomputed verdict as the record's.
     */
    private val _settingsReview = MutableLiveData<FrameSettingsCodec.Decoded?>(null)
    val settingsReview: LiveData<FrameSettingsCodec.Decoded?> get() = _settingsReview

    /**
     * False while a reopened record's load-bearing settings are unreviewed, and false again after a confirmation
     * until a fresh solve runs. A page must read this before it shows a verdict as valid: the analysis can still be
     * run, but until then its result is not the one the record was designed under.
     */
    private val _verdictTrusted = MutableLiveData(true)
    val verdictTrusted: LiveData<Boolean> get() = _verdictTrusted

    /**
     * The load-bearing settings the engineer has confirmed or corrected, one key at a time. A set rather than a flag:
     * confirming one field of a record that dropped five is not a review of the five, and a verdict that turns trusted
     * on a single edit while the others sit at their defaults is a wrong answer with a green badge on it.
     */
    private val _confirmedSettingKeys = MutableLiveData<Set<String>>(emptySet())
    val confirmedSettingKeys: LiveData<Set<String>> get() = _confirmedSettingKeys

    /**
     * The blocking keys still unconfirmed. This is what the page shows and what keeps [verdictTrusted] false; it is
     * empty only when every setting the record did not state has been confirmed or corrected.
     */
    private val _settingsReviewRemaining = MutableLiveData<List<String>>(emptyList())
    val settingsReviewRemaining: LiveData<List<String>> get() = _settingsReviewRemaining

    /**
     * The engineer confirms one setting the record does not state, at the value now in use. This does not invent a
     * value and it is not a verdict: [verdictTrusted] stays false because the result on screen was computed before
     * the confirmation, and it stays false while any other blocking key is still unconfirmed.
     */
    fun confirmSetting(key: String) {
        val review = _settingsReview.value ?: return
        if (key !in review.blocking) return
        val confirmed = _confirmedSettingKeys.value.orEmpty() + key
        _confirmedSettingKeys.value = confirmed
        _settingsReviewRemaining.value = FrameSettingsCodec.remainingBlocking(review, confirmed)
        _verdictTrusted.value = false
    }

    /** Confirms several settings at once, for a page that shows them together. Each key is still confirmed on its own. */
    fun confirmSettings(keys: Collection<String>) {
        keys.forEach { confirmSetting(it) }
    }

    /**
     * A settings edit after an incomplete record is a correction of the one setting that was edited, not of the rest:
     * it confirms that key only, and a fresh solve is still required before the verdict is trusted.
     */
    private fun noteSettingsEdited(key: String) {
        if (_settingsReview.value != null) confirmSetting(key)
    }

    private val _modelLoadVersion = MutableLiveData(0)
    val modelLoadVersion: LiveData<Int> get() = _modelLoadVersion

    fun clearDesignNotice() {
        _designNotice.value = null
    }

    // === Design Results (combined) ===
    private val _concreteResults = MutableLiveData<List<ConcreteMemberDesignResult>>()
    val concreteResults: LiveData<List<ConcreteMemberDesignResult>> get() = _concreteResults

    private val _steelResults = MutableLiveData<List<SteelMemberDesignResult>>()
    val steelResults: LiveData<List<SteelMemberDesignResult>> get() = _steelResults

    // Computed: has any concrete members?
    val hasConcreteMembers: MediatorLiveData<Boolean> = MediatorLiveData<Boolean>().apply {
        addSource(_members) { value = it.any { m -> m.materialType == FrameMaterialType.Concrete } }
    }

    val hasSteelMembers: MediatorLiveData<Boolean> = MediatorLiveData<Boolean>().apply {
        addSource(_members) { value = it.any { m -> m.materialType == FrameMaterialType.Steel } }
    }

    private val _savedDesignId = MutableLiveData<Long?>(null)
    val savedDesignId: LiveData<Long?> get() = _savedDesignId

    private val draftPrefs =
        application.getSharedPreferences(DRAFT_PREFS, Context.MODE_PRIVATE)
    private val draftGson = Gson()
    private val autosaveHandler = Handler(Looper.getMainLooper())
    private val autosaveRunnable = Runnable { persistDraft() }

    private fun scheduleAutosave() {
        autosaveHandler.removeCallbacks(autosaveRunnable)
        autosaveHandler.postDelayed(autosaveRunnable, 600)
    }

    private var keepUnreadableDraft = false

    private fun persistDraft() {
        if (keepUnreadableDraft) return
        try {
            val draft = FrameDraft(
                nodes = _nodes.value.orEmpty(),
                members = _members.value.orEmpty(),
                nodalLoads = _nodalLoads.value.orEmpty(),
                memberLoads = _memberLoads.value.orEmpty(),
                slabs = _slabs.value.orEmpty(),
                settings = _settings.value ?: FrameAnalysisSettings(),
                steelFy = _steelFy.value ?: 355.0,
                secondaryBeams = _secondaryBeams.value.orEmpty()
            )
            draftPrefs.edit().putString(DRAFT_KEY, draftGson.toJson(draft)).apply()
        } catch (_: Exception) {
        }
    }

    private fun restoreDraft(): Boolean {
        val raw = draftPrefs.getString(DRAFT_KEY, null) ?: return false
        val read = FrameDraftCodec.decode(raw)
        if (read is DraftRead.Failed) {
            // A draft that cannot be read is said out loud: it used to vanish into a catch that returned false and
            // told nobody, which is a user's model gone with no explanation.
            keepUnreadableDraft = true
            _designNotice.value = FrameDesignNotice.DRAFT_NOT_RESTORED
            return false
        }
        val draft = (read as DraftRead.Restored).draft
        if (draft.nodes.isEmpty()) return false
        _nodes.value = draft.nodes
        _members.value = draft.members
        _nodalLoads.value = draft.nodalLoads
        _memberLoads.value = draft.memberLoads
        _slabs.value = draft.slabs
        _secondaryBeams.value = draft.secondaryBeams
        _settings.value = draft.settings
        _steelFy.value = draft.steelFy
        _historyState.value = (_historyState.value ?: 0) + 1
        return true
    }

    private val nodesAutosaveObserver = Observer<List<FrameNode>> { scheduleAutosave() }
    private val membersAutosaveObserver = Observer<List<FrameMember>> { scheduleAutosave() }
    private val nodalLoadsAutosaveObserver = Observer<List<NodalLoad>> { scheduleAutosave() }
    private val memberLoadsAutosaveObserver = Observer<List<MemberLoad>> { scheduleAutosave() }
    private val secondaryBeamsAutosaveObserver = Observer<List<TransverseSecondaryBeam>> { scheduleAutosave() }
    private val slabsAutosaveObserver = Observer<List<SlabPanel>> { scheduleAutosave() }
    private val settingsAutosaveObserver = Observer<FrameAnalysisSettings> { scheduleAutosave() }

    init {
        // Start with a blank drawing page; templates remain available from the toolbar.
        restoreDraft()
        _nodes.observeForever(nodesAutosaveObserver)
        _members.observeForever(membersAutosaveObserver)
        _nodalLoads.observeForever(nodalLoadsAutosaveObserver)
        _memberLoads.observeForever(memberLoadsAutosaveObserver)
        _slabs.observeForever(slabsAutosaveObserver)
        _secondaryBeams.observeForever(secondaryBeamsAutosaveObserver)
        _settings.observeForever(settingsAutosaveObserver)
        scheduleAutosave()
    }

    override fun onCleared() {
        autosaveHandler.removeCallbacks(autosaveRunnable)
        persistDraft()
        _nodes.removeObserver(nodesAutosaveObserver)
        _members.removeObserver(membersAutosaveObserver)
        _nodalLoads.removeObserver(nodalLoadsAutosaveObserver)
        _memberLoads.removeObserver(memberLoadsAutosaveObserver)
        _slabs.removeObserver(slabsAutosaveObserver)
        _secondaryBeams.removeObserver(secondaryBeamsAutosaveObserver)
        _settings.removeObserver(settingsAutosaveObserver)
        super.onCleared()
    }

    // ========================================================================
    // Node Management
    // ========================================================================

    /**
     * Adds a joint, or refuses when another joint already holds that coordinate.
     *
     * Two joints at one point is not a drawing that looks slightly wrong: it is a model that cannot be solved, and it
     * is how a frame of twelve joints at one coordinate was built, one tap at a time, with nothing on the page saying
     * so. The tolerance is the validator's own ([FrameModelValidator.DUPLICATE_TOLERANCE_M]), so what this refuses is
     * exactly what the validator reports.
     *
     * @return the new joint's id, or null when the coordinate is already taken.
     */
    fun addNode(x: Double, y: Double, support: SupportType = SupportType.Free): Int? {
        val current = _nodes.value?.toMutableList() ?: mutableListOf()
        val occupied = current.firstOrNull {
            hypot(it.x - x, it.y - y) <= FrameModelValidator.DUPLICATE_TOLERANCE_M
        }
        if (occupied != null) {
            _modelNotice.value = ModelNotice.DuplicateJoint(occupied.id)
            return null
        }
        recordUndo()
        val id = (current.maxOfOrNull { it.id } ?: 0) + 1
        current.add(FrameNode(id, x, y, support))
        _nodes.value = current
        return id
    }

    /**
     * Moves or re-supports a joint, or refuses when another joint already holds the target coordinate.
     *
     * @return true when the joint holds the values asked for afterwards, false when the move was refused.
     */
    fun updateNode(nodeId: Int, x: Double, y: Double, support: SupportType): Boolean {
        val current = _nodes.value?.toMutableList() ?: return false
        val index = current.indexOfFirst { it.id == nodeId }
        if (index < 0) return false
        val occupied = current.firstOrNull {
            it.id != nodeId && hypot(it.x - x, it.y - y) <= FrameModelValidator.DUPLICATE_TOLERANCE_M
        }
        if (occupied != null) {
            _modelNotice.value = ModelNotice.DuplicateJoint(occupied.id)
            return false
        }
        val updated = current[index].copy(x = x, y = y, support = support)
        if (updated == current[index]) return true
        recordUndo()
        current[index] = updated
        _nodes.value = current
        return true
    }

    fun setNodeSupport(nodeId: Int, support: SupportType) {
        val node = _nodes.value?.find { it.id == nodeId } ?: return
        updateNode(nodeId, node.x, node.y, support)
    }

    fun removeNode(nodeId: Int) {
        if (_nodes.value.orEmpty().none { it.id == nodeId }) return
        recordUndo()
        val removedMemberIds = _members.value.orEmpty()
            .filter { it.nodeI == nodeId || it.nodeJ == nodeId }
            .map { it.id }
            .toSet()
        _nodes.value = _nodes.value?.filter { it.id != nodeId }
        // Remove connected members, their loads, the node load and any slab using the node.
        _members.value = _members.value?.filter { it.nodeI != nodeId && it.nodeJ != nodeId }
        _memberLoads.value = _memberLoads.value?.filter { it.memberId !in removedMemberIds }
        _secondaryBeams.value = _secondaryBeams.value.orEmpty().filter { it.memberId !in removedMemberIds }
        _nodalLoads.value = _nodalLoads.value?.filter { it.nodeId != nodeId }
        _slabs.value = _slabs.value?.filter { !it.nodeIds.contains(nodeId) }
        _selectedNodeIds.value = _selectedNodeIds.value.orEmpty() - nodeId
        _selectedMemberIds.value = _selectedMemberIds.value.orEmpty() - removedMemberIds
        regenerateDimensions()
    }

    // ========================================================================
    // Member Management
    // ========================================================================

    /**
     * Adds a member, or refuses one whose two joints sit at the same point.
     *
     * A zero-length member has no stiffness to add and no length to design against: it is a member that exists in the
     * tables and cannot be solved, which is how ten members came to sit on one coordinate with nothing on the page
     * saying so.
     *
     * @return the new member's id, or null when it was refused.
     */
    fun addMember(
        nodeI: Int, nodeJ: Int,
        materialType: FrameMaterialType,
        memberType: FrameMemberType,
        concreteSection: ConcreteSectionProps? = null,
        steelSectionName: String? = null,
        name: String = ""
    ): Int? {
        val nodesById = _nodes.value.orEmpty().associateBy { it.id }
        val a = nodesById[nodeI]
        val b = nodesById[nodeJ]
        if (nodeI == nodeJ ||
            (a != null && b != null &&
                hypot(a.x - b.x, a.y - b.y) <= FrameModelValidator.ZERO_LENGTH_TOLERANCE_M)
        ) {
            _modelNotice.value = ModelNotice.ZeroLengthMember
            return null
        }
        recordUndo()
        val current = _members.value?.toMutableList() ?: mutableListOf()
        val id = (current.maxOfOrNull { it.id } ?: 0) + 1
        current.add(FrameMember(id, nodeI, nodeJ, materialType, memberType, concreteSection, steelSectionName, name))
        _members.value = current
        regenerateDimensions()
        return id
    }

    fun addMemberBetween(
        nodeI: Int,
        nodeJ: Int,
        memberType: FrameMemberType = FrameMemberType.Beam
    ): Int? {
        if (nodeI == nodeJ) return null
        val exists = _members.value?.any { m ->
            (m.nodeI == nodeI && m.nodeJ == nodeJ) || (m.nodeI == nodeJ && m.nodeJ == nodeI)
        } ?: false
        if (exists) return null
        return addMember(
            nodeI = nodeI,
            nodeJ = nodeJ,
            materialType = FrameMaterialType.Concrete,
            memberType = memberType,
            concreteSection = ConcreteSectionProps(
                width = if (memberType == FrameMemberType.Column) 300.0 else 250.0,
                depth = if (memberType == FrameMemberType.Column) 300.0 else 500.0
            )
        )
    }

    fun updateMember(member: FrameMember) {
        val current = _members.value?.toMutableList() ?: return
        val index = current.indexOfFirst { it.id == member.id }
        if (index < 0) return
        val previous = current[index]
        if (previous == member) return
        recordUndo()
        current[index] = member
        _members.value = current
        // Dimensions are derived from member end joints, so they must follow endpoint edits.
        if (previous.nodeI != member.nodeI || previous.nodeJ != member.nodeJ) {
            regenerateDimensions()
        }
    }

    fun updateMemberReleases(memberId: Int, releaseI: Boolean, releaseJ: Boolean) {
        val current = _members.value?.toMutableList() ?: return
        val index = current.indexOfFirst { it.id == memberId }
        if (index < 0) return
        val updated = current[index].copy(releaseI = releaseI, releaseJ = releaseJ)
        if (updated == current[index]) return
        recordUndo()
        current[index] = updated
        _members.value = current
    }

    fun removeMember(memberId: Int) {
        if (_members.value.orEmpty().none { it.id == memberId }) return
        recordUndo()
        _members.value = _members.value?.filter { it.id != memberId }
        _memberLoads.value = _memberLoads.value?.filter { it.memberId != memberId }
        _secondaryBeams.value = _secondaryBeams.value.orEmpty().filter { it.memberId != memberId }
        _selectedMemberIds.value = _selectedMemberIds.value.orEmpty() - memberId
        regenerateDimensions()
    }

    private fun regenerateDimensions() {
        val members = _members.value ?: emptyList()
        val dims = mutableListOf<Dimension>()
        var dimId = 1
        for (member in members) {
            dims.add(Dimension(
                id = dimId++,
                point1Id = member.nodeI,
                point2Id = member.nodeJ,
                offsetDistance = 0.5,
                dimensionType = DimensionType.Aligned
            ))
        }
        _dimensions.value = dims
    }

    // ========================================================================
    // Load Management
    // ========================================================================

    fun addNodalLoad(nodeId: Int, fx: Double, fy: Double, mz: Double, loadCase: String) {
        recordUndo()
        val current = _nodalLoads.value?.toMutableList() ?: mutableListOf()
        current.add(NodalLoad(nodeId, fx, fy, mz, loadCase.trim().uppercase()))
        _nodalLoads.value = current
    }

    /** Sets every load whose trimmed label equals [from] (a label that is not DL, LL or WL) to [to]. */
    fun remapLoadCase(from: String, to: String) {
        val target = to.trim().uppercase()
        if (target != "DL" && target != "LL" && target != "WL") return
        val key = from.trim()
        recordUndo()
        _nodalLoads.value = _nodalLoads.value?.map { if (it.loadCase.trim() == key) it.copy(loadCase = target) else it }
        _memberLoads.value = _memberLoads.value?.map { if (it.loadCase.trim() == key) it.copy(loadCase = target) else it }
        _slabs.value = _slabs.value?.map { if (it.loadCase.trim() == key) it.copy(loadCase = target) else it }
    }

    fun removeNodalLoad(index: Int) {
        val current = _nodalLoads.value ?: return
        if (index !in current.indices) return
        recordUndo()
        _nodalLoads.value = current.filterIndexed { i, _ -> i != index }
    }

    fun updateNodalLoad(index: Int, load: NodalLoad) {
        val current = _nodalLoads.value?.toMutableList() ?: return
        if (index !in current.indices) return
        if (current[index] == load) return
        recordUndo()
        current[index] = load
        _nodalLoads.value = current
    }

    fun addMemberLoad(memberId: Int, loadType: MemberLoadType, value: Double, position: Double, loadCase: String) {
        recordUndo()
        val current = _memberLoads.value?.toMutableList() ?: mutableListOf()
        current.add(MemberLoad(memberId, loadType, value, position, loadCase.trim().uppercase()))
        _memberLoads.value = current
    }

    fun removeMemberLoad(index: Int) {
        val current = _memberLoads.value ?: return
        if (index !in current.indices) return
        recordUndo()
        _memberLoads.value = current.filterIndexed { i, _ -> i != index }
    }

    fun updateMemberLoad(index: Int, load: MemberLoad) {
        val current = _memberLoads.value?.toMutableList() ?: return
        if (index !in current.indices) return
        if (current[index] == load) return
        recordUndo()
        current[index] = load
        _memberLoads.value = current
    }

    // ========================================================================
    // Slab Panel Management
    // ========================================================================

    fun addSlabPanel(
        nodeIds: List<Int>,
        loadKNm2: Double,
        loadCase: String = "DL",
        thicknessMm: Double = 200.0,
        distribution: SlabDistribution = SlabDistribution.TwoWay
    ): Int? {
        if (nodeIds.size != 4 || nodeIds.distinct().size != 4) return null
        val nodes = _nodes.value ?: return null
        if (nodeIds.any { id -> nodes.none { it.id == id } }) return null
        val current = _slabs.value?.toMutableList() ?: mutableListOf()
        val id = (current.maxOfOrNull { it.id } ?: 0) + 1
        recordUndo()
        current.add(
            SlabPanel(
                id = id,
                nodeIds = nodeIds,
                thicknessMm = thicknessMm,
                loadKNm2 = loadKNm2,
                loadCase = loadCase.trim().uppercase(),
                distribution = distribution
            )
        )
        _slabs.value = current
        return id
    }

    fun removeSlabPanel(panelId: Int) {
        if (_slabs.value.orEmpty().none { it.id == panelId }) return
        recordUndo()
        _slabs.value = _slabs.value?.filter { it.id != panelId }
    }

    fun updateSlabPanel(panel: SlabPanel) {
        val current = _slabs.value?.toMutableList() ?: return
        val index = current.indexOfFirst { it.id == panel.id }
        if (index < 0) return
        if (current[index] == panel) return
        recordUndo()
        current[index] = panel
        _slabs.value = current
    }

    /** Save only a complete, solvable entry. Geometry or code edits can still invalidate it before a later solve. */
    fun upsertSecondaryBeam(beam: TransverseSecondaryBeam): TransverseBeamLoadTransfer.Issue? {
        val resolved = TransverseBeamLoadTransfer.resolve(
            beam, _nodes.value.orEmpty(), _members.value.orEmpty(), _settings.value?.designCode ?: DesignCode.ECP
        )
        if (resolved is TransverseBeamLoadTransfer.Result.Rejected) return resolved.issue
        val current = _secondaryBeams.value.orEmpty()
        val index = current.indexOfFirst { beam.id != null && it.id == beam.id }
        if (index >= 0 && current[index] == beam) return null
        val rows = current.toMutableList()
        if (index >= 0) rows[index] = beam else {
            val reserved = current.mapNotNull { it.id }.toHashSet()
            val id = generateSequence(1) { it + 1 }.first { it !in reserved }
            rows.add(beam.copy(id = id))
        }
        recordUndo()
        _secondaryBeams.value = rows
        return null
    }

    fun removeSecondaryBeam(id: Int?) {
        val current = _secondaryBeams.value.orEmpty()
        if (id == null || current.none { it.id == id }) return
        recordUndo()
        _secondaryBeams.value = current.filterNot { it.id == id }
    }

    fun slabMemberLoads(nodes: List<FrameNode>, members: List<FrameMember>): List<MemberLoad> {
        return _slabs.value.orEmpty().flatMap { panel ->
            SlabLoadDistributor.distribute(panel, nodes, members).memberLoads
        }
    }

    // ========================================================================
    // Settings
    // ========================================================================

    /**
     * Bracing is an input, and a design belongs to the declaration it was computed under. Changing either direction drops
     * the result instead of leaving a verdict on screen that the current settings no longer support; the results tab
     * then asks for a solve. The tab emptying is intended.
     */
    fun setColumnBracing(bracing: ColumnBracing) {
        val current = _settings.value ?: FrameAnalysisSettings()
        if (current.columnBracing == bracing) return
        _settings.value = current.copy(columnBracing = bracing)
        noteSettingsEdited("columnBracing")
        invalidateResults()
    }

    /**
     * The effective buckling length of one member in the direction perpendicular to the frame, in mm. A plane analysis
     * cannot produce it, so it is entered per member; blank means the second direction is not evaluated and the column
     * carries no verdict. Changing it drops the result it invalidates.
     */
    fun setMemberOutOfPlaneHe(memberId: Int, heMm: Double?) {
        val current = _members.value ?: return
        if (current.none { it.id == memberId }) return
        val value = heMm?.takeIf { it > 0.0 }
        if (current.first { it.id == memberId }.outOfPlaneHeMm == value) return
        _members.value = current.map { if (it.id == memberId) it.copy(outOfPlaneHeMm = value) else it }
        invalidateResults()
    }

    /** The direction perpendicular to the frame. Declared on its own: the plane model braces one axis and says nothing about this one. */
    fun setColumnBracingMinor(bracing: ColumnBracing) {
        val current = _settings.value ?: FrameAnalysisSettings()
        if (current.columnBracingMinor == bracing) return
        _settings.value = current.copy(columnBracingMinor = bracing)
        noteSettingsEdited("columnBracingMinor")
        invalidateResults()
    }

    /** SBC 304 chapter 18 scope: whether this frame is part of the seismic-force-resisting system. An input, never inferred. */
    fun setSfrsDesignation(value: Boolean) {
        _settings.value = (_settings.value ?: FrameAnalysisSettings()).copy(isPartOfSfrs = value)
    }

    /** The seismic system row the chapter 18 limits belong to (Table 12-1). Blank means none selected. */
    fun setSeismicSystemCode(code: String) {
        _settings.value = (_settings.value ?: FrameAnalysisSettings()).copy(seismicSystemCode = code)
    }

    fun setJointLoadingType(type: JointLoadingType) {
        _settings.value = (_settings.value ?: FrameAnalysisSettings()).copy(jointLoadingType = type)
    }

    /** Transverse (out of plane) beams at a joint. count 0 removes the entry. depthMm 0 = not supplied. */
    fun setJointTransverseBeams(nodeId: Int, count: Int, widthMm: Double, depthMm: Double = 0.0) {
        val cur = _settings.value ?: FrameAnalysisSettings()
        val rest = cur.jointTransverseBeams.filter { it.nodeId != nodeId }
        val next = if (count <= 0) rest
        else rest + JointTransverseBeams(nodeId, count.coerceAtMost(2), widthMm, depthMm.coerceAtLeast(0.0))
        _settings.value = cur.copy(jointTransverseBeams = next)
    }

    fun updateDesignCode(code: DesignCode) {
        val current = _settings.value
        if (current?.designCode == code) return
        if (_secondaryBeams.value.orEmpty().isNotEmpty()) invalidateResults()
        val newDefaults = FrameAnalysisSettings.defaultLoadCombinations(code)
        _settings.value = when {
            current == null -> FrameAnalysisSettings(designCode = code, loadCombinations = newDefaults)
            // Swap in the code-appropriate combinations, preserving any user-customized set
            FrameAnalysisSettings.isDefaultComboSet(current.loadCombinations) ->
                current.copy(designCode = code, loadCombinations = newDefaults)
            else -> current.copy(designCode = code)
        }
    }

    fun updateSteelFy(fy: Double) {
        _steelFy.value = fy
    }

    fun setDiagramType(type: DiagramType) {
        _activeDiagramType.value = type
    }

    fun setSelectedMember(memberId: Int?) {
        _selectedMemberId.value = memberId
    }

    // ========================================================================
    // Solve & Design
    // ========================================================================

    fun solveFrame() {
        if (_isLoading.value == true) return
        val nodes = _nodes.value.orEmpty()
        val members = _members.value.orEmpty()
        val nodalLoads = _nodalLoads.value.orEmpty()
        val memberLoads = _memberLoads.value.orEmpty()
        val slabs = _slabs.value.orEmpty()
        val secondaryBeams = _secondaryBeams.value.orEmpty()
        val settings = _settings.value ?: FrameAnalysisSettings()
        val issues = FrameModelValidator.validate(
            nodes = nodes,
            members = members,
            nodalLoads = nodalLoads,
            memberLoads = memberLoads,
            slabs = slabs
        )
        if (issues.isNotEmpty()) {
            _validationIssues.value = issues
            return
        }
        _validationIssues.value = emptyList()
        val transfers = secondaryBeams.map { beam ->
            when (val transfer = TransverseBeamLoadTransfer.resolve(beam, nodes, members, settings.designCode)) {
                is TransverseBeamLoadTransfer.Result.Resolved -> transfer
                is TransverseBeamLoadTransfer.Result.Rejected -> {
                    invalidateResults()
                    _errorMessage.value = getApplication<Application>().getString(
                        R.string.frame_secondary_solve_refused,
                        beam.id ?: 0,
                        transfer.issue.secondaryBeamMessage(getApplication<Application>().resources)
                    )
                    return
                }
            }
        }
        _isLoading.value = true
        _errorMessage.value = null

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val slabLoads = slabs.flatMap { panel ->
                    SlabLoadDistributor.distribute(panel, nodes, members).memberLoads
                }

                // Run analysis
                val analysisResult = FrameAnalysisEngine.solveFrame(
                    nodes, members, nodalLoads, memberLoads + slabLoads + transfers.flatMap { it.memberLoads }, settings
                )

                withContext(Dispatchers.Main) {
                    if ((secondaryBeams.isNotEmpty() || _secondaryBeams.value.orEmpty().isNotEmpty()) &&
                        (secondaryBeams != _secondaryBeams.value.orEmpty() || nodes != _nodes.value.orEmpty() ||
                            members != _members.value.orEmpty() || nodalLoads != _nodalLoads.value.orEmpty() ||
                            memberLoads != _memberLoads.value.orEmpty() || slabs != _slabs.value.orEmpty() ||
                            settings != _settings.value)
                    ) return@withContext // An edit landed while the previous model was solving.
                    if (!analysisResult.isSolved) {
                        _errorMessage.value = analysisResult.errorMessage
                        _result.value = analysisResult
                        _isLoading.value = false
                        return@withContext
                    }

                    // Run concrete design
                    val concreteMembers = members.filter { it.materialType == FrameMaterialType.Concrete }
                    val concreteDesignResults = if (concreteMembers.isNotEmpty()) {
                        ConcreteFrameDesign.designAllConcreteMembers(
                            members, analysisResult.memberEndForces, analysisResult.memberDiagrams, settings.designCode,
                            analysisResult.loadEnvelopes, nodes, settings.columnBracing
                        )
                    } else emptyList()

                    // Run steel design
                    val steelMembers = members.filter { it.materialType == FrameMaterialType.Steel }
                    val steelDesignResults = if (steelMembers.isNotEmpty()) {
                        SteelFrameDesign.designAllSteelMembers(
                            members, analysisResult.memberEndForces, analysisResult.memberDiagrams,
                            settings.designCode, _steelFy.value ?: 355.0,
                            analysisResult.loadEnvelopes
                        )
                    } else emptyList()

                    _result.value = analysisResult.copy(
                        concreteDesignResults = concreteDesignResults,
                        steelDesignResults = steelDesignResults
                    )
                    // A new solve has new combinations; a name carried over from the last one may not exist in it.
                    _selectedCombination.value = null
                    _concreteResults.value = concreteDesignResults
                    _steelResults.value = steelDesignResults
                    // The recomputed verdict is trusted only when the record stated its settings, or the engineer
                    // confirmed or corrected the ones it did not, and this solve is the one that ran after that.
                    if (_settingsReview.value == null || _settingsReviewRemaining.value.isNullOrEmpty()) {
                        _verdictTrusted.value = true
                    }
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Frame analysis error: ${e.message ?: ""}"
                }
            } finally {
                withContext(Dispatchers.Main) {
                    _isLoading.value = false
                }
            }
        }
    }

    // ========================================================================
    // Templates
    // ========================================================================

    fun loadSimplePortalFrame(span: Double, height: Double, udl: Double) {
        InputGuard.positive("span", span)
        InputGuard.positive("height", height)
        InputGuard.nonNegative("udl", udl)

        clearAll()
        val (nodes, members, loads) = FrameAnalysisEngine.createSimplePortalFrame(span, height, udl)
        _nodes.value = nodes
        _members.value = members
        _memberLoads.value = loads
    }

    fun loadTwoStoryFrame(span: Double, height1: Double, height2: Double, udl: Double) {
        InputGuard.positive("span", span)
        InputGuard.positive("height1", height1)
        InputGuard.positive("height2", height2)
        InputGuard.nonNegative("udl", udl)

        clearAll()
        val (ns, ms, ls) = FrameAnalysisEngine.createMultiStoryFrame(
            listOf(span), listOf(height1, height2), udl
        )
        _nodes.value = ns
        _members.value = ms
        _memberLoads.value = ls
    }

    fun clearAll() {
        keepUnreadableDraft = false
        recordUndo()
        _nodes.value = emptyList()
        _members.value = emptyList()
        _nodalLoads.value = emptyList()
        _memberLoads.value = emptyList()
        _slabs.value = emptyList()
        _secondaryBeams.value = emptyList()
        _dimensions.value = emptyList()
        _result.value = null
        _concreteResults.value = emptyList()
        _steelResults.value = emptyList()
        _errorMessage.value = null
        _selectedMemberId.value = null
        _selectedCombination.value = null
        modelerSceneView = null
    }

    // ========================================================================
    // Save Frame Design to Database
    // ========================================================================

    fun saveFrameDesign(projectId: Long, name: String) {
        val res = _result.value ?: FrameAnalysisResult()
        val ns = _nodes.value ?: emptyList()
        val ms = _members.value ?: emptyList()
        val nl = _nodalLoads.value ?: emptyList()
        val ml = _memberLoads.value ?: emptyList()
        val slabs = _slabs.value ?: emptyList()
        val beams = _secondaryBeams.value.orEmpty()
        val dims = _dimensions.value ?: emptyList()
        val st = _settings.value ?: FrameAnalysisSettings()

        viewModelScope.launch(Dispatchers.IO) {
            try {
                designRepository.saveFrameAnalysisDesign(
                    projectId = projectId,
                    name = name,
                    nodes = ns,
                    members = ms,
                    nodalLoads = nl,
                    memberLoads = ml,
                    slabs = slabs,
                    secondaryBeams = beams,
                    dimensions = dims,
                    // The retained per-combination solves are memory-only: the saved record is never read back with a
                    // result (loadFrameDesign re-solves), so writing them would multiply the row for nothing.
                    result = res.copy(combinationSolves = emptyList()),
                    designCode = st.designCode.displayName,
                    steelFy = _steelFy.value ?: 355.0,
                    // The settings the analysis was run with, so the record states what produced its verdict.
                    settingsJson = FrameSettingsCodec.encode(st),
                    // A saved record carries the verdict its members reached, not a constant. An unassessed member
                    // leaves the record without a verdict rather than green.
                    isSafe = res.frameVerdict() == FrameVerdict.SAFE,
                    // Null means no member reported one; the column cannot hold null without a migration, so it
                    // stores zero and the verdict key carries "not assessed" for any surface that reads it.
                    utilizationRatio = res.maxMemberUtilization() ?: 0.0,
                    verdict = res.frameVerdict().name
                )
                withContext(Dispatchers.Main) {
                    _errorMessage.value = null
                    _designNotice.value = FrameDesignNotice.SAVED
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to save frame design: ${e.message}"
                }
            }
        }
    }

    fun loadFrameDesign(designId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val design = designRepository.getDesignById(designId)
                    ?: throw IllegalStateException("Design not found")
                if (design.type != DesignType.FRAME_ANALYSIS) {
                    throw IllegalStateException("Not a frame design")
                }
                val data = JSONObject(design.inputData)
                val gson = Gson()
                fun <T> readList(key: String, type: Class<Array<T>>): List<T> {
                    val raw = data.optString(key, "[]")
                    return gson.fromJson(raw, type)?.toList().orEmpty()
                }
                val loadedNodes = readList("nodes", Array<FrameNode>::class.java)
                val loadedMembers = readList("members", Array<FrameMember>::class.java)
                val loadedNodalLoads = readList("nodalLoads", Array<NodalLoad>::class.java)
                val loadedMemberLoads = readList("memberLoads", Array<MemberLoad>::class.java)
                val loadedSlabs = readList("slabs", Array<SlabPanel>::class.java)
                val rawSecondaryBeams = data.opt(TransverseBeamJson.KEY)?.toString()?.let(JsonParser::parseString)
                val loadedSecondaryBeams = TransverseBeamJson.decode(rawSecondaryBeams, gson)
                val loadedDimensions = readList("dimensions", Array<Dimension>::class.java)
                if (loadedNodes.isEmpty()) {
                    throw IllegalStateException("Saved model has no joints")
                }
                val steelFy = data.optDouble("steelFy", _steelFy.value ?: 355.0)
                val code = DesignCode.entries.firstOrNull { it.displayName == design.codeUsed }
                    ?: (_settings.value?.designCode ?: DesignCode.ECP)
                // A record written before the settings block existed carries none, and that is a different fact from
                // a block that is present but incomplete: decode reports both, and names the keys, rather than
                // handing back today's defaults as if they were the record's.
                val settingsRaw = data.optJSONObject(FrameSettingsCodec.KEY)?.toString()
                    ?: data.optString(FrameSettingsCodec.KEY, "").ifBlank { null }
                val decoded = FrameSettingsCodec.decode(settingsRaw)
                // The record's settings replace the session's. Otherwise a braced frame reopens unbraced, and an
                // unbraced one inherits a braced choice made on a different frame earlier in the same session.
                val restored = if ("designCode" in decoded.missing || "designCode" in decoded.invalid) {
                    decoded.settings.copy(designCode = code)
                } else {
                    decoded.settings
                }
                withContext(Dispatchers.Main) {
                    _nodes.value = loadedNodes
                    _members.value = loadedMembers
                    _nodalLoads.value = loadedNodalLoads
                    _memberLoads.value = loadedMemberLoads
                    _slabs.value = loadedSlabs
                    _secondaryBeams.value = loadedSecondaryBeams
                    _dimensions.value = loadedDimensions
                    _settings.value = restored
                    // Which settings the record does not state, so the page can ask for a review instead of letting
                    // a recomputed verdict pass as the record's. Cleared by acknowledgeSettingsReview().
                    _settingsReview.value = if (decoded.needsReview) decoded else null
                    _confirmedSettingKeys.value = emptySet()
                    _settingsReviewRemaining.value = if (decoded.needsReview) decoded.blocking else emptyList()
                    _verdictTrusted.value = !decoded.blocksVerdict
                    _steelFy.value = steelFy
                    _result.value = null
                    _concreteResults.value = emptyList()
                    _steelResults.value = emptyList()
                    _selectedMemberId.value = null
                    modelerSceneView = null
                    undoStack.clear()
                    redoStack.clear()
                    _historyState.value = (_historyState.value ?: 0) + 1
                    _modelLoadVersion.value = (_modelLoadVersion.value ?: 0) + 1
                    _designNotice.value = FrameDesignNotice.LOADED
                    scheduleAutosave()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "Failed to open frame design: ${e.message}"
                }
            }
        }
    }

    // ========================================================================
    // PDF Export (export logic lives in Screen via FrameAnalysisPdfExporter)
    // ========================================================================

    // ========================================================================
    // Stored Inputs for PDF Export (used by Screen's FrameAnalysisPdfExporter)
    // ========================================================================

    data class FrameStoredInputs(
        val nodes: List<FrameNode>,
        val members: List<FrameMember>,
        val nodalLoads: List<NodalLoad>,
        val memberLoads: List<MemberLoad>,
        val slabs: List<SlabPanel>,
        val dimensions: List<Dimension>,
        val settings: FrameAnalysisSettings,
        val result: FrameAnalysisResult?,
        val sceneView: FrameSceneView?,
        val secondaryBeams: List<TransverseSecondaryBeam>
    )

    fun getStoredInputs(): FrameStoredInputs {
        return FrameStoredInputs(
            nodes = _nodes.value ?: emptyList(),
            members = _members.value ?: emptyList(),
            nodalLoads = _nodalLoads.value ?: emptyList(),
            memberLoads = _memberLoads.value ?: emptyList(),
            slabs = _slabs.value ?: emptyList(),
            dimensions = _dimensions.value ?: emptyList(),
            settings = _settings.value ?: FrameAnalysisSettings(),
            result = _result.value,
            sceneView = modelerSceneView,
            secondaryBeams = _secondaryBeams.value.orEmpty()
        )
    }

    companion object {
        /** The file the draft is autosaved into. Named once: the artifact case clears this file to get a fresh page. */
        const val DRAFT_PREFS = "frame_modeler_draft"
        const val DRAFT_KEY = "frame_modeler_draft_v1"
        const val PASTE_OFFSET_METERS = 1.0
    }
}

enum class FrameDesignNotice {
    SAVED,
    LOADED,

    /** The autosaved draft was there and could not be read. The page says so instead of opening blank. */
    DRAFT_NOT_RESTORED
}

enum class DiagramType(
    val displayNameAr: String,
    val displayNameEn: String,
    val code: String
) {
    BMD("مخطط العزوم", "Bending Moment", "BMD"),
    SFD("مخطط القص", "Shear Force", "SFD"),
    AFD("القوة المحورية", "Axial Force", "AFD");

    /** Localized concise label */
    val localizedLabel: String
        get() = if (com.civileg.app.utils.LocaleHelper.isArabic()) "$displayNameAr ($code)" else "$displayNameEn ($code)"

    fun localizedDisplayName(): String = localizedLabel
}
private val TransverseBeamLoadTransfer.Issue.messageRes: Int
    get() = when (this) {
        TransverseBeamLoadTransfer.Issue.Member -> R.string.frame_secondary_error_member
        TransverseBeamLoadTransfer.Issue.Position -> R.string.frame_secondary_error_position
        TransverseBeamLoadTransfer.Issue.Spacing -> R.string.frame_secondary_error_spacing
        TransverseBeamLoadTransfer.Issue.SlabWidth -> R.string.frame_secondary_error_slab_width
        TransverseBeamLoadTransfer.Issue.Section -> R.string.frame_secondary_error_section
        TransverseBeamLoadTransfer.Issue.DeadSlab -> R.string.frame_secondary_error_dead
        TransverseBeamLoadTransfer.Issue.LiveSlab -> R.string.frame_secondary_error_live
        TransverseBeamLoadTransfer.Issue.Distribution -> R.string.frame_secondary_error_distribution
        TransverseBeamLoadTransfer.Issue.SlabSides -> R.string.frame_secondary_error_sides
        TransverseBeamLoadTransfer.Issue.EcpOnly -> R.string.frame_secondary_error_ecp
        TransverseBeamLoadTransfer.Issue.TableRange -> R.string.frame_secondary_error_range
        TransverseBeamLoadTransfer.Issue.LoadMagnitude -> R.string.frame_secondary_error_magnitude
    }

internal fun TransverseBeamLoadTransfer.Issue.secondaryBeamMessage(resources: Resources): String {
    val message = when (this) {
        TransverseBeamLoadTransfer.Issue.EcpOnly,
        TransverseBeamLoadTransfer.Issue.TableRange -> resources.getString(messageRes, TransverseBeamLoadTransfer.ECP_TABLE)
        else -> resources.getString(messageRes)
    }
    return ArabicClauseRefs.isolate(message)
}
