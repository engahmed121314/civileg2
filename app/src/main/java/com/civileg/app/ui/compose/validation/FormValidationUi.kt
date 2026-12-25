package com.civileg.app.ui.compose.validation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.validation.FieldIssue
import com.civileg.app.domain.validation.IssueCode
import com.civileg.app.domain.validation.ValidationResult
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.DesignInputField
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.withFrameNanos
import java.util.Locale

/**
 * Where one keyed scroll put the item it resolved.
 *
 * The failure registry can say that a scroll found nothing. It cannot say that a scroll found the wrong item: a walk
 * that resolves a key, centres it and returns throws nothing and records nothing, and from outside that is the same
 * silence as a page that ended up somewhere else entirely. Geometry was the only thing that ever told them apart, and
 * geometry alone cannot say which of two things happened. This record can: the item the walk resolved, and where that
 * item's top actually landed against the viewport the scroll measured itself against.
 *
 * [atEnd] and [atTop] are the distinction that matters most. A placement a third of the way down is not always
 * available, and the content caps it from either side. Near the end of a list there is not enough content below the
 * item to hold it there, so the scroll stops where the content does and the item lands lower than asked. Near the start
 * of a list there is not enough content above the item, so the scroll stops at the first pixel of the content and the
 * item lands higher than asked: a list cannot scroll above its own start. Both states are a placement doing all it can,
 * and both produce the same two measured gaps as "the page anchored a different row", which is why the flags are
 * recorded rather than inferred.
 */
data class ScrollLanding(
    val requestedKey: String,
    val itemIndex: Int,
    val itemCount: Int,
    val stepsWalked: Int,
    /** Top of the resolved item after the scroll, in px from the viewport start; null if it is no longer visible. */
    val topOffsetPx: Int?,
    /** The viewport height the scroll measured its offset against, in px. */
    val viewportPx: Int,
    /** True when the last item's bottom was inside the viewport, so there was nothing left to scroll into. */
    val atEnd: Boolean,
    /**
     * True when the list was at the start of its content, so it could not scroll any further toward the top.
     *
     * This is the cap at the other end, and it is the one that caught this record out: a row a few hundred px into the
     * form has less content above it than a third of a tall viewport, so the anchor is out of reach from that side in
     * exactly the way the end of the list puts it out of reach from below. A row that lands above the anchor with this
     * true was placed as far as the content allows, and no page change can lift it the rest of the way.
     */
    val atTop: Boolean
) {
    /** The offset the scroll asked for, in px: a third of the viewport. */
    val askedForPx: Int get() = viewportPx / 3

    override fun toString(): String =
        "requested '$requestedKey', resolved item $itemIndex of $itemCount after $stepsWalked steps; its top landed " +
            "${topOffsetPx?.let { "$it" + "px" } ?: "nowhere (not visible)"} from the top of a ${viewportPx}px " +
            "viewport, asked for ${askedForPx}px; end of the content on screen: $atEnd; start of the content on " +
            "screen: $atTop"
}

/**
 * Scroll failures recorded by [FormValidationState.focusFirstInvalid], by field id.
 *
 * A scroll that throws leaves the page exactly where it was and, until this existed, said nothing about it: the page
 * then looks like it scrolled to the wrong row when in fact it never scrolled at all. The page keeps the message so it
 * can show one if it wants to; this registry exists because that failure is otherwise invisible from outside the
 * composition, and a harness that cannot see it reads the two cases as one. Tests assert it is empty after a press.
 *
 * The landings are the other half of the same question and are kept apart from the failures on purpose: a landing is
 * what a scroll that did not fail did, so folding it into [failures] would make "no failure" mean nothing.
 *
 * Main thread only: it is written from the focus path and read by tests.
 */
object FormScrollFailures {
    private val failures = mutableMapOf<String, String>()
    private val landingsByField = mutableMapOf<String, ScrollLanding>()

    fun record(fieldId: String, message: String) {
        failures[fieldId] = message
    }

    fun recordLanding(fieldId: String, landing: ScrollLanding) {
        landingsByField[fieldId] = landing
    }

