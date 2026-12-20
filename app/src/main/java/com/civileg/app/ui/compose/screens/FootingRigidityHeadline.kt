package com.civileg.app.ui.compose.screens

import androidx.annotation.StringRes
import com.civileg.app.R

/**
 * The headline the strip and raft cards print where a verdict belongs, decided once for both pages.
 *
 * The headline is the one line the user reads as the design's verdict, so it is never an instruction.
 * A page whose advanced soil-stiffness panel is closed was never offered Es or K, and it answers that
 * by reporting the checks it did run - in the narrower words of footing_safe_review, which is the same
 * fact the isolated footing page states in the same words. With the panel open the fields sit on the
 * screen in front of the user, so the prompt is a prompt about the design and it stays where it was.
 *
 * The two wordings are deliberately different and must not be tidied into one. The closed-panel
 * headline does not claim the design is safe, because the rigid method was not assessed and the
 * checks passing does not establish that it applies; the engine says the same thing with
 * Result.verdictIncomplete. Merging the two strings would make the page claim a safety it never
 * established.
 */
/** The prompt that names the input the ECP 6-7-3-2 check waits for. Only reachable with the panel open. */
@StringRes
fun stripRigidityPromptRes(krNull: Boolean, needsK: Boolean, betaNull: Boolean): Int = when {
    krNull && needsK && betaNull -> R.string.strip_rigidity_enter_esoil_k
    krNull -> R.string.strip_rigidity_enter_esoil
    else -> R.string.strip_rigidity_enter_k
}

@StringRes
fun stripHeadlineRes(
    advancedOpen: Boolean,
    isSafe: Boolean,
    checksOk: Boolean,
    notRigid: Boolean,
    krNull: Boolean,
    needsK: Boolean,
    betaNull: Boolean
): Int = when {
    isSafe -> R.string.raft_safe
    !checksOk -> R.string.raft_unsafe
    notRigid -> R.string.strip_rigidity_not_rigid
    advancedOpen -> stripRigidityPromptRes(krNull, needsK, betaNull)
    else -> R.string.footing_safe_review
}

/** The raft card's headline; the same decision with the raft wording where the two pages differ. */
@StringRes
fun raftHeadlineRes(
    advancedOpen: Boolean,
    isSafe: Boolean,
    checksOk: Boolean,
    notRigid: Boolean,
    krNull: Boolean,
    needsK: Boolean,
    betaNull: Boolean
): Int = when {
    isSafe -> R.string.raft_safe
    !checksOk -> R.string.raft_unsafe
    notRigid -> R.string.raft_rigidity_not_rigid
    advancedOpen && krNull && needsK && betaNull -> R.string.raft_rigidity_enter_esoil_k
    advancedOpen && krNull -> R.string.raft_rigidity_enter_esoil
    advancedOpen -> R.string.raft_rigidity_enter_k
    else -> R.string.footing_safe_review
}
