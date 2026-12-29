package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.SteelMemberResult
import com.civileg.app.domain.entities.SteelMemberType
import com.civileg.app.domain.entities.SteelSectionType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.calculations.DesignVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel member's PDF status label, which is now [DesignVerdict]'s wording rather than this file's.
 *
 * The two assertions moved with the wording on purpose, and here is the reason written where the change is: the label
 * used to print a bare "CHECK PASSES (PRELIMINARY)" and "CHECK FAILS". A bare PRELIMINARY told a reader the design was
 * not finished and nothing about what it rested on, and "CHECK FAILS" was a second vocabulary for the app's own verdict
 * word. The pass now carries the basis DesignVerdict holds for steel - that the steel code edition is unverified - and a
 * failure reads UNSAFE, the word every other page prints for the same state. Nothing about which state a member is in
 * changed; only the sentence that says it.
 */
class SteelMemberPdfStatusTest {

    private fun member(isSafe: Boolean) = SteelMemberResult(
        sectionType = SteelSectionType.ISection(
            h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1,
            grade = SteelGrade.ST37, customName = "IPE 300"
        ),
        memberType = SteelMemberType.BEAM,
        axialCapacity = 500.0,
        flexuralCapacity = 120.0,
        shearCapacity = 200.0,
        utilizationRatio = if (isSafe) 0.5 else 1.4,
        isSafe = isSafe,
        connectionDesign = null,
        bucklingCheck = null,
        weight = 42.2,
        cost = 0.0,
        warnings = emptyList(),
        codeNotes = emptyList()
    )

    @Test
    fun aFailedCheckReadsTheAppVerdictWord() {
        assertEquals("UNSAFE", steelMemberPdfStatus(member(isSafe = false)))
    }

    @Test
    fun aPassingMemberSaysWhatThePassRestsOn() {
        // The basis is the steel edition hedge, held in DesignVerdict so the sheet, the report and the card cannot drift.
        assertEquals(DesignVerdict.STEEL_PASS, steelMemberPdfStatus(member(isSafe = true)))
        assertTrue(
            "a pass must name its basis, not print the bare word: ${steelMemberPdfStatus(member(isSafe = true))}",
            steelMemberPdfStatus(member(isSafe = true)).contains("steel code edition unverified")
        )
    }
}
