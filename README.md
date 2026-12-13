# ScanScore Free — Offline Android OMR Scanner

An open, **100% free & offline** Android Studio (Kotlin + Jetpack Compose + Material 3) OMR answer sheet scanner, adaptive A4 OMR PDF generator, exam grader, analytics dashboard, and Report Studio — with **all paywalls, subscriptions, and credit limits completely removed**.

**Developer:** Rahul Kumar Raj (`rahulkumarrajak592@gmail.com`)  
**Version:** `1.8.0`

## All Features Unlocked (Zero Subscriptions, Zero Ads)
- **Adaptive High-Contrast A4 OMR Sheet PDF Generator** (`OmrPdfGenerator`):
  - **2-per-A4 Cut-Slip Layout (`<= 50` Q)**: Prints **2 independent Half-A4 (`595×421 pt`) student OMR slips** on 1 A4 sheet separated by a dark dashed center scissor cut line (`COPY 1/2` top + `COPY 2/2` bottom), with wide white quiet zones around all 4 corner fiducial squares, Logo, Roll/Set bubbles, 3 crisp question columns (`1–17 | 18–34 | 35–50`), and Examiner/Student signatures
  - **Full A4 Density Compression (`100 / 150 / 200` Q)**: Automatically adapts spacing across **100, 150, and 200 objective questions** (`A–D` or `A–E`) on a single A4 page
  - Bold darker borders, crisp dark bubble outlines, thicker black registration rails & corner anchors, shaded student/roll boxes, and soft neutral-gray option letters (`A–E`/`0–9`) for maximum ink/pencil scan contrast
  - Supports **Hindi & English coaching names** with circular white-label coaching logo and customizable sheet accent color (`Royal Blue`, `Emerald`, `Crimson`, `Slate`)
- **Sub-Pixel Ring-Calibrated On-Device OMR Scanner** (`CameraX` + `OmrVisionEngine`):
  - **Sub-Pixel Printed-Ring Calibrator (`calibrateSlotGroupOffset`)**: Automatically snaps each column (top & bottom halves) onto the physical printed circle borders within `< 1 px`, eliminating lens curvature, paper bow, and margin drift across 50Q cut-half and 100–200Q full sheets
  - Fast CameraX tap-to-focus & center auto-focus (`FocusMeteringAction`), `detectCornersOnly`, multi-pass thin-border erosion corner recovery, orthogonality/diagonal validation, and post-homography verification
  - Clear Gallery & Camera error popup with checklist when a photo is blurry, cropped, or mismatches the exam layout
  - **Preview-first Scan Popup** on both Camera & Gallery scans (`Not saved` status, Score breakdown, `Preview`, `Next (Save & Next)`, and `Discard`), plus optional **Batch Mode** and `Auto | Manual` toggle
- **10,000+ Student Scale, Analytics & Report Studio**:
  - SQLite WAL mode, SQL `COUNT(*)` reactive queries, chunked `@Transaction` bulk regrading/restore, memory-bounded streaming class/item diagnostics (`Dispatchers.Default`), streaming CSV export, and OOM-safe bitmap decoding
  - Competitive grading (`1/4`, `1/3`, `1/2`), Option E = Unattempted rule, NEET/JEE multi-section marking, defective question cancellation, Student/Class/Batch Report Studio PDFs, and JSON Backup/Restore

## Download APK or Build in Android Studio
- Pre-built signed Release APKs are published on the [GitHub Releases](https://github.com/rahulkumarraj5921/ScanScoreFree/releases) page.
- Or open `ScanScoreFree` in **Android Studio** (JDK 17, `compileSdk 35`, `minSdk 24`) and run:
  ```bash
  ./gradlew testDebugUnitTest assembleDebug
  ```
