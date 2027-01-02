package com.civileg.app.ui.compose.screens



/**
 * Which notice a reopened frame carries, from the two facts the codec already computes.
 *
 * A record saved before the settings block existed carries none of the settings the verdict depends on, so every one
 * of them stands at the app default; a record that carries the block had its settings read back, and may still be
 * missing a key or two. The two are different facts about the record and a page that worded them the same would tell
 * an engineer his record was read when it was not.
 */
enum class FrameSettingsNoticeKind {
    /** The block was read back. The settings are the record's own. */
    RESTORED,

    /** The record predates the block, so every setting is the app default. */
    LEGACY_RECORD,

    /** No record has been reopened, or nothing is at stake. Nothing is printed. */
    NONE
}

/**
 * The notice a reopened record gets: [FrameSettingsNoticeKind.RESTORED] when its block was read back,
 * [FrameSettingsNoticeKind.LEGACY_RECORD] when it predates the block.
 *
 * @param hadBlock the codec's own answer for this record (FrameSettingsCodec.Decoded.hadBlock).
 * @param remaining the blocking keys still unconfirmed; empty when every setting was restored.
 */
fun frameSettingsNoticeKind(hadBlock: Boolean, remaining: List<String>): FrameSettingsNoticeKind = when {
    hadBlock -> FrameSettingsNoticeKind.RESTORED
    remaining.isNotEmpty() -> FrameSettingsNoticeKind.LEGACY_RECORD
    // A record with no block and nothing blocking cannot occur: no block means every load-bearing key is missing.
    // Printing nothing is the safe reading of a state that should not exist, rather than a claim about the record.
    else -> FrameSettingsNoticeKind.NONE
}