package com.civileg.app.ui.compose.validation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.civileg.app.ui.components.AppText

/**
 * The header of one block of inputs: what the block is, the mark that opens the proof behind its
 * numbers, the arrow that opens the fields that belong to it but are not asked of everybody, and the
 * one line that has to stay readable while the block is closed.
 *
 * Three states, and the third is the one that goes wrong when a header is written inside a page:
 *  - closed, no caveat: the title and the two marks, nothing else;
 *  - open: the same header, with the block's advanced fields under it;
 *  - closed with a caveat: the header keeps one line under the title, because a caveat that changes
 *    what a number on screen means cannot sit behind a control. If the mark were the only thing left
 *    when the block closes, the page would be hiding the reason its own number reads as it does.
 *
 * The caveat is always one line, ellipsized rather than wrapped, so a header cannot grow back into
 * the paragraph this shape exists to remove. The detail belongs in the proof.
 */
@Composable
fun InputBlockHeader(
    title: String,
    advancedExpanded: Boolean,
    onAdvancedToggle: () -> Unit,
    advancedContentDescription: String,
    proofExpanded: Boolean,
    onProofToggle: () -> Unit,
    proofContentDescription: String,
    caveat: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().testTag("input_block_header"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppText(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Default.PriorityHigh,
                contentDescription = proofContentDescription,
                tint = if (proofExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .testTag("input_block_proof")
                    .clickable(onClick = onProofToggle)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .size(18.dp)
            )
            Icon(
                imageVector = if (advancedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = advancedContentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .testTag("input_block_advanced")
                    .clickable(onClick = onAdvancedToggle)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .size(20.dp)
            )
        }
        if (caveat != null) {
            AppText(
                caveat,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().testTag("input_block_caveat")
            )
        }
    }
}

/**
 * The panel the mark in an [InputBlockHeader] opens: the calculation itself, never a description of
 * it. It sits in a tray of its own, so the proof is visibly not part of the form.
 */
@Composable
fun ProofPanel(expanded: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = expanded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                .padding(8.dp)
                .testTag("proof_panel"),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) { content() }
    }
}
