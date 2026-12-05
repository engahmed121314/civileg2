package com.civileg.app
import android.content.res.Configuration
import android.graphics.Bitmap
import org.junit.Assert.assertTrue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale
class BeamValidationUiTest {
 @get:Rule val rule=createAndroidComposeRule<MainActivity>()
 /** The PDF viewer monitor. It is installed before the export click and has to stay installed until the last step has
  *  read the compose tree: the report is written before the open intent is fired, so a monitor removed the moment the
  *  file appears can be gone before the intent arrives. The viewer then opens, the app is backgrounded, and the next read
  *  of the tree finds no hierarchy (run 47471682019: the PDF assertions passed, then :126 threw "No compose hierarchies
  *  found in the app"). Removed after every outcome, so it never leaks into the next test in the same instrumentation. */
 private var viewer:android.app.Instrumentation.ActivityMonitor?=null
 @org.junit.After fun dropViewerMonitor() {
  viewer?.let {InstrumentationRegistry.getInstrumentation().removeMonitor(it)}
  viewer=null
 }
 private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
 private fun ar(id:Int):String {
  val c=Configuration(ctx.resources.configuration);c.setLocale(Locale("ar"))
  return ctx.createConfigurationContext(c).getString(id)
 }
 /** A Beam_Report_ PDF created after [before] that is fully written (ends with the PDF end marker). */
 private fun newBeamPdf(dir:File,before:Set<String>):File? =
  dir.listFiles().orEmpty()
   .filter {it.extension=="pdf" && it.name.startsWith("Beam_Report_") && it.name !in before && it.length()>1000}
   .sortedByDescending {it.lastModified()}
   .firstOrNull {runCatching {check(it.readBytes().takeLast(1024).toByteArray().toString(Charsets.ISO_8859_1).contains("%%EOF"))}.isSuccess}
 /** Wait through rule.waitUntil, not a plain sleep: the click handler awaits Compose frames (captureToAndroidBitmap), and under the
  *  Compose test rule those frames only advance while the test thread is inside the rule's idle/clock sync. A sleeping test thread
  *  starved it for the full wait (run c844a233: capture 60165 ms, then PDF written in ~70 ms). */
 private fun awaitNewBeamPdf(dir:File,before:Set<String>,ms:Long):File? {
  var f:File?=null
  runCatching {rule.waitUntil(ms) {f=newBeamPdf(dir,before);f!=null}}
  return f ?: newBeamPdf(dir,before)
 }
 private fun pdfText(f:File):String=com.itextpdf.kernel.pdf.PdfDocument(com.itextpdf.kernel.pdf.PdfReader(f.absolutePath)).use {d->
  (1..d.numberOfPages).joinToString("\n") {com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor.getTextFromPage(d.getPage(it))}
 }.replace(Regex("\\s+")," ")
 /** Evidence for a missing PDF: directory listing with sizes and file tails, button state, error text, app logcat. */
 private var pdfClicks=0
 private fun diag(dir:File,before:Set<String>):String {
  val sb=StringBuilder()
  sb.append("documents=").append(dir.absolutePath).append("\n")
  dir.listFiles().orEmpty().sortedBy {it.name}.forEach {f->
   val tail=if(f.extension=="pdf" && f.name.startsWith("Beam_Report_")) runCatching {String(f.readBytes().takeLast(60).toByteArray(),Charsets.ISO_8859_1).replace(Regex("[^\\x20-\\x7e]"),".")}.getOrDefault("?") else ""
   sb.append(f.name).append(" size=").append(f.length()).append(" new=").append(f.name !in before).append(" tail=").append(tail).append("\n")
  }
  sb.append("pdfClicks=").append(pdfClicks).append("\n")
  val docs=ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
  sb.append("getExternalFilesDir(DOCUMENTS)=").append(docs?.absolutePath).append(" same_as_listed=").append(docs?.absolutePath==dir.absolutePath).append("\n")
  sb.append("cacheDir=").append(ctx.cacheDir.absolutePath).append("\n")
  listOfNotNull(docs,ctx.cacheDir).forEach {d->
   sb.append("-- ls ").append(d.absolutePath).append("\n")
   d.listFiles().orEmpty().sortedBy {it.name}.forEach {f->sb.append("  ").append(f.name).append(" size=").append(f.length()).append("\n")}
  }
  val btn=rule.onAllNodesWithText(ar(R.string.pdf_report)).fetchSemanticsNodes()
  sb.append("pdf_report nodes=").append(btn.size).append(" disabled=").append(btn.map {it.config.contains(SemanticsProperties.Disabled)}).append("\n")
  val progress=runCatching {rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),useUnmergedTree=true).fetchSemanticsNodes().size}.getOrElse {-1}
  sb.append("loading_indicators(ProgressBarRangeInfo, unmerged)=").append(progress).append("\n")
  sb.append("beam_pdf_error shown=").append(rule.onAllNodesWithText(ar(R.string.beam_pdf_error)).fetchSemanticsNodes().isNotEmpty()).append("\n")
  fun sh(cmd:String)=runCatching {
   android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)).bufferedReader().readText()
  }.getOrElse {"unavailable: "+it}
  val pid=android.os.Process.myPid()
  sb.append("--- logcat app pid=").append(pid).append(" last 200, unfiltered ---\n").append(sh("logcat -d --pid="+pid+" -t 200")).append("\n")
  sb.append("--- logcat BeamExportDiag markers ---\n").append(sh("logcat -d -s BeamExportDiag:V")).append("\n")
  return sb.toString()
 }
 private fun reveal(m:SemanticsMatcher) {
  // The export ACTION_VIEW can transiently remove the compose hierarchy (viewer in front / recreate).
  // Press Back only when no scrollable hierarchy is present, then retry the scroll until it lands.
  rule.waitUntil(20000){
   if(runCatching{rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()}.getOrDefault(emptyList()).isEmpty()){
    runCatching{InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)}
    false
   }else runCatching{rule.onAllNodes(hasScrollAction())[0].performScrollToNode(m);true}.getOrDefault(false)
  }
  rule.waitForIdle()
 }
 /** BeamViewModel.exportToPdf writes the file on IO and only then posts openPdf + onComplete + isExporting=false to Main,
  *  and the PDF button is enabled only while isExporting is false. So an enabled PDF button proves the viewer intent has
  *  already been fired. Waiting on the finished file alone returned before that intent and the viewer then opened for real.
  *  The monitor lifetime is master's (installed for the whole test, removed in dropViewerMonitor); this wait is the part of
  *  572b2d4ba that master does not have. */
 private fun awaitExportSettled(ms:Long) {
  runCatching {rule.waitUntil(ms) {
   rule.onAllNodesWithText(ar(R.string.pdf_report)).fetchSemanticsNodes()
    .any {!it.config.contains(SemanticsProperties.Disabled)}
  }}
 }
 @Test fun invalidInputsAreRejectedAndEditsRemovePreviousResults() {
  rule.waitForIdle()
  val documents=ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)!!
  val beforeAll=documents.listFiles().orEmpty().filter {it.extension=="pdf"}.map{it.name}.toSet()
  if(rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty())
   rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
  rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
  reveal(hasText(ar(R.string.home_beam)));rule.onNodeWithText(ar(R.string.home_beam)).performClick()
  reveal(hasTestTag("field_width"));rule.onNodeWithTag("field_width").performTextReplacement("")
  reveal(hasText(ar(R.string.beam_design_now)));rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
  rule.waitForIdle()
  rule.onNodeWithTag("field_width").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
  rule.onNodeWithText(ar(R.string.beam_results_economy)).assertDoesNotExist()
  // Invalid input: the Design click clears the result (BeamScreen onClick -> clearResult), the PDF button lives
  // inside the result block, and BeamViewModel.exportToPdf returns when the result is null. No PDF can exist.
  rule.onNodeWithText(ar(R.string.pdf_report)).assertDoesNotExist()
  assertTrue("Invalid Beam input issued a PDF",documents.listFiles().orEmpty().none{it.extension=="pdf" && it.name.startsWith("Beam_Report_") && it.name !in beforeAll})
  rule.onNodeWithTag("field_width").performTextReplacement("٢٥٠")
  reveal(hasText(ar(R.string.beam_design_now)));rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
  rule.waitUntil(20000){
   runCatching {rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(ar(R.string.beam_results_economy)))}
   rule.onAllNodesWithText(ar(R.string.beam_results_economy)).fetchSemanticsNodes().isNotEmpty()
  }
  // Capture the actual calculated Beam page; this does not confer code acceptance.
  rule.activity.runOnUiThread {
   rule.activity.currentFocus?.let { view ->
    (rule.activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
     .hideSoftInputFromWindow(view.windowToken,0)
    view.clearFocus()
   }
  }
  reveal(hasText(ar(R.string.column_drawing_title)))
  val out=File(ctx.filesDir,"drawing-samples/beam").apply{mkdirs()}
  val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
  assertTrue("Actual Beam screenshot absent",bitmap!=null)
  File(out,"design-page.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
  // Selected-code acceptance is incomplete here. BeamViewModel.exportToPdf still writes the report, on an IO
  // coroutine, stamped as not fully checked; it must never read as compliant. Wait for the file instead of
  // asserting absence: waitForIdle does not wait for that coroutine, so absence was a race against it.
  val before=documents.listFiles().orEmpty().filter {it.extension=="pdf"}.map{it.name}.toSet()
  // The app opens the finished PDF in a viewer; swallow that intent so the app stays in front for the steps below.
  viewer=InstrumentationRegistry.getInstrumentation().addMonitor(
   android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply {addDataType("application/pdf")},null,true)
  reveal(hasText(ar(R.string.pdf_report)));pdfClicks++;rule.onNodeWithText(ar(R.string.pdf_report)).performClick()
  val pdf=awaitNewBeamPdf(documents,before,60_000)
  if(pdf!=null) awaitExportSettled(30_000)
  val issued=pdf ?: run {
   val d=diag(documents,before)
   runCatching {File(out,"pdf-status.txt").writeText("NO COMPLETED PDF within 60s\n"+d)}
   throw AssertionError("Incomplete-acceptance Beam issued no completed PDF within 60s\n"+d.take(2500)+"\n...\n"+d.takeLast(4000))
  }
  val text=pdfText(issued)
  assertTrue("Beam PDF has no not-fully-checked status banner",text.contains("NOT FULLY CHECKED")||text.contains("also not assessed"))
  assertTrue("Beam PDF claims compliance while acceptance is incomplete",!text.contains("Design Complies with Code"))
  File(out,"pdf-status.txt").writeText("Actual Beam PDF button invoked. PDF issued (${issued.name}) with a not-fully-checked status banner; no compliance claim. Not engineering acceptance.\n")
  // The last step reads the compose tree through the activity's window, so the activity has to be the resumed one when it
  // runs. Waiting on the activity names that precondition instead of failing later with a missing hierarchy.
  rule.waitUntil(20_000) {rule.activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)}
  reveal(hasTestTag("field_width"));rule.onNodeWithTag("field_width").performTextReplacement("300")
  rule.waitForIdle();rule.onNodeWithText(ar(R.string.beam_results_economy)).assertDoesNotExist()
  File(ctx.filesDir,"drawing-samples/beam").apply{mkdirs()}.resolve("validation.txt").writeText(
   "Actual MainActivity Beam route: blank width rejected with field error; no default result; Arabic width accepted; width edit removed solved result. Not engineering acceptance.\n")
 }
}
