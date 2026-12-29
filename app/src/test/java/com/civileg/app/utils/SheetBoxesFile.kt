package com.civileg.app.utils

import java.security.MessageDigest
import java.util.Locale

/**
 * The boxes file a scripted sheet writes beside its DXF: `x y w h text` per line, with the DXF's hash in the header.
 *
 * The device path writes the same lines from `SheetTextRecorder`, whose sink hands over x, y, w, h and the text in the
 * canvas's own pixels. The format here is that one, line for line, so one checker reads both and nobody has to know
 * which surface produced the file. The units differ and the file says so in its own header: the device file is in
 * canvas pixels, this one in the sheet's millimetres, and the overlap rule is a ratio, so it cancels.
 *
 * The hash is what makes the file an account of a particular drawing rather than a list that happens to sit next to
 * one: a boxes file whose hash is not the DXF's hash beside it is a file about some other sheet.
 */
object SheetBoxesFile {

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { String.format(Locale.US, "%02x", it) }

    /** The file's text for [exporter]'s placed strings, tied to the [dxf] those strings were written into. */
    fun of(exporter: DxfExporter, dxf: String, page: String): String {
        val body = StringBuilder()
        body.append("# the box the sheet drew each text in on ").append(page)
            .append(", x y w h text, in the sheet's millimetres.\n")
        body.append("# dxf-sha256 ").append(sha256(dxf)).append("\n")
        for (t in exporter.placedText()) {
            body.append(
                String.format(Locale.US, "%.1f %.1f %.1f %.1f %s", t.x0, t.y0, t.widthMm, t.heightMm,
                    t.text.replace("\n", " "))
            ).append("\n")
        }
        return body.toString()
    }
}
