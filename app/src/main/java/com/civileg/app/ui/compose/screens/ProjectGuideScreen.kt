package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.ui.components.AppText

/** One step of the project guide: what to open, what to enter, and the page it opens. */
private data class GuideStep(
    val titleRes: Int,
    val pageRes: Int,
    val bodyRes: Int,
    val route: (Long) -> String
)

/**
 * The short guide from an example to a whole house, foundations to finishes.
 *
 * Six steps in the order the work happens. Each one names the page to open and what to enter there, so a
 * reader never has to work out which page comes next, and each step opens its page with the project's id
 * already in the route.
 *
 * The steps describe what the pages do today: where the app does not yet carry a load from one page to the
 * next, the step says the number is typed and where it is read from, rather than pretending the hand-off
 * exists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectGuideScreen(
    projectId: Long,
    projectName: String,
    onOpen: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val steps = listOf(
        GuideStep(R.string.guide_step1_title, R.string.guide_step1_page, R.string.guide_step1_body) { "projects" },
        GuideStep(R.string.guide_step2_title, R.string.guide_step2_page, R.string.guide_step2_body) { "plan_2d/$it" },
        GuideStep(R.string.guide_step3_title, R.string.guide_step3_page, R.string.guide_step3_body) { "project/$it/column" },
        GuideStep(R.string.guide_step4_title, R.string.guide_step4_page, R.string.guide_step4_body) { "project/$it/column" },
        GuideStep(R.string.guide_step5_title, R.string.guide_step5_page, R.string.guide_step5_body) { "project/$it/boq" },
        GuideStep(R.string.guide_step6_title, R.string.guide_step6_page, R.string.guide_step6_body) { "project_summary/$it" }
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        AppText(stringResource(R.string.guide_title), fontWeight = FontWeight.Bold)
                        if (projectName.isNotBlank()) {
                            AppText(projectName, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            item {
                AppText(
                    stringResource(R.string.guide_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(steps.size) { index ->
                val step = steps[index]
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AppText(
                            stringResource(step.titleRes),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        AppText(
                            stringResource(step.pageRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        AppText(stringResource(step.bodyRes), style = MaterialTheme.typography.bodyMedium)
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { onOpen(step.route(projectId)) }) {
                                AppText(stringResource(R.string.guide_open), style = MaterialTheme.typography.labelLarge)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
            item {
                AppText(
                    stringResource(R.string.guide_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
