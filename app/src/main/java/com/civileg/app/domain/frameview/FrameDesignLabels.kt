package com.civileg.app.domain.frameview

/**
 * The name a frame member is printed under, resolved where it is printed rather than where it is designed.
 *
 * The engines used to bake the label in: memberName was filled with "عضو 3" or "Member 3" according to the language
 * the app happened to be in when the design ran. A result computed on an Arabic screen therefore printed Arabic inside
 * the English report, and a result computed on an English screen printed "Member 3" on the Arabic card. The stored name
 * is now the member's own name, empty when the modeler did not give one, and each surface fills the gap in its own
 * language.
 */
object FrameDesignLabels {
    fun of(name: String, memberId: Int, arabic: Boolean): String =
        name.ifBlank { if (arabic) "عضو $memberId" else "Member $memberId" }
}
