// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * One colour per bar mark, so the bar drawn on the sheet and the row for it in the schedule are the same bar.
 *
 * Ahmed asked for it on 22 Dec: "الرسومات يكون فيها التسليح بألوان مختلفه متناسقه مع رقم التسليح بالجدول".
 *
 * The office works in cyan and magenta, and the drawing keeps that: the marks that sit at the bottom of a section take
 * the cool half, the marks at the top take the warm half, and the first of each half is the office's own pair. The
 * colours are DXF ACI numbers, which is what the CAD file carries and what the printed sheet shows, so one number is
 * the colour on both surfaces rather than a screen colour and a paper colour that have to be kept in step by hand.
 *
 * The mark number still prints on the bar and in the row. Colour is a second channel, not the only one: a mono print,
 * a reader who cannot tell two blues apart, and a drawing photographed on a phone all still carry the number.
 */
object BarMarkColours {

    /** Cool half, for the marks at the bottom of a section: the office's cyan first, then its blues. */
    val BOTTOM: List<Int> = listOf(4, 140, 141, 151, 152, 160, 161, 5)

    /** Warm half, for the marks at the top: the office's magenta first, then reds, oranges and yellows. */
    val TOP: List<Int> = listOf(6, 10, 20, 30, 40, 50, 60, 1)

    /**
     * One colour per mark, in the order the sheet lists them: cool for the bottom marks, warm for the top.
     *
     * The order comes from the sheet rather than from hashing the mark, because two marks on one sheet have to be two
     * colours and a hash cannot promise that. A mark listed twice keeps the colour it was given the first time and does
     * not use a second slot; a blank entry is not a mark and gets nothing.
     *
     * When a half runs out the palette repeats from its start. That is the honest answer rather than a ninth invented
     * colour: the number on the bar is what carries identity, and a repeat says so instead of pretending to a
     * distinction the reader cannot see.
     */
    fun assign(marks: List<String>, topMarks: Set<String> = emptySet()): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        var cool = 0
        var warm = 0
        for (raw in marks) {
            val mark = raw.trim()
            if (mark.isEmpty() || out.containsKey(mark)) continue
            out[mark] = if (mark in topMarks) TOP[warm++ % TOP.size] else BOTTOM[cool++ % BOTTOM.size]
        }
        return out
    }
}
