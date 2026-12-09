package com.civileg.app.ui.compose.screens

import com.civileg.app.viewmodel.ColumnUiState
import com.civileg.app.viewmodel.columnFieldSpecs
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The column page scrolls to a failed field and names it by the ids the validator reports. A field the page validates
 * with no entry in ColumnFields does not fail loudly: the scroll miss is swallowed by `fieldItemKey[id]?.let`, so the
 * page stands still, the summary prints a count, and the only signal is an inline error on a field the engineer cannot
 * see. inclinationDeg and horizontalKn were exactly that.
 *
 * The ids below come from the validator itself, not from a copy of the list, so a field added to the validator later
 * fails these tests instead of scrolling nowhere.
 */
class ColumnFieldsTest {
    private val validatedIds: List<String> = columnFieldSpecs(ColumnUiState()).map { it.id }

    @Test
    fun everyValidatedFieldHasAScrollTarget() {
        assertEquals(
            "validated fields with no LazyColumn item key",
            emptyList<String>(),
            validatedIds.filterNot { ColumnFields.itemKey.containsKey(it) }
        )
    }

    @Test
    fun everyValidatedFieldHasALabel() {
        assertEquals(
            "validated fields with no label",
            emptyList<String>(),
            validatedIds.filterNot { ColumnFields.label.containsKey(it) }
        )
    }

    @Test
    fun theTablesHoldNoFieldThePageDoesNotValidate() {
        assertEquals(
            "item keys for ids the validator does not check",
            emptyList<String>(),
            ColumnFields.itemKey.keys.filterNot { it in validatedIds }
        )
        assertEquals(
            "labels for ids the validator does not check",
            emptyList<String>(),
            ColumnFields.label.keys.filterNot { it in validatedIds }
        )
    }
}