    fun clear() {
        failures.clear()
        landingsByField.clear()
    }

    fun snapshot(): Map<String, String> = failures.toMap()

    fun landings(): Map<String, ScrollLanding> = landingsByField.toMap()
}

/**
 * Screen-level holder for field issues, focus/scroll targets and the "fix N fields" summary.
 * One instance per page: `val form = rememberFormValidationState()`.
 */
@Stable
class FormValidationState {
    private val _issues = mutableStateMapOf<String, FieldIssue>()
    val issues: Map<String, FieldIssue> get() = _issues
    var errorCount by mutableIntStateOf(0)
        private set

    private val focusRequesters = HashMap<String, FocusRequester>()
    @OptIn(ExperimentalFoundationApi::class)
    private val bringIntoViewRequesters = HashMap<String, BringIntoViewRequester>()

    fun focusRequester(id: String): FocusRequester = focusRequesters.getOrPut(id) { FocusRequester() }

    @OptIn(ExperimentalFoundationApi::class)
    fun bringIntoViewRequester(id: String): BringIntoViewRequester =
        bringIntoViewRequesters.getOrPut(id) { BringIntoViewRequester() }

    /** Replace all issues with those of [result] (call on Solve/Design). */
    fun apply(result: ValidationResult) {
        _issues.clear()
        result.issues.forEach { _issues[it.fieldId] = it }
        errorCount = _issues.size
    }

    /** The user edited [id]: its stale error goes away. */
    fun clear(id: String) {
        if (_issues.remove(id) != null) errorCount = _issues.size
    }

    fun clearAll(ids: Collection<String>) = ids.forEach { clear(it) }

    fun clearAll() {
        _issues.clear(); errorCount = 0
    }

    /**
     * Scroll the first invalid field to the middle of the viewport and focus it.
     * [ensureVisible] lets a lazy list compose the item first (items off-screen have no
     * requester attached yet). Failures to focus are swallowed: the red border and message
     * remain the source of truth.
     */
    @OptIn(ExperimentalFoundationApi::class)
    suspend fun focusFirstInvalid(
        result: ValidationResult,
        ensureVisible: suspend (fieldId: String) -> Unit = {}
    ) {
        val id = result.firstInvalidId ?: return
        FormScrollFailures.clear()
        // Focus first, then place the row. requestFocus is what opens the keyboard, and this window is not resized for
        // the IME - MainActivity pads its content by the IME inset - so the list's viewport height changes while the
        // keyboard animates in. A scroll that runs before that has centred the row in a viewport that no longer exists
        // by the time the user looks at it, which is the wrong order on its own terms: a row cannot be placed a third
        // of the way down a window whose height is not yet known.
        runCatching { focusRequester(id).requestFocus() }
        try {
            ensureVisible(id)
        } catch (cancelled: CancellationException) {
            // The caller's scope went away mid-scroll. That is not a page failure and must not be recorded as one.
            throw cancelled
        } catch (failed: Throwable) {
            // The legitimate throws: the lazy list is not attached yet, or the caller's row lookup has no entry for
            // this field. Either way the page stays where it was, and the only unacceptable outcome is saying nothing
            // about it - a silent failure here is indistinguishable, from the outside, from a scroll to the wrong row.
            FormScrollFailures.record(id, failed.message ?: failed::class.java.simpleName)
        }
        runCatching { bringIntoViewRequester(id).bringIntoView() }
    }
}

@Composable
fun rememberFormValidationState(): FormValidationState = remember { FormValidationState() }

/**
 * Wait until the list's viewport has stopped changing height, so the offset a scroll is about to use is measured from
 * the window the user will actually be looking at.
 *
 * The height changes while the keyboard animates in or out, because MainActivity pads its content by the IME inset
 * rather than letting the window resize. "Settled" is not a duration and not a frame count: it is the first frame in
 * which the height equals the height on the frame before, read from the layout itself. With no keyboard coming or
 * going the first frame is already equal and the wait costs that one frame.
 */
