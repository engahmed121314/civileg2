// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * The workbook's own structure: its sheets, their order, and the lines each sheet carries.
 *
 * This is the navigation of the quantities page and the skeleton of the build-up sheet. It is not a
 * second catalogue and it is not a mapping of the workbook onto every rate-bearing row of the price
 * file. A line keeps the workbook's own id and its own position, and it points at a catalogue key
 * when one matches. The key is a separate field on purpose:
 *
 *  - a workbook id is never rewritten into a catalogue id, so the page can print the workbook's own
 *    numbering and still resolve an item;
 *  - two workbook lines may point at the same catalogue item without collapsing into one row,
 *    because the workbook repeats items and each repetition is its own measured line;
 *  - a line with no catalogue key is kept and shown as unmatched rather than dropped.
 *
 * [MapSource.DERIVED] is what the page starts from when no workbook map has been imported: one
 * sheet per trade section, one line per catalogue item, in catalogue order. It is labelled as
 * derived everywhere it is shown, so it is never mistaken for the workbook's own sheet names and
 * line ids. [MapSource.IMPORTED] is the workbook's own structure, read from a file the user holds.
 */
data class WorkbookLine(
    /** The workbook's own line id. Unique inside the map; never a catalogue key. */
    val lineId: String,
    /** Position of the line inside its sheet, 1-based, as the workbook prints it. */
    val order: Int,
    /** The number the workbook prints for the item, when it prints one. A label, not a key: it repeats. */
    val sourceNo: String,
    val description: String,
    val unit: BoqUnit,
    /**
     * True when the source prints no unit for this line. Such a line is never priced: no region
     * choice and no rate can supply a unit the source does not state.
     */
    val unitIsBlank: Boolean,
    /** The catalogue item this line resolves to, or null when the line is unmatched. */
    val catalogueKey: String?
)

data class WorkbookSheet(
    val sheetId: String,
    /** 1-based position of the sheet in the workbook. */
    val order: Int,
    val nameAr: String,
    val nameEn: String,
    val lines: List<WorkbookLine>
)

enum class MapSource(val labelAr: String, val labelEn: String) {
    DERIVED("هيكل مشتق من الكتالوج", "structure derived from the catalogue"),
    IMPORTED("هيكل مستورد من ملف المقايسة", "structure imported from the workbook map")
}

data class WorkbookMap(val source: MapSource, val sheets: List<WorkbookSheet>) {

    // These are computed from the sheets rather than kept in fields, and that is deliberate: the
    // sheet's snapshot is written and read back with reflection, and a delegated field is neither
    // written nor readable that way. A field here is a field that comes back null from the store.
    val lines: List<WorkbookLine> get() = sheets.flatMap { it.lines }

    private val byLineId: Map<String, WorkbookLine> get() = lines.associateBy { it.lineId }

    private val byItem: Map<String, List<WorkbookLine>>
        get() = lines.filter { it.catalogueKey != null }.groupBy { it.catalogueKey!! }

    fun line(lineId: String): WorkbookLine? = byLineId[lineId]

    fun sheetOfLine(lineId: String): WorkbookSheet? = sheets.firstOrNull { sheet -> sheet.lines.any { it.lineId == lineId } }

    /** Every line that resolves to [catalogueKey], in workbook order. Empty when no line carries it. */
    fun linesForItem(catalogueKey: String): List<WorkbookLine> = byItem[catalogueKey].orEmpty()

    /** The distinct catalogue keys the map covers. */
    fun catalogueKeys(): Set<String> = byItem.keys
}

object WorkbookMaps {

    /**
     * The structure the page opens on before a map is imported: the catalogue's own trade sections
     * in the workbook's trade order, one line per item, in catalogue order.
     *
     * Line ids are built from the sheet and the position (`S03-007`) because the workbook's printed
     * item number repeats and cannot identify a line. The printed number is kept in [WorkbookLine.sourceNo]
     * and shown beside the line.
     */
    fun derived(catalogue: List<CatalogueItem> = BoqCatalogue.items): WorkbookMap {
        val sheets = TradeSection.entries.mapIndexed { sectionIndex, section ->
            // Inside a trade section the lines follow the workbook's printed item number, which is the
            // order the workbook itself lists them in. An item with no readable number keeps its
            // catalogue position after the numbered ones rather than being given a number.
            val items = catalogue.filter { it.section == section }
                .sortedBy { it.sourceNo.trim().toIntOrNull() ?: Int.MAX_VALUE }
            val sheetId = "S" + (sectionIndex + 1).toString().padStart(2, '0')
            WorkbookSheet(
                sheetId = sheetId,
                order = sectionIndex + 1,
                nameAr = section.labelAr,
                nameEn = section.labelEn,
                lines = items.mapIndexed { index, item ->
                    WorkbookLine(
                        lineId = "$sheetId-" + (index + 1).toString().padStart(3, '0'),
                        order = index + 1,
                        sourceNo = item.sourceNo,
                        description = item.descriptionAr,
                        unit = item.unit,
                        unitIsBlank = false,
                        catalogueKey = item.id
                    )
                }
            )
        }
        return WorkbookMap(MapSource.DERIVED, sheets)
    }
}

