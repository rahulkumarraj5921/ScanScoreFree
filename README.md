# ScanScore Free — Offline Android OMR Scanner

An open, **100% free & offline** Android Studio (Kotlin + Jetpack Compose + Material 3) OMR answer sheet scanner, adaptive A4 OMR PDF generator, exam grader, analytics dashboard, and Report Studio — with **all paywalls, subscriptions, and credit limits completely removed**.

**Developer:** Rahul Kumar Raj (`rahulkumarrajak592@gmail.com`)  
**Version:** `1.5.0`

## All Features Unlocked (Zero Subscriptions, Zero Ads)
- **Adaptive Space-Compressing A4 OMR Sheet PDF Generator** (`OmrPdfGenerator`):
  - Automatically adapts header, student info/roll grid, and bubble row density across **50, 100, 150, and 200 objective questions** (`A–D` or `A–E`) in a crisp **4-column grid** (`50Q` compressed neatly onto the upper half with an Examiner Summary card + `Q. A B C D` headers and 5-row guides)
  - Royal Blue & black high-contrast registration frame, L-brackets, timing rails, corner anchor squares, orientation finder dot, shaded student/roll boxes, light-slate printed option letters, and candidate/invigilator signatures
  - Supports **Hindi & English coaching names** with circular white-label coaching logo and customizable sheet accent color (`Royal Blue`, `Emerald`, `Crimson`, `Slate`)
- **High-Accuracy, Fast On-Device OMR Scanner** (`CameraX` + `OmrVisionEngine`):
  - Fast corner-only CameraX preview locking (`detectCornersOnly`) + downscaled `1600px` capture/gallery pipeline + direct bilinear-warped bubble sampling (`sampleBubbleFill`)
  - **Preview-first Scan Popup** on both Camera & Gallery scans (`Not saved` status, Score breakdown, `Preview`, `Next (Save & Next)`, and `Discard`), plus optional **Batch Mode** and `Auto | Manual` toggle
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
