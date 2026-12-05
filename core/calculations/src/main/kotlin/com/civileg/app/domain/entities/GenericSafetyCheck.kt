package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class GenericSafetyCheck(
    val name: String,
    val calculated: Double,
    val limit: Double,
    val unit: String,
    val passed: Boolean,
    val reference: String? = null,
    val pointType: String? = null,
    /** true = not assessed (not a computed failure); passed is false so it can never count as a pass. */
    val notAssessed: Boolean = false,
    /** true = informational comparison row, not a verdict: excluded from PASS/FAIL banners and tallies. */
    val informational: Boolean = false,
    /**
     * What the check did not do and why, in one sentence, for a row that did not run. A report prints it.
     * A row that did not run and carries no sentence is a defect: the gap is printed as a gap rather than
     * covered by a phrase, because a phrase says something is missing without saying what.
     */
    val reason: String? = null
) : Parcelable
