package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.domain.frameview.FrameCombinationRow
import com.civileg.app.domain.frameview.FrameLoadCaseRow
import com.civileg.app.ui.compose.components.common.isArabicUi

/**
 * The LOAD CASES card that floats over the canvas in the loads view.
 *
 * The reference shell keeps this on the canvas rather than in a tab: the loads are what the frame is carrying right now,
 * so they belong next to the drawing of that frame. The rows are the model's own - the case labels the loads were entered
 * under, then the combinations the page will factor them into - and the card says which of those combinations the run
 * behind the screen actually solved, because a row that looks like the others but has no result behind it is the one thing
 * a reader would take on trust.
 *
 * The palette is the app's, not the reference's: the reference is a dark shell, this page is themed, so the card is a
 * surface card like the legend instead of a dark panel.
 */
@Composable
fun FrameLoadCasesCard(
    cases: List<FrameLoadCaseRow>,
    combinations: List<FrameCombinationRow>,
    modifier: Modifier = Modifier
) {
    val ar = isArabicUi()
    Surface(
        modifier = modifier
            .widthIn(max = 290.dp)
            .heightIn(max = 330.dp),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = if (ar) "حالات الأحمال" else "LOAD CASES",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (cases.isEmpty()) {
                Text(
                    text = if (ar) "لا توجد أحمال مُدخلة بعد" else "No loads entered yet",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            for (row in cases) {
                Text(
                    text = row.loadCase,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 6.dp)
                )
                for (line in row.loads) {
                    Text(
                        text = line,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }
                if (row.entersNoCombination) {
                    Text(
                        text = if (ar) {
                            "لا يوجد توفيق يستخدم هذه الحالة، فأحمالها لا تدخل أي حل"
                        } else {
                            "No listed combination uses this case, so its loads enter no solve"
                        },
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            Text(
                text = if (ar) "التوافيق" else "COMBINATIONS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 10.dp)
            )
            for (row in combinations) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(
                        text = row.factors,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (row.solvedInThisRun) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Text(
                    text = row.name,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 1.dp)
                )
                for (note in row.notes) {
                    Text(
                        text = note,
                        fontSize = 9.sp,
                        color = if (row.solvedInThisRun) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}
