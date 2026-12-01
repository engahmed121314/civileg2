package com.civileg.shared.design.components

/** Strong direction of a code point, enough for the first-strong rule. Replaces java.lang.Character.getDirectionality. */
internal enum class StrongDir { Ltr, Rtl, Neutral }

internal fun isArabicScript(cp: Int): Boolean =
    cp in 0x0600..0x06FF || cp in 0x0750..0x077F || cp in 0x08A0..0x08FF ||
        cp in 0xFB50..0xFDFF || cp in 0xFE70..0xFEFF || cp in 0x1EE00..0x1EEFF

/** Arabic combining marks (Mn) and joiners that stay inside an Arabic run. */
internal fun isArabicRunExtender(cp: Int): Boolean =
    cp == 0x200C || cp == 0x200D || cp in 0x064B..0x065F || cp == 0x0670 || cp in 0x06D6..0x06DC ||
        cp in 0x06DF..0x06E4 || cp in 0x06E7..0x06E8 || cp in 0x06EA..0x06ED || cp in 0x08D3..0x08FF

internal fun strongDirOf(cp: Int): StrongDir = when {
    isArabicScript(cp) || cp in 0x0590..0x05FF -> StrongDir.Rtl
    cp in 0x41..0x5A || cp in 0x61..0x7A || cp in 0xC0..0x24F && cp != 0xD7 && cp != 0xF7 -> StrongDir.Ltr
    else -> StrongDir.Neutral
}

/** Iterates code points without java.lang.Character. */
internal inline fun String.forEachCodePointIndexed(action: (index: Int, cp: Int, len: Int) -> Boolean) {
    var i = 0
    while (i < length) {
        val hi = this[i]
        val cp: Int; val len: Int
        if (hi.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) {
            cp = 0x10000 + ((hi.code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00); len = 2
        } else { cp = hi.code; len = 1 }
        if (!action(i, cp, len)) return
        i += len
    }
}
