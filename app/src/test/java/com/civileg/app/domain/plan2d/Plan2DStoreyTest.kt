// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import org.junit.Assert.*
import org.junit.Test

/**
 * The storeys are the building's height, and a column's height is the storeys it runs through.
 *
 * Nothing here is defaulted: a plan starts with no storey, a storey added without a structural depth has no
 * clear height, and both facts are visible rather than filled in.
 */
class Plan2DStoreyTest {

    @Test
    fun `a plan starts with no storey`() {
        val s = PlanState()
        assertTrue(s.storeys.isEmpty())
        assertNull(s.activeStoreyId)
        assertEquals(0.0, s.totalHeightMm, 0.0)
    }

    @Test
    fun `added storeys are numbered in order and the first one is the active one`() {
        val s = PlanState().addStorey(3000.0, 600.0).addStorey(3600.0, null)

        assertEquals(listOf(1, 2), s.storeys.map { it.id })
        assertEquals(1, s.activeStoreyId)
        assertEquals(3000.0, s.storeys[0].heightMm, 0.0)
        assertEquals(600.0, s.storeys[0].structuralDepthMm!!, 0.0)
        assertNull(s.storeys[1].structuralDepthMm)
    }

    @Test
    fun `the building height is the sum of the storey heights`() {
        val s = PlanState().addStorey(3000.0, 600.0).addStorey(3600.0, 700.0).addStorey(3000.0, 600.0)
        assertEquals(9600.0, s.totalHeightMm, 0.0)
    }

    @Test
    fun `clear height is the storey height minus its structural depth`() {
        val s = PlanState().addStorey(3600.0, 600.0)
        assertEquals(3000.0, s.storeys[0].clearHeightMm!!, 0.0)
    }

    @Test
    fun `a storey without a depth has no clear height`() {
        val s = PlanState().addStorey(3600.0, null)
        assertNull(s.storeys[0].clearHeightMm)
    }

    @Test
    fun `a depth that leaves nothing clear is no clear height either`() {
        // A 3.60 m storey with a 3.60 m depth is not a clear height of zero: there is nothing there to design.
        assertNull(Storey(1, 3600.0, 3600.0).clearHeightMm)
        assertNull(Storey(1, 3600.0, 4000.0).clearHeightMm)
    }

    @Test
    fun `removing the active storey hands over to the first one left`() {
        val s = PlanState().addStorey(3000.0, 600.0).addStorey(3600.0, 600.0).selectStorey(2)
        assertEquals(2, s.activeStoreyId)

        val after = s.removeStorey(2)
        assertEquals(listOf(1), after.storeys.map { it.id })
        assertEquals(1, after.activeStoreyId)
    }

    @Test
    fun `removing a storey that is not active leaves the active one alone`() {
        val s = PlanState().addStorey(3000.0, 600.0).addStorey(3600.0, 600.0).selectStorey(1)
        val after = s.removeStorey(2)
        assertEquals(1, after.activeStoreyId)
        assertEquals(listOf(1), after.storeys.map { it.id })
    }

    @Test
    fun `a removed storey's id is not handed out again`() {
        val s = PlanState().addStorey(3000.0, 600.0).addStorey(3600.0, 600.0).removeStorey(2)
        val after = s.addStorey(3000.0, 600.0)
        assertEquals(listOf(1, 3), after.storeys.map { it.id })
    }

    @Test
    fun `selecting a storey that does not exist changes nothing`() {
        val s = PlanState().addStorey(3000.0, 600.0)
        assertEquals(1, s.selectStorey(99).activeStoreyId)
    }

    @Test
    fun `the storeys survive the round trip through the stored rows`() {
        val s = PlanState()
            .addStorey(3000.0, 600.0)
            .addStorey(3600.0, null)
            .selectStorey(2)

        val back = Plan2DPersistence.stateOf(Plan2DPersistence.snapshotOf(s))

        assertEquals(s.storeys, back.storeys)
        assertEquals(2, back.activeStoreyId)
    }

    @Test
    fun `an active storey that names no storey falls back to the first`() {
        val snapshot = Plan2DPersistence.Snapshot(
            gridXSpansMm = listOf(5000.0),
            gridYSpansMm = listOf(4000.0),
            columnTypes = emptyList(),
            footingTypes = emptyList(),
            nextId = 1,
            elements = emptyList(),
            storeys = listOf(Storey(4, 3000.0, 600.0), Storey(5, 3000.0, 600.0)),
            activeStoreyId = 99
        )
        assertEquals(4, Plan2DPersistence.stateOf(snapshot).activeStoreyId)
    }
}
