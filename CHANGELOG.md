# Changelog

All notable changes to Civil Engineer Pro are documented here.
Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
Versioning: [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added

- Seismic page (ECP): a switch for the Red Sea coast south of Safaga within 40 km. ECP 201 8-4-2-1 item 4 puts a
  floor of 0.15 g under ag there, so the page raises it, says so beside the base shear it changes, and carries the
  raised value through the plotted spectrum, Sd(T1), the displacements and the sheet. The switch is the engineer's
  statement about the site and is off unless it is set; nothing infers the coast from a zone or a city.

### Fixed

- Seismic page: a result no longer stays on screen after any input that decides the base shear changes. Zone, soil,
  storey count, storey height, seismic weight, I, R, the code, the spectrum type and the Red Sea switch now clear the
  result card, the PDF's input snapshot and the DXF sheet together, so a card cannot describe a design the fields no
  longer hold.
- The seismic sheet and the drawing behind the PDF now print the zone, the spectrum column and the 8-4-2-1 item 4
  floor beside the numbers, taken from the result itself. Screen, PDF and DXF name one basis, and a floored ag can no
  longer print as if the zone's own table row had given it.

### Changed

- Bar schedules on the beam, slab, footing, strip footing, strap footing and waffle rib sheets now state a
  splice wherever a bar is longer than the 12 m stock, instead of drawing it whole and saying nothing.
  ECP and SBC compute the splice (SBC 304-CR-2018 25.5.2.1, Table 25.5.2.1 Class B, with the strength the lap
  was computed from printed on the row); ACI states that no splice is computed and leaves it to the detailer.
  On the waffle rib sheet the page carries one non-ECP code for SBC and ACI together, so a non-ECP rib bar is
  stated on its row and given no lap.
- **SBC slab cut lengths now include the Class B splice the sheet never printed, and both SBC and ACI slab
  cut lengths move. Compare a sheet issued before this change against a new one before reissuing a revision.**
  On an SBC slab the lap was already computed and added to the cut length and the sheet never said why; it is
  now printed on the row with its clause, and its length grows, because it is computed from f'c = 0.8 fcu
  instead of from the fcu entered on the page taken as f'c. Cut length and the schedule weight grow with it.
  On an ACI slab the SBC lap that used to be added under an ACI heading is no longer added, because no ACI
  splice length is computed here: the sheet states that the bar as drawn is longer than the stock and leaves
  the splice to the detailer, and the cut length and weight fall back to the bar as drawn. SBC bars over
  Dia 36 take no lap splice (SBC 304-CR-2018 25.5.1.1); ECP keeps its own 32 mm limit and its own lap,
  unchanged.
- The slab sheet takes the design code from the page instead of guessing it from the strength fields, so an
  ACI slab is no longer branched as SBC.

## [1.8.0] - 2026-11-18

Release APK: `CivilEngineerPro-1.8.0.apk` (versionCode 8, minSdk 26, targetSdk 36,
`free` flavor — no ads, no billing, no advertising identifier).

### Added

- Optional, non-blocking donation prompt after the third launch. Both
  **Donate** and **Not now** are final: the prompt never reappears on its own.
- Permanent **Settings → Support the app** entry that opens GitHub Sponsors.
- Defensive handling for devices without a browser: the app reports the problem
  with a toast and keeps running.
- Drawing package layer (`domain/drawing`): shared `DrawingScene` model,
  label placement, sheet composition, and Compose/PDF/DXF renderers, plus
  beam, column and slab package builders and a `BbsEngine`. Covered by 24
  unit tests. This layer is internal for now — no screen uses it yet, so the
  visible UI is unchanged.

### Changed

- Repository cleanup: 33 unreachable source/resource files deleted, 5 unused
  Gradle dependencies removed, `viewBinding`/`dataBinding` disabled.
- `versionCode` 7 → 8, `versionName` 1.7.0 → 1.8.0.
- CI: fixed an invalid `upload-artifact` path block that made every
  `android.yml` run fail at startup with no jobs. CI now runs guards, lint,
  unit tests and both debug builds; tag pushes no longer build releases. A
  JaCoCo coverage gap report is produced (`docs/COVERAGE_GAPS.md`).
- Delivery: signed release APK instead of debug APK. See `docs/RELEASES.md`.

### Removed

- Legacy Android `View` design screens and their layouts
  (`BeamDrawingView`, `ColumnDrawingView`, `SlabDrawingView`,
  `StairDrawingView`, `TankDrawingView`, `StaircaseView`, `DesignReportView`).
- `DesignHistoryAdapter` (RecyclerView) and `item_design_history.xml`.
- Unused utilities: `DrawingCaptureUtil`, `ValidationUtils`,
  `ResponsiveDesignManager`, `FoundationDesignComparator`, `TelegramConfig`,
  `ColumnInputValidator`.
- Unused Compose components: beam/column calculation-steps cards,
  `ColumnSectionCanvas`, `ConnectionDetailDrawing`, `MomentShearDiagramChart`,
  `InteractiveBeamSection`, `InteractiveTankSection`, `InteractiveFrameCanvas`.
- Unused Hilt modules `CalculationModule` and `DesignCodeModule` (no injection sites).
- Unused ViewModels `SoilBearingViewModel` and `SoilSettlementViewModel`.
- Unused layouts `dialog_add_project`, `item_home_card`, `nav_header`,
  `view_design_report`.
- Dependencies: Glide (+ KSP compiler), RecyclerView,
  `navigation-fragment-ktx`, `navigation-ui-ktx`.

### Not changed

- **No design-engine formula, clause or safety factor was modified.** All
  concrete, steel, seismic and frame-analysis engines, their tests and the
  exported PDF content use the same logic as 1.7.0. This release is packaging,
  cleanup and an optional donation prompt.
- One output detail did change: beam bar-bending schedules now derive the bar
  run from the beam's own `span` when it is set, instead of always falling back
  to the storey height. Previously the storey height was used even when the
  span was known, which could overstate main-bar lengths.

---

## [1.7.0] - 2026-10

Baseline public release: reinforced concrete, steel, seismic, frame analysis,
quantity surveying, drawings and PDF reports for ECP / ACI / SBC.

<!-- APK build vehicle for 9c245591d: this line exists only so the pull_request run carries android.yml, which an empty diff skips. Close the PR without merging. -->
