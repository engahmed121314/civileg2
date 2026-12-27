// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

object CsvEncoder {
    fun row(values: Iterable<Any?>): String =
        values.joinToString(",") { cell(it?.toString().orEmpty()) }

    fun cell(value: String): String =
        "\"" + value.replace("\"", "\"\"") + "\""
}
