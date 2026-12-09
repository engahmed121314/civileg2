package com.civileg.app.utils

import android.content.Context
import com.civileg.app.R
import com.civileg.app.trial.TrialEndedException
import java.io.File
import java.io.IOException

/**
 * Why a report was not produced, as far as the exception TYPE can say. A refused or withheld design is not a
 * kind: it still writes a report that says so, so it never reaches a null.
 */
enum class ReportFailureKind { QUOTA, STORAGE, OTHER }

/** What the reporter hands back: the file, or the kind of failure. */
sealed class ReportResult {
    data class Created(val file: File) : ReportResult()
    data class Failed(val kind: ReportFailureKind) : ReportResult()
    val fileOrNull: File? get() = (this as? Created)?.file
}

/**
 * Sorts a failure by its type, never by its message.
 *
 * ORDER MATTERS: TrialEndedException is a subclass of IOException, so the quota check must come first.
 * Reordered, a spent free-trial quota would be reported as a storage problem.
 */
fun classifyReportFailure(t: Throwable): ReportFailureKind = when (t) {
    is TrialEndedException -> ReportFailureKind.QUOTA
    is IOException -> ReportFailureKind.STORAGE
    else -> ReportFailureKind.OTHER
}

/**
 * The one place a failure kind becomes a sentence. Null means there is nothing to add: the free-trial
 * dialog already speaks for QUOTA. The host shows whatever this returns.
 */
fun reportFailureNotice(context: Context, kind: ReportFailureKind): String? = when (kind) {
    ReportFailureKind.QUOTA -> null
    ReportFailureKind.STORAGE -> context.getString(R.string.export_failed_storage)
    ReportFailureKind.OTHER -> context.getString(R.string.export_report_failed)
}

/** Tells the host about a failed report. A created report, or a QUOTA failure (own dialog), says nothing. */
internal fun announceReportFailure(context: Context, result: ReportResult) {
    if (result is ReportResult.Failed) reportFailureNotice(context, result.kind)?.let { ExportFailures.announce(it) }
}

/**
 * The steps generateReport goes through, in order. The failure log names the one it was in. Every step is
 * entered on every successful run, and a test pins that, so a constant added here without being entered
 * fails the test. A new section added to the reporter without a step still logs the previous one:
 * nothing can check that.
 */
enum class ReportStage(val label: String) {
    CREATE_DOCUMENT("create document"),
    PAGE_NUMBERS("page numbers"),
    COVER_PAGE("cover page"),
    DESIGN_PARAMETERS("design parameters"),
    CALCULATION_METHODOLOGY("calculation methodology"),
    RESULTS("results"),
    SAFETY_CHECKS("safety checks"),
    ENGINEERING_DRAWING("engineering drawing"),
    BAR_BENDING_SCHEDULE("bar bending schedule"),
    BILL_OF_QUANTITIES("bill of quantities"),
    SITE_PHOTOGRAPHS("site photographs"),
    SIGNATURE("signature"),
    FOOTER("footer"),
    CLOSE("close")
}