private suspend fun LazyListState.awaitStableViewport() {
    var height = layoutInfo.viewportSize.height
    while (true) {
        withFrameNanos { }
        val now = layoutInfo.viewportSize.height
        if (now == height) return
        height = now
    }
}

/**
 * Close the last of a placement onto the anchor the settled window actually has.
 *
 * A scroll asks for a third of the viewport it measured, and that viewport is not fixed while the press is being
 * handled: this window is padded by the IME inset rather than resized, so a height read while the keyboard is still
 * arriving is taller than the one the user ends up looking at. A scroll that asked for a third of 1863px leaves its
 * row 20.7px below a third of the 1801px the window settles at - fully on screen, and in the wrong place, which is
 * the failure the geometry guard exists to catch and which no open-loop scroll can see.
 *
 * So the placement is closed on the settled window rather than left where the animation put it: settle, measure the
 * item against the height it has now, take the difference and scroll by it. At either end of the content the move is
 * capped exactly as the animation was, and the loop ends when the difference is nothing.
 */
private suspend fun LazyListState.closeOntoTheAnchor(index: Int) {
    repeat(3) {
        awaitStableViewport()
        val viewport = layoutInfo.viewportSize.height
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val delta = item.offset - viewport / 3
        if (delta == 0) return
        scrollBy(delta.toFloat())
        withFrameNanos { }
    }
}

/** Lazy-list helper: bring the item holding a field near the vertical middle of the viewport. */
suspend fun LazyListState.scrollItemToCenter(itemIndex: Int) {
    awaitStableViewport()
    val viewport = layoutInfo.viewportSize.height
    animateScrollToItem(itemIndex, scrollOffset = -(viewport / 3))
    closeOntoTheAnchor(itemIndex)
}

/**
 * Resolve a stable lazy-item key against the current list, then center its current position.
 *
 * The walk has to see the window each scroll produced: reading [layoutInfo] in the same frame as the [scrollToItem]
 * that moved it can describe the window before the move, step over the item being looked for, and leave the list at the
 * end of the content with nothing thrown and nothing recorded - a page parked at the bottom that reads, from outside,
 * exactly like a page that scrolled to the wrong row. So each step waits for the layout to land, the walk stops when a
 * step produces no movement, and a walk that never finds the key puts the list back where it started and says so.
 *
 * [fieldId] is what the record is keyed by: a walk that finds nothing is recorded as a failure, and a walk that
 * finds something records where it put it ([ScrollLanding]). Callers that pass no id get neither, which is why the
 * pages that only scroll to a section keep working unchanged.
 */
