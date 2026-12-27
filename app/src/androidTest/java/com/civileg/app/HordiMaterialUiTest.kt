// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale
class HordiMaterialUiTest {
 @get:Rule val rule=createAndroidComposeRule<MainActivity>()
 private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
 private fun ar(id:Int):String {val c=Configuration(ctx.resources.configuration);c.setLocale(Locale("ar"));return com.civileg.app.utils.BidiText.isolateReferences(ctx.createConfigurationContext(c).getString(id))}
 private fun reveal(m:SemanticsMatcher) {rule.onAllNodes(hasScrollAction())[0].performScrollToNode(m);rule.waitForIdle()}
 /** The bond field and the support field both read "غير محدد" in Arabic, so the selector is found by its label. */
 @Test fun actualMaterialSelectorChangesSurfaceClass() {
  rule.waitForIdle()
  if(rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
  rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
  reveal(hasText(ar(R.string.home_hordi_slab)));rule.onNodeWithText(ar(R.string.home_hordi_slab)).performClick()
  reveal(hasText(ar(R.string.hordi_bond_label)));rule.onNodeWithText(ar(R.string.hordi_bond_label)).assertIsDisplayed().performClick()
  rule.onNodeWithText(ar(R.string.hordi_bond_deformed)).performClick();rule.waitForIdle()
  rule.onNodeWithText(ar(R.string.hordi_bond_deformed)).assertIsDisplayed()
  val out=File(ctx.filesDir,"drawing-samples/hordi").apply{mkdirs()}
  val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
  File(out,"material-selector.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
  rule.onNodeWithText(ar(R.string.hordi_bond_deformed)).performClick();rule.onNodeWithText(ar(R.string.hordi_bond_plain)).performClick()
  rule.onNodeWithText(ar(R.string.hordi_bond_plain)).assertIsDisplayed()
  File(out,"selector-status.txt").writeText("Actual MainActivity Hordi selector: starts UNKNOWN, selects DEFORMED then PLAIN. No solved engineering, drawing, export or durable form restoration claimed.\n")
 }
}
