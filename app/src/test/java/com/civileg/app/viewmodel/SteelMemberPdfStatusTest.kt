package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.SteelMemberResult
import com.civileg.app.domain.entities.SteelMemberType
import com.civileg.app.domain.entities.SteelSectionType
import com.civileg.app.domain.entities.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The steel member's PDF status label. A failed check outranks everything, and a pass carries the verdict
 * DesignVerdict builds for steel, which names the edition the checks rest on.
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
    fun failedCheckReadsCheckFails() {
        assertEquals("CHECK FAILS", steelMemberPdfStatus(member(isSafe = false)))
    }

    @Test
    fun passingMemberReadsPreliminary() {
        assertEquals(
            com.civileg.app.domain.calculations.DesignVerdict.STEEL_PASS,
            steelMemberPdfStatus(member(isSafe = true))
        )
    }
}
