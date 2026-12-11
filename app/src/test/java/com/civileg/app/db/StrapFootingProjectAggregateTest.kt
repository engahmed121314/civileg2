package com.civileg.app.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The project's steel total is a plain sum over persisted [Design] rows
 * (`ProjectViewModel.getProjectSummary`: `designs.filterNot { it.quantitiesProvisional() }.sumOf { it.steelWeight }`).
 * A strap footing has no persisted design type and no repository save path, so no strap record - issued or blocked - can
 * reach that total today.
 *
 * These two tests are the guard on that gap. They are written to fail the moment someone wires a strap design into the
 * project, which is the point: the save path then has to read the issued weight (nullable on the result) and refuse a
 * blocked design, instead of writing a 0.0 the column cannot distinguish from a measurement.
 *
 * NOT RUN. App-layer (Room entity and the ViewModel aggregate); records the rule for integration to run.
 */
class StrapFootingProjectAggregateTest {

    @Test
    fun aStrapFootingHasNoPersistedDesignType() {
        assertTrue(
            "no strap design type exists, so a strap weight cannot enter the project total",
            DesignType.values().none { it.name.contains("STRAP") }
        )
    }

    @Test
    fun aPersistedDesignCannotSayNotIssued() {
        // The column is a non-null Double with a 0.0 default: it has no way to say "no issued weight". That is why the
        // strap result keeps the issued weight nullable on its own side and why a future save path must refuse, not zero.
        val d = Design(
            projectId = 1L, type = DesignType.FOOTING, name = "SF1",
            inputData = "{}", results = "{}", isSafe = true, codeUsed = "SBC"
        )
        assertEquals("an unwritten weight lands as a measurement-shaped zero", 0.0, d.steelWeight, 0.0)
    }
}
