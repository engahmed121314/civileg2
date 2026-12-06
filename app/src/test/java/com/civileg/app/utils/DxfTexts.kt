package com.civileg.app.utils

/**
 * One TEXT entity of a rendered DXF: the string a reader sees, the layer it is on, and the point it was placed at.
 *
 * A drawing is checked by reading its text entities, not by searching the file as one string. A rendered sheet is
 * mostly numbers in the coordinate stream, so `dxf.contains("1000")` is true of a sheet whose column chain was never
 * drawn, and true of a callout that lost its bar mark. Reading the entities lets a test name the value and the line or
 * table row it has to sit on.
 */
internal data class DxfText(val value: String, val layer: String, val x: Double, val y: Double)

/** Every TEXT entity of a rendered DXF, in the order the exporter wrote them. */
internal fun dxfTexts(dxf: String): List<DxfText> {
    val lines = dxf.split('\n')
    val out = ArrayList<DxfText>()
    var type = ""
    var value: String? = null
    var layer = ""
    var x = 0.0
    var y = 0.0
    fun flush() {
        val v = value
        if (type == "TEXT" && v != null) out += DxfText(v, layer, x, y)
        value = null
        layer = ""
        x = 0.0
        y = 0.0
    }
    // DXF is a stream of code/value pairs, one per line each: code "0" opens an entity, "1" is a text value,
    // "8" its layer, "10"/"20" the point it is drawn at.
    var i = 0
    while (i + 1 < lines.size) {
        val code = lines[i].trim()
        val raw = lines[i + 1]
        when (code) {
            "0" -> { flush(); type = raw.trim() }
            "1" -> value = raw
            "8" -> layer = raw.trim()
            "10" -> x = raw.trim().toDoubleOrNull() ?: 0.0
            "20" -> y = raw.trim().toDoubleOrNull() ?: 0.0
        }
        i += 2
    }
    flush()
    return out
}

/** True when [value] is printed somewhere as its own text. */
internal fun List<DxfText>.printed(value: String): Boolean = any { it.value == value }

/**
 * True when [value] and [other] are printed on the same row: the same y, so they belong to one dimension line or one
 * table row. This is what binds a number to the thing it describes; without it a test only knows the number is
 * somewhere on the sheet.
 */
internal fun List<DxfText>.sameRow(value: String, other: String): Boolean =
    filter { it.value == value }.any { a -> any { b -> b.value == other && b.y == a.y } }

/**
 * True when [value] and [other] are printed in the same column: the same x, so they belong to one vertical
 * dimension chain. The vertical twin of [sameRow], and the reason both exist is the same: a number has to be
 * bound to the chain it dimensions, not merely be somewhere on the sheet.
 */
internal fun List<DxfText>.sameColumn(value: String, other: String): Boolean =
    filter { it.value == value }.any { a -> any { b -> b.value == other && b.x == a.x } }

/**
 * True when some printed text contains [fragment]. For a value that the sheet prints inside a longer line - a note it
 * wraps to the sheet width, a label that goes on to name the layer - this is the strongest honest binding: it proves
 * the number is in a text entity, which a search of the whole file cannot tell apart from a coordinate.
 */
internal fun List<DxfText>.printedContaining(fragment: String): Boolean = any { it.value.contains(fragment) }
