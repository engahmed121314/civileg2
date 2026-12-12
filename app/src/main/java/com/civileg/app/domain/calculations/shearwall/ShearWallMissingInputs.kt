package com.civileg.app.domain.calculations.shearwall

/**
 * One thing the page still needs before it will calculate, named the way the user reads it, in both languages.
 * The English and Arabic names are one value so a sentence can never print one language and skip the other.
 */
data class MissingInput(val english: String, val arabic: String)

/**
 * The words the shear wall page uses to say what it is still waiting for. A blank wall class and a blank dimension
 * are the same kind of gap to the user, so they are named the same way, in one sentence, in the order the fields
 * appear on the page: the class first, because that is the first question the page asks.
 */
object ShearWallMissingInputs {

    /** The class question, asked the way the code asks it (ECP 203-2025 6-8-3-1: is the wall part of the system?). */
    val wallClass = MissingInput(
        "Wall class (is the wall part of the lateral earthquake-resisting system?)",
        "نوع الحائط (هل الحائط جزء من نظام مقاومة الزلازل الجانبي؟)"
    )

    /** A ductile wall needs this answer too: an unanswered coupling question is not a no (6-8-3-7). */
    val couplingBeams = MissingInput(
        "Coupling beams (is the wall linked to an adjacent wall by coupling beams?)",
        "كمرات الربط (هل الحائط مرتبط بحائط مجاور بكمرات ربط؟)"
    )

    val wallLength = MissingInput("Wall length", "طول الحائط")
    val wallThickness = MissingInput("Wall thickness", "سمك الحائط")
    val storyHeight = MissingInput("Story height", "ارتفاع الدور")
    val numberOfStories = MissingInput("Number of stories", "عدد الأدوار")
    val axialLoad = MissingInput("Pu", "Pu")
    val shearForce = MissingInput("Vu", "Vu")
    val bendingMoment = MissingInput("Mu", "Mu")
    val concreteStrength = MissingInput("Concrete strength", "مقاومة الخرسانة")
    val fy = MissingInput("fy", "fy")
    val fyv = MissingInput("fyv", "fyv")
    val clearCover = MissingInput("Clear cover", "الغطاء الخرساني")

    /** The order the fields appear on the page. A name not in this list keeps its place after the listed ones. */
    private val pageOrder = listOf(
        wallClass, couplingBeams, wallLength, wallThickness, storyHeight, numberOfStories,
        axialLoad, shearForce, bendingMoment, concreteStrength, fy, fyv, clearCover
    )

    /** [missing] in the order the page shows the fields, so the sentence never lists a dimension before the class. */
    fun inPageOrder(missing: List<MissingInput>): List<MissingInput> =
        missing.sortedBy { pageOrder.indexOf(it).let { i -> if (i < 0) pageOrder.size else i } }

    /**
     * The sentence the page shows instead of a design. It names what is missing rather than what kind of value it
     * is, so a blank class and a blank dimension read correctly in the same sentence, in both languages.
     */
    fun sentence(missing: List<MissingInput>): String {
        val ordered = inPageOrder(missing)
        return "Not calculated. Missing: " + ordered.joinToString(", ") { it.english } +
            " / لم يتم الحساب. ناقص: " + ordered.joinToString("، ") { it.arabic }
    }
}
