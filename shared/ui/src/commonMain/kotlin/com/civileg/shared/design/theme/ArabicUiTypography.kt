package com.civileg.shared.design.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import civileg_shared_ui.generated.resources.*
import org.jetbrains.compose.resources.Font
import com.civileg.shared.design.components.forEachCodePointIndexed
import com.civileg.shared.design.components.isArabicRunExtender
import com.civileg.shared.design.components.isArabicScript

/** Bundled, unchanged IBM Plex Sans Arabic (composeResources/font). License ships in assets/licenses. */
@Composable
fun rememberArabicUiFontFamily(): FontFamily {
    val regular = Font(Res.font.ibm_plex_sans_arabic_regular, FontWeight.Normal)
    val medium = Font(Res.font.ibm_plex_sans_arabic_medium, FontWeight.Medium)
    val semi = Font(Res.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold)
    val bold = Font(Res.font.ibm_plex_sans_arabic_bold, FontWeight.Bold)
    return remember(regular, medium, semi, bold) { FontFamily(regular, medium, semi, bold) }
}

private fun TextStyle.arabicUiStyle(family: FontFamily) = copy(
    fontFamily = family,
    fontWeight = fontWeight?.let { if (it.weight > 700) FontWeight.Bold else it },
    fontSynthesis = FontSynthesis.None,
    letterSpacing = 0.sp
)

/** English typography is returned unchanged, including explicit mathematical text styles. */
fun typographyForUiLanguage(base: Typography, language: String, arabicFamily: FontFamily): Typography {
    if (language.substringBefore('-').substringBefore('_').lowercase() != "ar") return base
    return base.copy(
        displayLarge = base.displayLarge.arabicUiStyle(arabicFamily),
        displayMedium = base.displayMedium.arabicUiStyle(arabicFamily),
        displaySmall = base.displaySmall.arabicUiStyle(arabicFamily),
        headlineLarge = base.headlineLarge.arabicUiStyle(arabicFamily),
        headlineMedium = base.headlineMedium.arabicUiStyle(arabicFamily),
        headlineSmall = base.headlineSmall.arabicUiStyle(arabicFamily),
        titleLarge = base.titleLarge.arabicUiStyle(arabicFamily),
        titleMedium = base.titleMedium.arabicUiStyle(arabicFamily),
        titleSmall = base.titleSmall.arabicUiStyle(arabicFamily),
        bodyLarge = base.bodyLarge.arabicUiStyle(arabicFamily),
        bodyMedium = base.bodyMedium.arabicUiStyle(arabicFamily),
        bodySmall = base.bodySmall.arabicUiStyle(arabicFamily),
        labelLarge = base.labelLarge.arabicUiStyle(arabicFamily),
        labelMedium = base.labelMedium.arabicUiStyle(arabicFamily),
        labelSmall = base.labelSmall.arabicUiStyle(arabicFamily)
    )
}

/**
 * Bind only Arabic runs, even in mixed or explicitly monospaced AppText.
 * Latin units, mathematical symbols and the original string/ordering are untouched.
 * The platform text engine performs joining and bidi, not manual glyph substitution.
 */
fun arabicUiText(text: String, family: FontFamily): AnnotatedString = buildAnnotatedString {
    append(text)
    var runStart = -1
    var runEnd = -1
    fun flush() {
        if (runStart >= 0) addStyle(SpanStyle(fontFamily = family, fontSynthesis = FontSynthesis.None, letterSpacing = 0.sp), runStart, runEnd)
        runStart = -1
    }
    text.forEachCodePointIndexed { i, cp, len ->
        if (isArabicScript(cp)) { if (runStart < 0) runStart = i; runEnd = i + len }
        else if (runStart >= 0 && isArabicRunExtender(cp)) runEnd = i + len
        else flush()
        true
    }
    flush()
}
