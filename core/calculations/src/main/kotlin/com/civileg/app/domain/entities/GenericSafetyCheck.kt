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
    /** Why a not-assessed check did not run: the clause that could not be read or the input that is missing.
     *  Null on a check that ran, and on a caller that has no reason to give. */
    val reason: String? = null,
    /** Which way this row passes against [limit]. See [CheckDirection]; the default is a ceiling. */
    val direction: CheckDirection = CheckDirection.CAPACITY,
    /** What an assessed row compared, in words and numbers, with a clause only where one was read. A report prints it
     *  in the Reason column of a row that ran; null leaves that cell empty of claim. */
    val basis: String? = null
) : Parcelable
