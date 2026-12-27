// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

// Field reading shared by the tool screens (rebar tools, quick tools), kept out of the Compose files so it can be
// tested without a UI.

/** A tool field as the reader sees it: the label above the box, and the text inside it. */
internal class ToolField(val label: String, val raw: String, val wholeNumber: Boolean = false)

/**
 * The first field whose text is not a number, or null when every field parses.
 *
 * Both screens used to parse their fields inside the button's call arguments with `?: return@AppButton`, so a blank
 * or mistyped field made the tap do nothing at all - no message, no change, nothing on screen to say why. This finds
 * the field a message has to name; the tools report it through the snackbar they already show calculation errors in.
 */
internal fun firstUnreadableField(fields: List<ToolField>): ToolField? =
    fields.firstOrNull { f ->
        if (f.wholeNumber) f.raw.trim().toIntOrNull() == null else f.raw.trim().toDoubleOrNull() == null
    }
