# iOS / KMP migration map (code-only; nothing here was built for iOS)

Counts are from `grep` over repo commit e53d0650 (app layer = `app/src/main/java/com/civileg/app`).

| Android coupling | Where (files) | KMP replacement | Notes |
|---|---|---|---|
| Hilt (`@HiltViewModel`, `@Inject`, `@Module`, `hiltViewModel()`) | 74 files: viewmodel/ 29, ui/compose/screens 28, domain/usecases 6, utils 3, di/AppModule 1, others | Koin (`koin-compose`, `koinViewModel()`) or a hand-written `AppContainer`. Constructors already take interfaces, so drop `@Inject` and register in one module. | `di/AppModule.kt` is the only provider list (DB + ~18 DAOs + repo). Keep Hilt on Android until all VMs moved. |
| Room (Android) | 30 files: db/ 24 (18 DAOs, entities, Migrations), di 1, entities 1, tests 4 | Room KMP 2.7+ (`room-runtime` KMP, KSP per target, `BundledSQLiteDriver`). | Needs `expect`/`actual` DB builder (Context on Android, file path on iOS). `Migrations.MIGRATION_6_7..13_14` are SQL and move as is. DAO `LiveData` returns must become `Flow`. Only verifiable with Room codegen on a Mac for iOS. |
| LiveData / `observeAsState` | 64 files: screens 29, viewmodel 28, db 5, billing 1, app 1 | `StateFlow` + `collectAsState()`. | Pattern proven in `shared/ui` (MasterBbs). Drop `Dispatchers.Main` hops. |
| `@Parcelize` entities | 12 in core (extraction agent), 15 in app | Remove `Parcelable`; navigation args become ids/serializable. | Extraction agent owns core ones. |
| MPAndroidChart | 2 files only: `ProjectSummaryScreen.kt`, `SteelDesignScreen.kt` (both `PieChart`) | Own `Canvas` pie composable in commonMain (`drawArc`). ~60 lines. | Small. Do after the pattern screens. |
| iText 8.0.5 (JVM-only) | 8 files, ~4.3k lines: ProfessionalEnglishPdfReporter 1075, PdfGenerator 862, FrameAnalysisPdfExporter 747, SteelWarehouseProPdfExporter 325, ArabicFontProvider 290, ArabicShaper 376, PdfTextSegmenter 198, PdfRenderer 43 | `interface PdfBackend` (draw text/line/rect/image, page size, font load) in common. Android actual keeps iText. iOS actual = CoreGraphics `UIGraphicsPDFRenderer` (Kotlin/Native). | Report layout code should target the interface, not iText types. Arabic shaping: iOS CoreText shapes natively, so `ArabicShaper` is Android-only. IBM Plex fonts must be bundled as CMP resources. Mac-gated. |
| `android.content.Context` | 45 imports | `expect class PlatformContext` or pass narrow interfaces (file dir, share sheet). | Mostly exporters, prefs, DB. |
| `android.graphics` (Bitmap, Canvas, Paint) | 56 files | Compose `Canvas` / `ImageBitmap`; drawing exporters behind the PDF/DXF interface. | Drawing code is the biggest hidden cost. Needs a separate audit. |
| Gson | 7 files | `kotlinx.serialization` | Stored JSON in `DesignEntity.results` must stay byte-compatible; test with fixtures. |
| DataStore / SharedPreferences | PreferencesManager, AdPreferences (+1 SharedPreferences import) | `androidx.datastore:datastore-preferences-core` (KMP) | |
| Toast / Intent / Uri / Environment | 7 / 9 / 4 / 4 | `expect fun` platform services (share, open file, toast as snackbar). | |
| Navigation | `navigation-compose`, used in 3+ screens, `MainActivity` | `org.jetbrains.androidx.navigation:navigation-compose` | |
| Billing / ads / Firebase / Play Integrity | `app/src/play/.../billing`, `ads/`, `support/DonationConfig` | Not ported at first. iOS ships without them (StoreKit later, needs Apple Developer). | |
| Android Views in Compose (`View`, `TextView`, `FrameLayout`, `AttributeSet`) | few (spirit level, custom views) | Rewrite as Compose Canvas / sensors via `expect`. | Spirit level needs CoreMotion on iOS. |
| Compose screens | 47 `*Screen*.kt` | Move to commonMain, replace `androidx.hilt`, `observeAsState`, `stringResource`/`R.` with CMP resources. | Material3 and foundation APIs are shared as is. |

## Migration recipe per screen (mechanical)
1. Move state to a `UiState` data class; ViewModel to KMP `ViewModel` with `StateFlow` and an interface for data (see `shared/ui/.../masterbbs`).
2. Map engine types to small UI row models in an Android adapter (keeps the engine module free of UI).
3. Screen split: stateful wrapper (collects VM) + stateless `*Content`.
4. Android: adapter class implements the interface over the existing DAO; Hilt VM stays until the shared one replaces it.
5. Replace Material icons-extended and `R.string` usages with CMP equivalents as they appear.

## Status
- Proven on JVM: `shared/ui` (MasterBbs VM + screen, 4 unit tests pass).
- Not proven: any iOS compile, Room KMP, PDF backend, charts. All iOS compile and run steps need a Mac with Xcode.
