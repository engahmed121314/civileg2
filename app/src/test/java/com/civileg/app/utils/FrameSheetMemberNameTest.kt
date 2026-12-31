package com.civileg.app.utils

import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.typedName
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A sheet names a member from its role, not from a name this app wrote itself.
 *
 * The row: the frame templates wrote their own names into [FrameMember.name] in the page's language, and the English
 * report printed whatever the field held, so an English sheet carried "عمود أيسر" for a frame the app had created.
 * The engine writes no name now, and a name already stored in a saved project is matched out here - in both
 * languages, because a project saved under the Arabic page and one saved under the English page carry different words.
 */
class FrameSheetMemberNameTest {

    private fun member(
        id: Int = 1,
        type: FrameMemberType = FrameMemberType.Column,
        name: String = ""
    ) = FrameMember(id = id, nodeI = 1, nodeJ = 4, memberType = type, name = name)

    @Test
    fun `a member with no name prints its role and id`() {
        assertEquals("Column #1", frameSheetMemberName(member()))
        assertEquals("Beam #3", frameSheetMemberName(member(id = 3, type = FrameMemberType.Beam)))
    }

    @Test
    fun `the single-bay template's own names print as roles, in both languages`() {
        assertEquals("Column #1", frameSheetMemberName(member(name = "عمود أيسر")))
        assertEquals("Column #1", frameSheetMemberName(member(name = "Left column")))
        assertEquals("Beam #3", frameSheetMemberName(member(id = 3, type = FrameMemberType.Beam, name = "كمر سقف")))
        assertEquals("Beam #3", frameSheetMemberName(member(id = 3, type = FrameMemberType.Beam, name = "Roof beam")))
    }

    @Test
    fun `the multi-storey template's own names print as roles, in both languages`() {
        assertEquals("Column #2", frameSheetMemberName(member(id = 2, name = "عمود 1 طابق 2")))
        assertEquals("Column #2", frameSheetMemberName(member(id = 2, name = "Column 1, storey 2")))
        assertEquals("Beam #5", frameSheetMemberName(member(id = 5, type = FrameMemberType.Beam, name = "كمر 0 طابق 3")))
        assertEquals("Beam #5", frameSheetMemberName(member(id = 5, type = FrameMemberType.Beam, name = "Beam 0, storey 3")))
    }

    @Test
    fun `a name the engineer typed wins, in either language`() {
        assertEquals("C1", frameSheetMemberName(member(name = "C1")))
        assertEquals("عمود الركن", frameSheetMemberName(member(name = "عمود الركن")))
        // A name that merely starts like a generated one is still the engineer's: the match is anchored to the shape.
        assertEquals("Left column at grid B", frameSheetMemberName(member(name = "Left column at grid B")))
        assertEquals(
            "Beam 0, storey 3 (transfer)",
            frameSheetMemberName(member(id = 4, type = FrameMemberType.Beam, name = "Beam 0, storey 3 (transfer)"))
        )
    }

    @Test
    fun `whitespace is not a name`() {
        assertEquals("", member(name = "   ").typedName())
        assertEquals("Column #1", frameSheetMemberName(member(name = "   ")))
    }
}
