// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow

/**
 * The bill's rows with their item numbers assigned after the rows have been chosen.
 *
 * A number assigned before a row is filtered out leaves a gap: the raft's steel row is issued only when the
 * schedule is, so a bill numbered first and filtered second reads 1 then 3 - which tells a reader a line is
 * missing and says nothing about which. Numbering is therefore the last thing that happens to a bill, and it
 * happens here once rather than in each takeoff.
 */
fun List<BoqRow>.numberedItems(): List<BoqRow> =
    mapIndexed { index, row -> row.copy(item = (index + 1).toString()) }
