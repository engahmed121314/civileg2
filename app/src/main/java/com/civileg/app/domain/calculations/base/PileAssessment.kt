package com.civileg.app.domain.calculations.base

/**
 * The three things a pile design's verdict can be, kept apart because they mean different things to a reader.
 *
 * [SAFE] is a design whose every check ran and passed. [NOT_SAFE] is a design a check failed - the reader must change
 * something. [NOT_ESTABLISHED] is a design the app declined to assess: a check that needs a model this app does not
 * have, a condition it refused for want of geometry, or an input the user has not entered yet. Printing NOT SAFE
 * beside that last case tells the reader his design failed when the truth is nobody checked it, and the reader who
 * then changes a dimension to satisfy a word is designing to an artefact.
 *
 * The pile page printed the two-state word for every one of the engine's correct refusals, because the screen took its
 * verdict from isSafe alone. This is the middle state the waffle page needed for the same reason from the other side.
 */
enum class PileVerdict { SAFE, NOT_SAFE, NOT_ESTABLISHED }

/**
 * One rule for the pile verdict: a failure outranks a declined condition, and a declined condition outranks the bare
 * isSafe flag, which cannot tell the two apart.
 *
 * @param isSafe the engine's own overall flag, true only when every listed check ran and passed.
 * @param failedCheck true when a check that RAN failed. A real failure is a failure however much else was declined.
 * @param declinedCondition true when the app declined to assess something: a model it does not implement, a check
 *   refused for want of geometry, or an input prompt still open.
 */
fun pileVerdict(isSafe: Boolean, failedCheck: Boolean, declinedCondition: Boolean): PileVerdict = when {
    isSafe -> PileVerdict.SAFE
    failedCheck -> PileVerdict.NOT_SAFE
    declinedCondition -> PileVerdict.NOT_ESTABLISHED
    else -> PileVerdict.NOT_SAFE
}