suspend fun LazyListState.scrollItemToCenter(itemKey: Any, fieldId: String? = null) {
    val startIndex = firstVisibleItemIndex
    var nextIndex = 0
    var walked = 0
    var previousWindow: List<Int>? = null
    while (nextIndex < layoutInfo.totalItemsCount) {
        scrollToItem(nextIndex)
        withFrameNanos { }
        val window = layoutInfo.visibleItemsInfo.map { it.index }
        val target = layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey }
        if (target != null) {
            awaitStableViewport()
            val viewport = layoutInfo.viewportSize.height
            animateScrollToItem(target.index, scrollOffset = -(viewport / 3))
            closeOntoTheAnchor(target.index)
            // The record is written against the window the placement was closed on, not the one the animation started
            // from: a landing compared with an anchor from a viewport that no longer exists would call a correct
            // placement wrong, which is the same mistake in the other direction.
            val settledViewport = layoutInfo.viewportSize.height
            if (fieldId != null) {
                // Where the resolved item actually ended up, for the caller that asked for the record. One frame so the
                // scroll's last layout has landed, then reads only: nothing below depends on any of this, and a page
                // that resolves the right row and cannot place it there is indistinguishable from a page that resolved
                // the wrong row without it.
                withFrameNanos { }
                val landed = layoutInfo.visibleItemsInfo.firstOrNull { it.index == target.index }
                val last = layoutInfo.visibleItemsInfo.lastOrNull()
                FormScrollFailures.recordLanding(
                    fieldId,
                    ScrollLanding(
                        requestedKey = itemKey.toString(),
                        itemIndex = target.index,
                        itemCount = layoutInfo.totalItemsCount,
                        stepsWalked = walked,
                        topOffsetPx = landed?.offset,
                        viewportPx = settledViewport,
                        atEnd = last != null &&
                            last.index == layoutInfo.totalItemsCount - 1 &&
                            last.offset + last.size <= settledViewport,
                        atTop = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0
                    )
                )
            }
            return
        }
        walked++
        // A step that did not move the window is the end of the list: no later step can find anything new.
        if (window == previousWindow) break
        previousWindow = window
        nextIndex = (window.maxOrNull() ?: nextIndex) + 1
    }
    scrollToItem(startIndex)
    if (fieldId != null) {
        FormScrollFailures.record(fieldId, "key '$itemKey' not found for field '$fieldId' after $walked items")
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.validated(form: FormValidationState, id: String): Modifier =
    this.bringIntoViewRequester(form.bringIntoViewRequester(id))
        .focusRequester(form.focusRequester(id))
        .testTag("field_$id")

/** Localized reason text for an issue. [crossMessages] maps CrossRule.messageKey to text. */
@Composable
fun FieldIssue.reasonText(crossMessages: Map<String, String> = emptyMap()): String = when (code) {
    IssueCode.BLANK -> stringResource(R.string.validation_required)
    IssueCode.NOT_A_NUMBER -> stringResource(R.string.validation_not_number)
    IssueCode.MALFORMED_GROUPING -> stringResource(R.string.validation_malformed_grouping)
    IssueCode.NOT_POSITIVE -> stringResource(R.string.validation_must_be_positive)
    IssueCode.NEGATIVE -> stringResource(R.string.validation_must_not_be_negative)
    IssueCode.NOT_WHOLE -> stringResource(R.string.validation_must_be_whole)
    IssueCode.OUT_OF_RANGE -> stringResource(
        R.string.validation_out_of_range, fmt(min), fmt(max)
    )
    IssueCode.CROSS_FIELD -> crossMessages[messageKey] ?: stringResource(R.string.validation_invalid_combination)
}

private fun fmt(v: Double?): String =
    if (v == null) "-" else if (v == Math.floor(v) && Math.abs(v) < 1e9) v.toLong().toString() else String.format(Locale.ROOT, "%s", v)

/** Numeric input with red border, reason under the field, semantics error and focus/scroll hooks. */
@Composable
fun ValidatedNumberField(
    form: FormValidationState,
    id: String,
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    crossMessages: Map<String, String> = emptyMap()
) {
    val issue = form.issues[id]
    val reason = issue?.reasonText(crossMessages)
    DesignInputField(
        value = value,
        label = label,
        onValueChange = onValueChange,
        modifier = modifier
            .validated(form, id)
            .semantics { if (reason != null) error(reason) },
        isError = issue != null,
        supportingText = reason
    )
}

/** "Fix N field(s) marked in red" line shown above the Solve/Design button after a failed attempt. */
@Composable
fun FormErrorSummary(form: FormValidationState, modifier: Modifier = Modifier) {
    if (form.errorCount > 0) {
        AppText(
            text = stringResource(R.string.validation_summary, form.errorCount),
            color = MaterialTheme.colorScheme.error,
            modifier = modifier.fillMaxWidth().testTag("form_error_summary")
        )
    }
}

/**
 * Checkbox that reveals optional fields. Fields are composed only while [checked], and the
 * caller must (a) pass the group id as active to FormValidator only when [checked] and
 * (b) invalidate the old result in [onCheckedChange].
 */
@Composable
fun OptionalInputGroup(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .testTag(testTag)
                .minimumInteractiveComponentSize().toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = null
            )
            Spacer(Modifier.width(8.dp))
            AppText(label)
        }
        AnimatedVisibility(visible = checked) {
            Column(modifier = Modifier.padding(start = 8.dp)) { content() }
        }
    }
}