sealed class WorkbookMapResult {
    data class Success(val map: WorkbookMap, val report: ImportReport) : WorkbookMapResult()
    data class Failure(val reason: String, val report: ImportReport) : WorkbookMapResult()
}

/**
 * Reads the workbook map: the sheets, their order, and the lines each sheet carries, as the
 * workbook prints them.
 *
 * The map is a private file the user holds, not a bundle in the app. Its shape is
 *
 * ```json
 * { "kind": "boq-workbook-map",
 *   "sheets": [ { "sheet": "1", "nameAr": "...", "nameEn": "...",
 *                 "lines": [ { "line": "1.1", "no": "1", "description": "...", "unit": "م3", "item": "b001" } ] } ] }
 * ```
 *
 * A line with an item key the catalogue does not hold is kept as unmatched and warned about, because
 * an unmatched line has to be shown on the page rather than disappear from it. A line with no unit
 * is kept with [WorkbookLine.unitIsBlank] set, and the page will refuse to price it.
 */
object BoqWorkbookMapImport {

    const val KIND = "boq-workbook-map"

    fun parse(json: String): WorkbookMapResult {
        val root = try {
            JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
        } catch (e: Exception) {
            null
        } ?: return fail("The file is not readable JSON")

        if (string(root, "kind") != KIND) return fail("This is not a workbook map file")
        val sheetsJson = root.getAsJsonArray("sheets") ?: return fail("The file has no sheets")

        val sheets = mutableListOf<WorkbookSheet>()
        val rejected = mutableListOf<RejectedEntry>()
        val warnings = mutableListOf<String>()
        val seenLineIds = mutableSetOf<String>()
        var read = 0

        sheetsJson.forEachIndexed { sheetIndex, element ->
            val sheetObj = element as? JsonObject
            if (sheetObj == null) {
                rejected += RejectedEntry("sheet ${sheetIndex + 1}", "not an object")
                return@forEachIndexed
            }
            val sheetId = string(sheetObj, "sheet")?.trim().orEmpty()
                .ifBlank { (sheetIndex + 1).toString() }
            val nameAr = string(sheetObj, "nameAr")?.trim().orEmpty()
            val nameEn = string(sheetObj, "nameEn")?.trim().orEmpty()
            if (nameAr.isEmpty() && nameEn.isEmpty()) {
                rejected += RejectedEntry("sheet $sheetId", "no sheet name")
                return@forEachIndexed
            }
            val linesJson = sheetObj.getAsJsonArray("lines") ?: return@forEachIndexed
            val lines = mutableListOf<WorkbookLine>()
            linesJson.forEachIndexed { lineIndex, lineElement ->
                read++
                val where = "sheet $sheetId line ${lineIndex + 1}"
                val lineObj = lineElement as? JsonObject
                if (lineObj == null) {
                    rejected += RejectedEntry(where, "not an object")
                    return@forEachIndexed
                }
                val lineId = string(lineObj, "line")?.trim().orEmpty()
                if (lineId.isEmpty()) {
                    rejected += RejectedEntry(where, "no line id")
                    return@forEachIndexed
                }
                if (!seenLineIds.add(lineId)) {
                    rejected += RejectedEntry(where, "line id \"$lineId\" is used twice in the map")
                    return@forEachIndexed
                }
                val unitLabel = string(lineObj, "unit")?.trim().orEmpty()
                val unit = BoqUnit.fromLabel(unitLabel)
                val blankUnit = unitLabel.isEmpty()
                if (blankUnit) {
                    warnings += "$where: the workbook prints no unit, so the line will not be priced"
                }
                val key = string(lineObj, "item")?.trim().orEmpty().ifBlank { null }
                if (key != null && BoqCatalogue.byId[key] == null) {
                    warnings += "$where: no catalogue item \"$key\", the line is shown as unmatched"
                }
                lines += WorkbookLine(
                    lineId = lineId,
                    order = lineIndex + 1,
                    sourceNo = string(lineObj, "no")?.trim().orEmpty(),
                    description = string(lineObj, "description")?.trim().orEmpty(),
                    unit = unit,
                    unitIsBlank = blankUnit,
                    catalogueKey = key?.takeIf { BoqCatalogue.byId[it] != null }
                )
            }
            sheets += WorkbookSheet(
                sheetId = sheetId,
                order = sheetIndex + 1,
                nameAr = nameAr.ifBlank { nameEn },
                nameEn = nameEn.ifBlank { nameAr },
                lines = lines
            )
        }

        val report = ImportReport(read, sheets.sumOf { it.lines.size }, rejected, warnings)
        if (sheets.isEmpty()) return WorkbookMapResult.Failure("No usable sheet in the map", report)
        return WorkbookMapResult.Success(WorkbookMap(MapSource.IMPORTED, sheets), report)
    }

    private fun fail(reason: String) = WorkbookMapResult.Failure(reason, ImportReport(0, 0))

    private fun string(obj: JsonObject, key: String): String? {
        return try {
            val e = obj.get(key)
            if (e == null || e.isJsonNull || !e.isJsonPrimitive) null else e.asString
        } catch (e: Exception) {
            null
        }
    }
}
