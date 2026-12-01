# android.graphics exporters audit (inventory only, no code changed)

Source: grep over commit e53d0650, `app/src/main/java/com/civileg/app`. Line counts are file sizes, not estimates of effort.
56 files import `android.graphics.*`. They fall into four groups with different iOS paths.

## A. On-screen drawings (Compose Canvas + `nativeCanvas` text/Paint) ~19.6k lines in drawings/ + 0.7k charts/
Compose `DrawScope` calls (lines, paths, rects) are already multiplatform. The blocker is `drawContext.canvas.nativeCanvas` (Android `Canvas`) with `android.graphics.Paint` for text, dashes and alignment: 24 files import `nativeCanvas`.
- Largest: ProfessionalStairDrawing 1703, DrawingUtils 1640, ProfessionalBeamDrawing 1589, ProfessionalColumnDrawing 941, ProfessionalSteelDrawing 940, ProfessionalTankDrawing 887, RetainingWall 798, ShearWall 541, MomentShearForceDiagram 449, Warehouse 384, PostTensioned 327.
- Screens with embedded Paint drawing: FrameDrawingCanvas 1537, StairScreen 1132, SeismicScreen, WindLoadScreen, ConcreteMixScreen, InteractiveColumnSection, charts/ (InteractionDiagramChart, DailyTrendChart, SeismicResponseChart).
- Replacement: Compose `TextMeasurer` + `DrawScope.drawText`, `PathEffect.dashPathEffect`, `Path`. Needs one shared helper in `DrawingUtils` (text with align/rotation/bold/mono) so each drawing file changes only its text calls. Typeface.MONOSPACE/BOLD/create become Compose `FontFamily`/`FontWeight` (IBM Plex via CMP resources).
- Verifiable on JVM with desktop target and screenshot comparison. No Mac needed for correctness of most of this.

## B. PDF generation ~ 4.9k lines
- iText (JVM only): ProfessionalEnglishPdfReporter 1075, PdfGenerator 862, FrameAnalysisPdfExporter 747, SteelWarehouseProPdfExporter 325, ArabicFontProvider 290, ArabicShaper 376, PdfTextSegmenter 198, PdfRenderer 43.
- `android.graphics.pdf.PdfDocument`: PdfGenerator, ExportManager, PdfExportHelper, WaterLevelScreen. (Second PDF engine, separate from iText.)
- `PdfDrawingGenerator` 3853 lines (552 Paint/Canvas/Path/DashPathEffect refs): draws the drawings into PDF pages. Largest single file in this audit.
- Replacement: common `PdfBackend` interface (page, text with font+align, line, rect, path, image). Android actual: existing iText / PdfDocument. iOS actual: CoreGraphics (`UIGraphicsPDFRenderer`) via Kotlin/Native. Arabic shaping is done manually here (ArabicShaper), iOS CoreText shapes natively, so shaping must be switched off on iOS or output double-shaped.
- iOS actual is Mac-gated.

## C. Bitmap capture of drawings ~ 24 ViewModels + utils
`Bitmap` appears in 24 ViewModels (Beam, Column, Footing, Slab, Stair, ...) to hold drawing snapshots for export, plus ComposeDrawingCaptureUtil 168, QualityEngineerViewModel 1421 (BitmapFactory.decodeFile/createBitmap), QualityEngineerScreen 3607 (Bitmap/BitmapFactory, photo attachments).
- Replacement: `ImageBitmap` in common; capture via `GraphicsLayer.toImageBitmap()` (Compose MP). Camera/photo picking for QualityEngineer needs platform code (iOS PHPicker).
- Cleanest fix: ViewModels stop holding Bitmaps and export takes a draw lambda. Touches 24 files.

## D. Android-only UI pieces
SplashActivity, SplashOverlayLayout, SplashLoadingBar (BlurMaskFilter, LinearGradient) ~740 lines: rewrite as a Compose splash on iOS (launch screen storyboard is separate). SteelDesignScreen 3294 lines (Bitmap, Canvas, Paint, plus a PieChart). ArabicFontProvider (Typeface). Spirit level (sensors).

## Size summary
- Group A: ~20k lines, text-call substitution mostly mechanical, verifiable on JVM desktop.
- Group B: ~4.9k lines iText/PdfDocument + 3.9k PdfDrawingGenerator, needs interface design now and iOS actual on a Mac later.
- Group C: 24 ViewModels + 3 utils, mechanical once capture API is chosen.
- Group D: ~5k lines, partly rewrite.
Real blocker ranking: B (PdfDrawingGenerator + iText) > A (text helper, then mechanical) > C > D. Nothing here changes without a Mac for final iOS verification.
