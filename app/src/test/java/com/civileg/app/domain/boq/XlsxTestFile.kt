// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a real .xlsx package in memory, so the import is tested against the file format rather than
 * against a stub of it: the zip, the workbook part, its relationships, the shared string table and
 * the cells are all written the way a spreadsheet application writes them.
 *
 * A [String] cell becomes a shared string and a [Number] cell becomes a numeric cell, which is what
 * lets a test prove both the text path and the spreadsheet-date path. A `null` cell is left out of
 * the row entirely, the way a spreadsheet leaves a cell that was never filled, so a test can build a
 * row that is short or has a hole in it.
 */
object XlsxTestFile {

    fun write(sheetName: String, rows: List<List<Any>>): ByteArray =
        writeSheets(listOf(sheetName to rows.map { row -> row.map { it as Any? } }))

    /** One workbook with [sheets] sheets, in the order given, each with its own rows. */
    fun writeSheets(sheets: List<Pair<String, List<List<Any?>>>>): ByteArray {
        val strings = mutableListOf<String>()
        val index = mutableMapOf<String, Int>()
        fun shared(text: String): Int = index.getOrPut(text) {
            strings += text
            strings.size - 1
        }

        val sheetParts = sheets.mapIndexed { sheetIndex, (_, rows) ->
            val sheetRows = StringBuilder()
            rows.forEachIndexed { rowIndex, cells ->
                sheetRows.append("<row r=\"").append(rowIndex + 1).append("\">")
                cells.forEachIndexed { columnIndex, value ->
                    if (value == null) return@forEachIndexed
                    val reference = columnLetters(columnIndex) + (rowIndex + 1)
                    when (value) {
                        is Number -> sheetRows.append("<c r=\"").append(reference).append("\"><v>")
                            .append(numberText(value.toDouble())).append("</v></c>")
                        else -> {
                            val id = shared(value.toString())
                            sheetRows.append("<c r=\"").append(reference).append("\" t=\"s\"><v>")
                                .append(id).append("</v></c>")
                        }
                    }
                }
                sheetRows.append("</row>")
            }
            sheetIndex to sheetRows.toString()
        }

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val overrides = sheets.indices.joinToString("") { i ->
                "<Override PartName=\"/xl/worksheets/sheet${i + 1}.xml\" " +
                    "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            }
            put(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                |<Default Extension="xml" ContentType="application/xml"/>
                |<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                |$overrides
                |<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
                |</Types>""".trimMargin()
            )
            val sheetElements = sheets.mapIndexed { i, (name, _) ->
                "<sheet name=\"${escape(name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>"
            }.joinToString("")
            put(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                |<sheets>$sheetElements</sheets>
                |</workbook>""".trimMargin()
            )
            val rels = sheets.indices.joinToString("") { i ->
                "<Relationship Id=\"rId${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${i + 1}.xml\"/>"
            } + "<Relationship Id=\"rId${sheets.size + 1}\" " +
                "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings\" " +
                "Target=\"sharedStrings.xml\"/>"
            put(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                |$rels
                |</Relationships>""".trimMargin()
            )
            put(
                "xl/sharedStrings.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${strings.size}" uniqueCount="${strings.size}">
                |${strings.joinToString("") { "<si><t xml:space=\"preserve\">${escape(it)}</t></si>" }}
                |</sst>""".trimMargin()
            )
            for ((sheetIndex, body) in sheetParts) {
                put(
                    "xl/worksheets/sheet${sheetIndex + 1}.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    |<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                    |<sheetData>$body</sheetData>
                    |</worksheet>""".trimMargin()
                )
            }
        }
        return out.toByteArray()
    }

    private fun numberText(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

    private fun columnLetters(index: Int): String {
        var remaining = index + 1
        val letters = StringBuilder()
        while (remaining > 0) {
            val digit = (remaining - 1) % 26
            letters.insert(0, ('A' + digit))
            remaining = (remaining - 1) / 26
        }
        return letters.toString()
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
