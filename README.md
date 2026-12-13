# ScanScore Free — Offline Android OMR Scanner

An open, **100% free & offline** Android Studio (Kotlin + Jetpack Compose + Material 3) OMR answer sheet scanner, adaptive A4 OMR PDF generator, exam grader, analytics dashboard, and Report Studio — with **all paywalls, subscriptions, and credit limits completely removed**.

**Developer:** Rahul Kumar Raj (`rahulkumarrajak592@gmail.com`)  
**Version:** `1.4.0`

## All Features Unlocked (Zero Subscriptions, Zero Ads)
- **Adaptive Space-Compressing A4 OMR Sheet PDF Generator** (`OmrPdfGenerator`):
  - Automatically adapts header, student info/roll grid, and bubble row density across **50, 100, 150, and 200 objective questions** (`A–D` or `A–E`) on a single A4 page
  - Royal Blue & black high-contrast registration frame, L-brackets, timing rails, corner anchor squares, orientation finder dot, shaded student/roll boxes, light-slate printed option letters, and candidate/invigilator signatures
  - Supports **Hindi & English coaching names** with circular white-label coaching logo and customizable sheet accent color (`Royal Blue`, `Emerald`, `Crimson`, `Slate`)
- **High-Accuracy On-Device Computer Vision OMR Scanner** (`CameraX` + `OmrVisionEngine`):
  - Annulus-weighted (`0.42–0.68r`) bubble fill scorer so bold printed option letters (`A–E`, especially `B`/`D`) on blank sheets never cause false marks, while keeping strict multi-mark detection (`MULTI` / wrong) for partial double-marks and all-filled rows
  - 2-pass 4-corner fiducial detection + 8-DOF projective perspective straightening + automatic 180° rotation correction
  - Auto-capture continuous batch scanning + Manual shutter + Gallery image import
  - Automatic Roll Number (`2–8` digits) and Paper Set (`A–J`) detection + tap-to-correct bubble verification
- **Competitive Grading, Analytics & Report Studio**:
  - Fractional negative marking (`1/4`, `1/3`, `1/2`), Option E = Unattempted rule, multi-section (`NEET`/`JEE`) marking, and defective question cancellation
  - Student Rank List, Class Avg/Median/Highest/Lowest, Exam Attendance, Topic Mastery & Item Diagnostics
  - Student/Class/Batch Report Studio PDFs, CSV Export, WhatsApp Scorecard Sharing & JSON Backup/Restore

## Download APK or Build in Android Studio
- Pre-built signed Release APKs are published on the [GitHub Releases](https://github.com/rahulkumarraj5921/ScanScoreFree/releases) page.
- Or open `ScanScoreFree` in **Android Studio** (JDK 17, `compileSdk 35`, `minSdk 24`) and run:
  ```bash
  ./gradlew testDebugUnitTest assembleDebug
  ```
