package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The chapter-18 block sat at index 0 of the results list, ahead of the member cards that carry the section drawings,
 * so a reader scrolled a page of clause sentences before meeting a single concrete section. And its body printed
 * English reasons inside an Arabic card, because the domain's reason is English and the page showed it as it was.
 *
 * These assertions read the screen source: there is no renderer here, so what is pinned is the order and the
 * disclosure, not the pixels.
 */
class FrameCh18PlacementTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("cannot find the repository root from ${System.getProperty("user.dir")}")

    private val src: String =
        File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/FrameAnalysisScreen.kt").readText()

    @Test
    fun theChapter18BlockIsNoLongerTheFirstItem() {
        val list = src.substringAfter("LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp)) {")
        val firstItem = list.indexOf("item {")
        val ch18 = list.indexOf("item { Ch18Card(")
        assertTrue("the block must still be in the list", ch18 > 0)
        assertTrue("the first item must not be the chapter-18 block: $firstItem vs $ch18", firstItem != ch18)
        assertTrue("and it must sit after the member cards, not before them",
            ch18 > list.indexOf("items(concreteResults)"))
    }

    @Test
    fun theChapter18BodyIsBehindTheCollapsedControl() {
        val card = src.substringAfter("private fun Ch18Card(").substringBefore("\n@Composable")
        assertTrue("the card body must be inside the collapsed control", card.contains("AppCollapsedNotes("))
        assertTrue("and the control must carry a summary that names the members",
            card.contains("checkedNames.joinToString"))
    }

    @Test
    fun theArabicPageGetsTheArabicReason() {
        val card = src.substringAfter("private fun Ch18Card(").substringBefore("\n@Composable")
        assertTrue("the reason must be chosen by locale, with the English kept for the English UI and the PDF",
            card.contains("ch18.reasonAr.ifBlank { ch18.reason }"))
    }
}
