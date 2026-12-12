package com.civileg.app.domain.calculations.column

/**
 * The words a frames column verdict is printed in, on the card and on the sheet, built from [ColumnStatus] and nothing
 * else. A pass that skipped a check is not a failure and must not be printed as one, and a pass is not printed at all
 * when the result does not say whether anything was skipped.
 *
 * SAFE and the incomplete state print [ColumnStatus.label], the same words the standalone column page exports, so the two
 * pages cannot describe the same state differently. A computed failure keeps the frames sheet's existing word, UNSAFE.
 */
object ColumnVerdictText {

    fun label(status: ColumnStatus?): String = when (status) {
        null -> "PRELIMINARY - NOT RECORDED"   // saved before the status existed: one boolean cannot say which happened
        ColumnStatus.FAIL -> "UNSAFE"
        else -> status.label                    // SAFE, or PRELIMINARY - UNVERIFIED; the reason is in the warnings
    }
}
