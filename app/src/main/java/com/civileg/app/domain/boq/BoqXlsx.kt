// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * A reader for an .xlsx workbook, small on purpose.
 *
 * The page imports the user's own spreadsheet, so it has to read one. An .xlsx file is a zip of XML
 * parts, and the page needs three of them: the shared string table, the workbook's sheet list, and
 * the cells of the sheet it reads. Everything else in the package (styles, formats, charts, print
 * settings) is ignored, because the page reads values, not presentation.
 *
 * What it does not do: it does not evaluate formulas. A cell whose value is a formula is read as the
 * cached value the file stores, which is what the file shows when it is opened without recalculation.
 * A cell with no cached value comes back empty, and the import refuses the row that needed it rather
 * than computing something the spreadsheet did not.
 */
object BoqXlsx {

    /** One sheet: its name and its cells, one list per row, padded so column i is always column i. */
    data class Sheet(val name: String, val rows: List<List<String>>)

    sealed class ReadResult {
        data class Success(val sheets: List<Sheet>) : ReadResult()
        data class Failure(val reason: String) : ReadResult()
    }

    /** A guard against a file that is not a rate sheet: 20,000 rows is far more than a BOQ holds. */
    private const val MAX_ROWS = 20_000

    fun read(bytes: ByteArray): ReadResult {
        val parts = try {
            unzip(bytes)
        } catch (e: Exception) {
            return ReadResult.Failure("The file is not a readable .xlsx package")
        }
        val workbook = parts["xl/workbook.xml"]?.let { parse(it) }
            ?: return ReadResult.Failure("The package has no workbook part, so it is not an .xlsx file")
        val shared = parts["xl/sharedStrings.xml"]?.let { parse(it) }?.let { readSharedStrings(it) } ?: emptyList()
        val rels = parts["xl/_rels/workbook.xml.rels"]?.let { parse(it) }?.let { readRels(it) } ?: emptyMap()

        val sheets = mutableListOf<Sheet>()
        val sheetElements = workbook.getElementsByTagName("sheet")
        for (i in 0 until sheetElements.length) {
            val element = sheetElements.item(i) as? Element ?: continue
            val name = element.getAttribute("name")
            val relId = element.getAttribute("r:id").ifBlank { element.getAttribute("id") }
            val target = rels[relId]
            val path = when {
                target == null -> if (i == 0) "xl/worksheets/sheet1.xml" else continue
                target.startsWith("/") -> target.removePrefix("/")
                else -> "xl/" + target
            }
            val part = parts[path] ?: continue
            val document = parse(part) ?: continue
            sheets += Sheet(name, readCells(document, shared))
        }
        if (sheets.isEmpty()) return ReadResult.Failure("The workbook has no readable sheet")
        return ReadResult.Success(sheets)
    }

    // ── the package ───────────────────────────────────────────────────────────────────────────

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (!entry.isDirectory && (name.startsWith("xl/") || name == "[Content_Types].xml")) {
                    out[name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }

    private fun parse(bytes: ByteArray): Document? = try {
        val factory = DocumentBuilderFactory.newInstance()
        // A workbook is data, not a document: no external entity is ever resolved from it.
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.isExpandEntityReferences = false
        factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    } catch (e: Exception) {
        null
    }

    // ── the parts ────────────────────────────────────────────────────────────────────────────

    private fun readSharedStrings(document: Document): List<String> {
        val out = mutableListOf<String>()
        val items = document.getElementsByTagName("si")
        for (i in 0 until items.length) {
            val element = items.item(i) as? Element ?: continue
            out += textOf(element)
        }
        return out
    }

    private fun readRels(document: Document): Map<String, String> {
        val out = mutableMapOf<String, String>()
        val items = document.getElementsByTagName("Relationship")
        for (i in 0 until items.length) {
            val element = items.item(i) as? Element ?: continue
            val id = element.getAttribute("Id")
            val target = element.getAttribute("Target")
            if (id.isNotBlank() && target.isNotBlank()) out[id] = target
        }
        return out
    }

    private fun readCells(document: Document, shared: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val rowElements = document.getElementsByTagName("row")
        for (i in 0 until rowElements.length) {
            if (rows.size >= MAX_ROWS) break
            val rowElement = rowElements.item(i) as? Element ?: continue
            val cells = mutableMapOf<Int, String>()
            var column = 0
            val children = rowElement.childNodes
            for (c in 0 until children.length) {
                val node = children.item(c)
                if (node !is Element || node.tagName != "c") continue
                val reference = node.getAttribute("r")
                val index = if (reference.isBlank()) column else columnIndex(reference)
                column = index + 1
                cells[index] = valueOf(node, shared)
            }
            val width = (cells.keys.maxOrNull() ?: -1) + 1
            rows += (0 until width).map { cells[it].orEmpty() }
        }
        return rows
    }

    /** The cached value of one cell: a shared string, an inline string, or the text the cell holds. */
    private fun valueOf(cell: Element, shared: List<String>): String {
        val type = cell.getAttribute("t")
        if (type == "inlineStr") {
            val isElements = cell.getElementsByTagName("is")
            if (isElements.length > 0) return textOf(isElements.item(0) as Element)
            return ""
        }
        val valueElements = cell.getElementsByTagName("v")
        if (valueElements.length == 0) return ""
        val raw = valueElements.item(0)?.textContent.orEmpty()
        if (type == "s") {
            val index = raw.trim().toIntOrNull() ?: return ""
            return shared.getOrNull(index).orEmpty()
        }
        return raw
    }

    /** Every `<t>` under an element, joined: a rich-text cell splits its text into runs. */
    private fun textOf(element: Element): String {
        val texts = element.getElementsByTagName("t")
        if (texts.length == 0) return ""
        val builder = StringBuilder()
        for (i in 0 until texts.length) {
            val node: Node = texts.item(i)
            builder.append(node.textContent.orEmpty())
        }
        return builder.toString()
    }

    /** "AB12" -> 27. The letters of a cell reference are a base-26 number. */
    private fun columnIndex(reference: String): Int {
        var index = 0
        for (character in reference) {
            val upper = character.uppercaseChar()
            if (upper !in 'A'..'Z') break
            index = index * 26 + (upper - 'A' + 1)
        }
        return index - 1
    }
}
