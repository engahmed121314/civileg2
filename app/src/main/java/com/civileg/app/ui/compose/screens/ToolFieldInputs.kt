package com.civileg.app.ui.compose.screens

// Field reading shared by the tool screens (rebar tools, quick tools), kept out of the Compose files so it can be
// tested without a UI.

/**
 * A tool field as the reader sees it: the label above the box, and the text inside it.
 *
 * [positive] marks a field where zero is not an answer - a bar diameter, a length, a count. The tools used to hand
 * those to an engine that replaced a zero with a default (a 4 mm bar for a typed 0), so the page printed a result
 * for something nobody described.
 */
internal class ToolField(val label: String, val raw: String, val wholeNumber: Boolean = false, val positive: Boolean = false)

/**
 * The first field whose text is not a number, or null when every field parses.
 *
 * Both screens used to parse their fields inside the button's call arguments with `?: return@AppButton`, so a blank
 * or mistyped field made the tap do nothing at all - no message, no change, nothing on screen to say why. This finds
 * the field a message has to name; the tools report it through the snackbar they already show calculation errors in.
 */
internal fun firstUnreadableField(fields: List<ToolField>): ToolField? =
    fields.firstOrNull { f ->
        val value = if (f.wholeNumber) f.raw.trim().toIntOrNull()?.toDouble() else f.raw.trim().toDoubleOrNull()
        value == null || (f.positive && value <= 0.0)
    }
