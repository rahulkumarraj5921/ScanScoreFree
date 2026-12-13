# ScanScore Free — Offline Android OMR Scanner

An open, **100% free & offline** Android Studio (Kotlin + Jetpack Compose + Material 3) OMR answer sheet scanner, printable A4 OMR PDF generator, exam grader, analytics dashboard, and Report Studio — inspired by ScanScore with **all paywalls, subscriptions, and credit limits completely removed**.

## All Features Unlocked (Zero Subscriptions, Zero Ads)
- **On-Device Computer Vision OMR Scanner** (`CameraX` + `OmrVisionEngine`):
  - Automatic 4-corner fiducial square detection & projective perspective straightening
  - Automatic 180° upside-down sheet detection & correction
  - Auto-capture continuous batch scanning + Manual shutter + Gallery image import
  - Reads **Roll Number bubble grid (2–8 digits)** and **Paper Set (A–J)** automatically
  - Live green/red/amber ring overlays & tap-to-correct bubble verification
- **Print-Ready A4 OMR Sheet PDF Generator** (`OmrPdfGenerator`):
  - Generates crisp A4 OMR answer sheets up to **200 questions** (`A–D` or `A–E`)
  - Includes timing rails, corner registration squares, orientation dot, candidate block, roll grid, and multi-set bubbles
- **Competitive Grading Engine** (`GradingEngine`):
  - Fractional negative marking (`1/4`, `1/3`, `1/2`, custom decimals)
  - Option E = Unattempted rule for 5-option competitive exams
  - Multi-section scoring (`NEET`, `JEE`, custom subject sections)
  - Defective question cancellation (`Give marks to all` or `Redistribute across active`)
- **Analytics, Class Management & Report Studio**:
  - Student Rank List, Class Average, Median, Highest, Lowest, Pass Rate
  - Attendance tracking (`Graded`, `Awaiting`, `Absent`)
  - **Topic Mastery & Item Analysis Diagnostics** (unlocked free!)
  - **White-Label Organisation Branding** (custom school/coaching name & logo on OMR sheets and PDF Report Cards — unlocked free!)
  - **Report Studio**: Student, Class & Batch PDFs (`Report Card`, `Progress Card`, `Marksheet`)
  - **CSV Export** & **WhatsApp Scorecard Sharing**
- **100% Offline MCQ Paper Studio & JSON Backup**:
  - Offline MCQ Question Bank + Multi-Set (`A–D`) Shuffled Question Paper PDF + Master Key PDF
  - Full JSON Backup & Restore

## Opening & Building in Android Studio
1. Open the `ScanScoreFree` folder in **Android Studio** (Ladybug / Meerkat or newer, JDK 17).
2. Let Gradle sync (`compileSdk 35`, `minSdk 24`).
3. Run unit tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. Build debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
