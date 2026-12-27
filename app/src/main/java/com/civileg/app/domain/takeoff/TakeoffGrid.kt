// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.takeoff

/**
 * The takeoff page's rows, by sheet.
 *
 * Immutable: every edit returns a new grid, so the page holds one value in `rememberSaveable` and a rotation or a
 * process death restores it exactly through [encode] and [decode].
 *
 * A row that carries nothing at all is a draft. It is on the page so a sheet has somewhere to be typed into, and it
 * is not measured, so a sheet of empty rows does not open in a refused state. The moment a draft carries a dimension
 * or a description it is a real row, and a real row that cannot be measured is refused and names the field it wants.
 */
data class TakeoffGrid(
    val rowsBySheet: Map<TakeoffSheet, List<TakeoffRow>> = emptyMap(),
    val nextRowNumber: Int = 1
) {

    fun rows(sheet: TakeoffSheet): List<TakeoffRow> = rowsBySheet[sheet].orEmpty()

    /** A blank row at the bottom of [sheet], numbered on from the rows that already carry something. */
    fun addRow(sheet: TakeoffSheet): TakeoffGrid {
        val row = TakeoffRow(
            id = "r$nextRowNumber",
            itemNo = (rows(sheet).count { !isDraft(it) } + 1).toString(),
            description = "",
            dims = TakeoffDims()
        )
        return copy(
            rowsBySheet = rowsBySheet + (sheet to rows(sheet) + row),
            nextRowNumber = nextRowNumber + 1
        )
    }

    /** One value of one row. A null clears the cell, which puts the row back in the sheet's refusal if it needs it. */
    fun update(rowId: String, field: TakeoffField, value: Double?): TakeoffGrid =
        mapRow(rowId) { it.copy(dims = it.dims.with(field, value)) }

    fun setItemNo(rowId: String, itemNo: String): TakeoffGrid = mapRow(rowId) { it.copy(itemNo = itemNo) }

    fun setDescription(rowId: String, description: String): TakeoffGrid =
        mapRow(rowId) { it.copy(description = description) }

    fun setNote(rowId: String, note: String): TakeoffGrid = mapRow(rowId) { it.copy(note = note) }

    fun setKind(rowId: String, kind: TakeoffRowKind): TakeoffGrid = mapRow(rowId) { it.copy(kind = kind) }

    /** The row gone, and the sheet gone with it when it was the last one: an empty app sheet leaves the tab strip. */
    fun removeRow(rowId: String): TakeoffGrid {
        val next = rowsBySheet.mapValues { (_, rows) -> rows.filterNot { it.id == rowId } }
            .filterValues { it.isNotEmpty() }
        return copy(rowsBySheet = next)
    }

    /** The sheet as it stands: every real row measured, the drafts left out. */
    fun result(sheet: TakeoffSheet): TakeoffSheetResult =
        TakeoffSheetCalculator.compute(sheet, rows(sheet).filterNot(::isDraft))

    /** The tab strip: the office's eight, then the app's own sheets that carry rows. */
    fun tabs(): List<TakeoffSheet> = TakeoffBook.tabs(rowsBySheet)

    /** Nothing typed anywhere: the page shows its first-run state rather than eight empty sheets. */
    val isEmpty: Boolean get() = rowsBySheet.values.all { rows -> rows.all(::isDraft) }

    private inline fun mapRow(rowId: String, transform: (TakeoffRow) -> TakeoffRow): TakeoffGrid {
        val entry = rowsBySheet.entries.firstOrNull { (_, rows) -> rows.any { it.id == rowId } } ?: return this
        val mapped = entry.value.map { if (it.id == rowId) transform(it) else it }
        return copy(rowsBySheet = rowsBySheet + (entry.key to mapped))
    }

    /**
     * The grid as one string, for `rememberSaveable`. Plain text with the enum names, so a value saved by one build
     * still reads in the next one: an unknown sheet or field is skipped rather than failing the restore.
     */
    fun encode(): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        sb.append("next=").append(nextRowNumber).append('\n')
        rowsBySheet.forEach { (sheet, rows) ->
            rows.forEach { row ->
                sb.append(sheet.name).append('|')
                    .append(escape(row.id)).append('|')
                    .append(escape(row.itemNo)).append('|')
                    .append(row.kind.name).append('|')
                    .append(escape(row.description)).append('|')
                    .append(escape(row.note)).append('|')
                    .append(
                        TakeoffField.entries.mapNotNull { field -> row.dims[field]?.let { field to it } }
                            .joinToString(",") { (field, value) -> "${field.name}=$value" }
                    )
                    .append('\n')
            }
        }
        return sb.toString()
    }

    companion object {

        private const val HEADER = "takeoff-grid-1"

        /** The page as it opens: the office's eight sheets, each with one blank row to type into. */
        fun start(): TakeoffGrid = TakeoffSheet.entries
            .filter { it.alwaysPresent }
            .fold(TakeoffGrid()) { grid, sheet -> grid.addRow(sheet) }

        fun decode(encoded: String): TakeoffGrid {
            val lines = encoded.split('\n')
            if (lines.firstOrNull() != HEADER) return TakeoffGrid()
            var next = 1
            val bySheet = LinkedHashMap<TakeoffSheet, MutableList<TakeoffRow>>()
            lines.drop(1).filter { it.isNotBlank() }.forEach { line ->
                if (line.startsWith("next=")) {
                    next = line.removePrefix("next=").toIntOrNull() ?: 1
                    return@forEach
                }
                val parts = line.split('|')
                if (parts.size < 7) return@forEach
                val sheet = TakeoffSheet.entries.firstOrNull { it.name == parts[0] } ?: return@forEach
                val kind = TakeoffRowKind.entries.firstOrNull { it.name == parts[3] } ?: TakeoffRowKind.ADDITION
                val dims = parts[6].split(',')
                    .filter { it.contains('=') }
                    .mapNotNull { pair ->
                        val field = TakeoffField.entries.firstOrNull { it.name == pair.substringBefore('=') }
                        val value = pair.substringAfter('=').toDoubleOrNull()
                        if (field != null && value != null) field to value else null
                    }
                    .toTypedArray()
                bySheet.getOrPut(sheet) { ArrayList() }.add(
                    TakeoffRow(
                        id = unescape(parts[1]),
                        itemNo = unescape(parts[2]),
                        description = unescape(parts[4]),
                        note = unescape(parts[5]),
                        dims = TakeoffDims.of(*dims),
                        kind = kind
                    )
                )
            }
            return TakeoffGrid(bySheet.mapValues { it.value.toList() }, next)
        }

        /** True when the row carries nothing a reader typed: no dimension, no description, no note. */
        fun isDraft(row: TakeoffRow): Boolean =
            row.dims.isEmpty && row.description.isBlank() && row.note.isBlank()

        private fun escape(text: String): String = text
            .replace("\\", "\\\\")
            .replace("|", "\\p")
            .replace("\n", "\\n")

        private fun unescape(text: String): String {
            val sb = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                if (ch == '\\' && i + 1 < text.length) {
                    when (text[i + 1]) {
                        'p' -> sb.append('|')
                        'n' -> sb.append('\n')
                        '\\' -> sb.append('\\')
                        else -> sb.append(text[i + 1])
                    }
                    i += 2
                } else {
                    sb.append(ch)
                    i++
                }
            }
            return sb.toString()
        }
    }
}
