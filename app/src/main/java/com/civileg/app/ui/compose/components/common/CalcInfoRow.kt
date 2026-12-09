package com.civileg.app.ui.compose.components.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.ui.components.AppText

/**
 * One result line: the label, the number, and, when the number needs a word of explanation, an
 * exclamation mark that opens that explanation under the line.
 *
 * The mark exists because a page's caveats used to be printed inside the row labels themselves,
 * which is how a summary became a paragraph: "(PARTIAL, APPROXIMATE: plate-model areas, excludes
 * connections, bracing and undesigned members)". The number stays scannable and the caveat stays
 * one tap away, attached to the number it qualifies instead of floating somewhere below the card.
 *
 * It is the same mark everywhere: a small ring with an exclamation point, closed by default, its
 * state kept per row.
 */
@Composable
fun CalcInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    valueColor: Color = Color.Unspecified,
    bold: Boolean = false
) {
    var open by rememberSaveable(label, value) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AppText(
                text = label,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            AppText(
                text = value,
                fontSize = 12.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                color = valueColor
            )
            if (note != null) {
                ExclamationMark(open = open, onClick = { open = !open })
            }
        }
        if (note != null) {
            AnimatedVisibility(visible = open) {
                AppText(
                    text = note,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                )
            }
        }
    }
}

/**
 * The exclamation mark itself: a ring with a "!" in it, the size of the text it sits beside.
 * Tapping it is the only thing it does.
 */
@Composable
fun ExclamationMark(
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (open) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        contentColor = if (open) MaterialTheme.colorScheme.onPrimary
                       else MaterialTheme.colorScheme.primary,
        shape = CircleShape,
        modifier = modifier
            .padding(start = 6.dp)
            .size(18.dp)
            .clickable { onClick() }
    ) {
        Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            AppText(
                text = "!",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * A heading with the sentence behind its own exclamation mark.
 *
 * CalcInfoRow puts the mark on a value, which is where it belongs when the sentence explains one
 * number. A table, a block or a chart has no value to hang it on, so the mark goes on the heading
 * that names it and the reader who wants the why taps there. Same mark, same behaviour, one
 * heading instead of a value.
 */
@Composable
fun NoteHeader(
    title: String,
    note: String?,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    titleWeight: FontWeight? = FontWeight.Bold
) {
    var open by rememberSaveable(title, note) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(
                text = title,
                style = titleStyle,
                fontWeight = titleWeight,
                color = titleColor,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (note != null) {
                ExclamationMark(open = open, onClick = { open = !open })
            }
        }
        if (note != null) {
            AnimatedVisibility(visible = open) {
                AppText(
                    text = note,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                )
            }
        }
    }
}
