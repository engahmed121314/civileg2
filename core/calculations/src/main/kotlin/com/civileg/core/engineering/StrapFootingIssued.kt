package com.civileg.core.engineering

/**
 * What may be issued for a strap footing, as an explicit state rather than a nullable answer.
 *
 * The engine reports three states for the strap beam's two mats: they fit, they do not fit, or the clear spacing was
 * not checked because the rule or the aggregate is missing. A consumer that asks "is there a reason not to export?"
 * and treats a missing answer as permission is the defect this file exists to remove, so there is no nullable reason
 * anywhere here: a call site must name the state it handles, and a `when` over this type does not compile until it has
 * a branch for both.
 *
 * [Blocked] keeps the two blockers apart - a mat that cannot be placed is a rejected design, a check that did not run
 * is an incomplete one - because the sheet has to say which it is.
 */
sealed class StrapFootingIssueState {

    /** Nothing blocks the drawing, the bar schedule, the project BBS or the priced quantity. */
    object Issuable : StrapFootingIssueState()

    data class Blocked(
        /** Mats whose selected bars cannot be placed in the section at the required clear spacing. */
        val unbuildableMats: List<String>,
        /** Mats whose clear spacing was not checked, each entry naming the mat and the missing rule or input. */
        val unchecked: List<String>,
        /** Required structural checks that failed, by name, apart from spacing: bearing, punching, strap shear,
         *  a pad's own reinforcement, depth, reactions. Kept apart so the sheet can say which kind of failure it is. */
        val structuralFailures: List<String>,
        val reasonEn: String,
        val reasonAr: String
    ) : StrapFootingIssueState()
}

/**
 * The one predicate every strap footing consumer asks - the drawing, the PDF, the DXF sheet, the bar schedule, the
 * project BBS and the BOQ - so a mat cannot be withheld in one place and printed in another.
 */
object StrapFootingIssued {

    const val MAT_TOP: String = "Strap beam top"
    const val MAT_BOTTOM: String = "Strap beam bottom"

    fun issueState(result: StrapFootingDesignEngine.Result): StrapFootingIssueState {
        val unbuildable = result.unbuildableMats
        val unchecked = result.spacingIncomplete
        val structural = result.blockingChecks
        // Issuable requires the whole design to be safe: a clean spacing check on a footing that fails bearing is not
        // permission to issue the sheet.
        if (result.isSafe && unbuildable.isEmpty() && unchecked.isEmpty() && structural.isEmpty()) {
            return StrapFootingIssueState.Issuable
        }
        return StrapFootingIssueState.Blocked(
            unbuildableMats = unbuildable,
            unchecked = unchecked,
            structuralFailures = structural,
            reasonEn = reasonEn(unbuildable, unchecked, structural),
            reasonAr = reasonAr(unbuildable, unchecked, structural)
        )
    }

    /** True when this one mat may be drawn, scheduled and priced. */
    fun matIsIssuable(result: StrapFootingDesignEngine.Result, mat: String): Boolean =
        mat !in result.unbuildableMats && result.spacingIncomplete.none { it.startsWith("$mat:") }

    private fun reasonEn(unbuildable: List<String>, unchecked: List<String>, structural: List<String>): String {
        val parts = mutableListOf<String>()
        if (unbuildable.isNotEmpty()) {
            parts.add(
                "the selected bars cannot be placed in the section at the clear spacing the code requires (" +
                    unbuildable.joinToString(", ") + ")"
            )
        }
        if (unchecked.isNotEmpty()) {
            val missingAggregate = unchecked.any { it.contains("no nominal maximum aggregate entered") }
            val missingRule = unchecked.any { it.contains("no clear-spacing rule supplied") }
            parts.add(
                when {
                    missingAggregate && missingRule -> "the clear spacing was not checked: no aggregate entered and no rule read for this code"
                    missingAggregate -> "the clear spacing was not checked: no nominal maximum aggregate was entered"
                    missingRule -> "the clear spacing was not checked: no clear-spacing rule has been read for this code"
                    else -> "the clear spacing was not checked"
                }
            )
        }
        if (structural.isNotEmpty()) {
            parts.add("the design fails " + structural.joinToString(", "))
        }
        return "Bar schedule, steel quantity and construction drawing withheld - " + parts.joinToString("; ") +
            ". The outline below is the concrete geometry only. Revise the design before issuing this sheet."
    }

    private fun reasonAr(unbuildable: List<String>, unchecked: List<String>, structural: List<String>): String {
        val parts = mutableListOf<String>()
        if (unbuildable.isNotEmpty()) {
            parts.add(
                "الأسياخ المختارة لا يمكن تنفيذها في القطاع بالمسافة الصافية التي يشترطها الكود (" +
                    unbuildable.joinToString("، ") + ")"
            )
        }
        if (unchecked.isNotEmpty()) {
            val missingAggregate = unchecked.any { it.contains("no nominal maximum aggregate entered") }
            val missingRule = unchecked.any { it.contains("no clear-spacing rule supplied") }
            parts.add(
                when {
                    missingAggregate && missingRule -> "لم يتم التحقق من المسافة الصافية: لم يُدخل المقاس الأعظمي للركام ولم تُقرأ قاعدة هذا الكود"
                    missingAggregate -> "لم يتم التحقق من المسافة الصافية: لم يُدخل المقاس الأعظمي للركام"
                    missingRule -> "لم يتم التحقق من المسافة الصافية: لم تُقرأ قاعدة هذا الكود"
                    else -> "لم يتم التحقق من المسافة الصافية"
                }
            )
        }
        if (structural.isNotEmpty()) {
            parts.add("التصميم لا يجتاز: " + structural.joinToString("، "))
        }
        return "جدول التسليح وكمية الحديد ورسم التنفيذ محجوبة - " + parts.joinToString("؛ ") +
            ". الشكل أدناه يمثل أبعاد الخرسانة فقط. راجع التصميم قبل إصدار هذه الورقة."
    }
}
