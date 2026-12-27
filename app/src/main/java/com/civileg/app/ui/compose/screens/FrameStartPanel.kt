// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.domain.frameview.FrameTemplates

/**
 * The start screen: what the page offers before a model exists.
 *
 * The panel is a door, not a menu. Its primary button starts a free placement of the first member, which is what the
 * page is for; the two template cards sit under it as shortcuts that build a whole frame in one press. Each card states
 * the frame it will create, with the dimensions printed from [FrameTemplates] - the same constants the loader is called
 * with, so the card cannot promise a span the loader does not build.
 */
@Composable
fun FrameStartPanel(
    onPortal: () -> Unit,
    onTwoStory: () -> Unit,
    /** Starts a free placement of the first member. Null on a page that cannot place one: the button is not drawn
     *  there rather than drawn as a control that does nothing. */
    onStartPlacement: (() -> Unit)? = null,
    /** The tag the placement control carries, so a device case can press it by tag rather than by its label. */
    placementTestTag: String? = null,
    /** The code and view the canvas is drawing under, shown here because the floating readouts collapse while this
     *  panel is up. Null draws nothing. */
    statusLine: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.widthIn(max = 420.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        // Scrolls rather than clips. The panel sits in the canvas area, which is only the height left over on a
        // phone, and a Column that overflows a Surface is cut off at the Surface's edge: that is how the two template
        // cards went missing while the hint above them stayed visible. A scroll container measures to its content
        // when the content fits, so this changes nothing on a screen with room and keeps the cards reachable on one
        // without.
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(14.dp)
        ) {
            Text(
                text = stringResource(R.string.frame_start_title),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.frame_start_subtitle),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
            if (onStartPlacement != null) {
                Button(
                    onClick = onStartPlacement,
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                        .then(placementTestTag?.let { Modifier.testTag(it) } ?: Modifier),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.frame_start_place_first),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Text(
                    text = stringResource(R.string.frame_start_or_template),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                )
            }
            StartCard(
                title = stringResource(R.string.frame_start_portal),
                description = stringResource(
                    R.string.frame_start_portal_format,
                    formatComputed(FrameTemplates.PORTAL_SPAN_M),
                    formatComputed(FrameTemplates.PORTAL_HEIGHT_M),
                    formatComputed(FrameTemplates.PORTAL_UDL_KN_M)
                ),
                action = stringResource(R.string.frame_start_use),
                onAction = onPortal
            )
            StartCard(
                title = stringResource(R.string.frame_start_two_story),
                description = stringResource(
                    R.string.frame_start_two_story_format,
                    formatComputed(FrameTemplates.TWO_STORY_SPAN_M),
                    formatComputed(FrameTemplates.TWO_STORY_LOWER_HEIGHT_M),
                    formatComputed(FrameTemplates.TWO_STORY_UPPER_HEIGHT_M),
                    formatComputed(FrameTemplates.TWO_STORY_UDL_KN_M)
                ),
                action = stringResource(R.string.frame_start_use),
                onAction = onTwoStory
            )
            if (statusLine != null) {
                Text(
                    text = statusLine,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun StartCard(title: String, description: String, action: String, onAction: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = description,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Button(onClick = onAction) {
                Text(text = action, fontSize = 11.sp)
            }
        }
    }
}
