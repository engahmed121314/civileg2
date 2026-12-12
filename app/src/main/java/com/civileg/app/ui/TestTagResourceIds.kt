package com.civileg.app.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * Publishes this composition's test tags as accessibility resource ids.
 *
 * Compose keeps a test tag in the semantics tree only. Until the root node carries this flag, an
 * on-device accessibility dump carries no resource-id for any Compose node, so a UI walk cannot look
 * a field up by name; a walk that matches on a visible label instead is looking for English text on a
 * device that may be running in Arabic, and there it misses whatever the page does.
 *
 * The accessibility delegate reads the flag from the root node of the composition, so it is applied
 * once, at the composition root. It changes nothing a user sees or hears: it sets no text, no content
 * description, no size, no click action and no behaviour, and a node that carries no test tag gets no
 * id from it. A test tag is not a label and is never read out.
 */
fun Modifier.publishTestTagsAsResourceIds(): Modifier =
    semantics { testTagsAsResourceId = true }
