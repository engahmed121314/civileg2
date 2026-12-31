package com.civileg.app.utils

import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode

/**
 * The label a frame member prints on a sheet, in the sheet's language.
 *
 * The template used to write a name into the model at construction, chosen by the language the page was in at that
 * moment, and the PDF printer read that stored string back. A frame created on the Arabic page therefore carried Arabic
 * names onto an English sheet, and the app's own generated words read as the modeler's data.
 *
 * The name field is now the modeler's alone: the template leaves it blank, and this resolves a label from the member's
 * role and the sheet's language. A stored name that is not one of the six strings the template used to write still wins
 * in either language, so a rename survives and a paste keeps its names.
 *
 * The six are listed rather than inferred because they are what existing projects hold: the English app stored "Left
 * column" and the Arabic app stored "عمود أيسر", so a fix that covered one locale would leave every project saved in the
 * other printing the app's own words.
 */
object FrameMemberLabel {

    /** The names the template wrote into the model before this existed, in both locales. */
    val generatedDefaults: Set<String> = setOf(
        "عمود أيسر", "عمود أيمن", "كمر سقف",
        "Left column", "Right column", "Roof beam"
    )

    /**
     * The label for [member] on a sheet in the given language. [nodes] is the frame the member belongs to: the role of a
     * column is which side of the frame it stands on, and the role of a beam is whether it is the roof.
     */
    fun of(member: FrameMember, nodes: List<FrameNode>, arabic: Boolean): String {
        val stored = member.name
        if (stored.isNotBlank() && stored !in generatedDefaults) return stored
        return role(member, nodes, arabic)
    }

    private fun role(member: FrameMember, nodes: List<FrameNode>, arabic: Boolean): String {
        val ends = listOfNotNull(
            nodes.firstOrNull { it.id == member.nodeI },
            nodes.firstOrNull { it.id == member.nodeJ }
        )
        val tolerance = 1e-6
        return when (member.memberType) {
            FrameMemberType.Column -> {
                val minX = nodes.minOfOrNull { it.x }
                val maxX = nodes.maxOfOrNull { it.x }
                when {
                    ends.isNotEmpty() && minX != null && ends.all { it.x <= minX + tolerance } ->
                        if (arabic) "عمود أيسر" else "Left column"
                    ends.isNotEmpty() && maxX != null && ends.all { it.x >= maxX - tolerance } ->
                        if (arabic) "عمود أيمن" else "Right column"
                    else -> if (arabic) "عمود ${member.id}" else "Column ${member.id}"
                }
            }
            FrameMemberType.Beam -> {
                val maxY = nodes.maxOfOrNull { it.y }
                if (ends.isNotEmpty() && maxY != null && ends.all { it.y >= maxY - tolerance })
                    (if (arabic) "كمر سقف" else "Roof beam")
                else (if (arabic) "كمرة ${member.id}" else "Beam ${member.id}")
            }
            FrameMemberType.Brace -> if (arabic) "عنصر مائل ${member.id}" else "Brace ${member.id}"
        }
    }
}
