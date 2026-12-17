package com.civileg.app.ui.compose.screens

// The rebar tools' field reading, kept out of the Compose file so it can be tested without a UI.

/** A tool field as the reader sees it: the label above the box, and the text inside it. */
internal class RebarInput(val label: String, val raw: String, val wholeNumber: Boolean = false)

/**
 * The first field whose text is not a number, or null when every field parses.
 *
 * The rebar tools used to parse their fields inside the button's call arguments with `?: return@AppButton`, so a blank
 * or mistyped field made the tap do nothing at all - no message, no change, nothing on screen to say why. This finds
 * the field a message has to name; the tools report it through the snackbar they already show calculation errors in.
 */
internal fun firstUnreadableField(fields: List<RebarInput>): RebarInput? =
    fields.firstOrNull { f ->
        if (f.wholeNumber) f.raw.trim().toIntOrNull() == null else f.raw.trim().toDoubleOrNull() == null
    }
