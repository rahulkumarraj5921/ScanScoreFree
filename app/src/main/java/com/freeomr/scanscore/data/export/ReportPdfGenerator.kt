package com.freeomr.scanscore.data.export

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.omr.GradingEngine
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReportTitleType(val title: String) {
    REPORT_CARD("Report Card"),
    PROGRESS_CARD("Progress Card"),
    MARKSHEET("Marksheet")
}

enum class ReportTemplateStyle(val label: String) {
    CLASSIC_EMERALD("Classic Emerald"),
    MINIMAL_ACADEMIC("Minimal Academic"),
    COMPACT_COMPETITIVE("Competitive Breakdown")
}

data class ReportOptions(
    val documentTitle: ReportTitleType = ReportTitleType.REPORT_CARD,
    val templateStyle: ReportTemplateStyle = ReportTemplateStyle.CLASSIC_EMERALD,
    val includeOrgBranding: Boolean = true,
    val includeSubjectMastery: Boolean = true,
    val includeTopicBreakdown: Boolean = true,
    val showLetterGrades: Boolean = true
)

object ReportPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MAX_BULK_STUDENT_PAGES = 250

    fun generateStudentReportPdf(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        workspace: WorkspaceEntity?,
        options: ReportOptions,
        singleScan: ScanResultEntity? = null
    ): File {
        val ranked = scans
            .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
            .sortedByDescending { it.totalScore }

        val targetScans = if (singleScan != null) listOf(singleScan) else ranked.take(MAX_BULK_STUDENT_PAGES)
        val doc = PdfDocument()

        val logoPath = workspace?.logoPath
        val logoBmp = if (options.includeOrgBranding && !logoPath.isNullOrBlank()) {
            val logoFile = File(logoPath)
            if (logoFile.exists()) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeFile(logoFile.absolutePath, opts)
                        ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                }.getOrNull()
            } else null
        } else null

        try {
            targetScans.forEachIndexed { idx, scan ->
                val rank = ranked.indexOfFirst { it.id == scan.id }.let { if (it >= 0) it + 1 else idx + 1 }
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, idx + 1).create())
                drawStudentPage(page.canvas, exam, scan, rank, ranked.size, workspace, logoBmp, options)
                doc.finishPage(page)
            }

            if (targetScans.isEmpty()) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f; color = Color.DKGRAY }
                page.canvas.drawText("No scanned sheets available yet for ${exam.title}", 40f, 100f, p)
                doc.finishPage(page)
            }

            val dir = File(context.filesDir, "exports").apply { mkdirs() }
            val suffix = if (singleScan != null) "Roll_${singleScan.rollNumber}" else "All_Students"
            val outFile = File(dir, "${options.documentTitle.name}_${suffix}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return outFile
        } finally {
            runCatching { logoBmp?.recycle() }
            runCatching { doc.close() }
        }
    }

    fun generateClassSummaryPdf(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        analysis: ClassAnalysisSummary,
        workspace: WorkspaceEntity?,
        options: ReportOptions
    ): File {
        val doc = PdfDocument()
        try {
            val ranked = scans
                .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
                .sortedByDescending { it.totalScore }

            val accent = if (options.templateStyle == ReportTemplateStyle.MINIMAL_ACADEMIC) {
                Color.rgb(30, 41, 59)
            } else {
                Color.rgb(21, 71, 56)
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            var canvas = page.canvas

            val headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 238, 228); textSize = 10.5f }
            val secTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent; textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 10f }
            val boldBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK; textSize = 10f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            // Top Banner
            canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 88f, headerFill)
            val orgName = if (options.includeOrgBranding && workspace?.isOrganisation == true) workspace.name else "ScanScore Free"
            canvas.drawText(orgName, 36f, 34f, titleP)
            canvas.drawText("${exam.title} • ${exam.subject} • Class Summary Report", 36f, 56f, subP)
            val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
            canvas.drawText("Generated: $dateStr", 36f, 74f, subP)

            // Metrics Strip
            var y = 112f
            canvas.drawText("Class Overview (${analysis.totalGraded} Graded)", 36f, y, secTitle)
            y += 14f
            val boxStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.LTGRAY; style = Paint.Style.STROKE; strokeWidth = 1f
            }
            val stats = listOf(
                "Average" to "${GradingEngine.formatScore(analysis.averageScore)} (${GradingEngine.formatScore(analysis.averagePercent)}%)",
                "Median" to GradingEngine.formatScore(analysis.medianScore),
                "Highest" to GradingEngine.formatScore(analysis.highestScore),
                "Pass Rate" to "${GradingEngine.formatScore(analysis.passRatePercent)}%"
            )
            val cardW = (PAGE_W - 72f - 24f) / 4f
            stats.forEachIndexed { idx, (lbl, valStr) ->
                val left = 36f + idx * (cardW + 8f)
                canvas.drawRoundRect(RectF(left, y, left + cardW, y + 48f), 6f, 6f, boxStroke)
                canvas.drawText(lbl, left + 8f, y + 16f, bodyP)
                canvas.drawText(valStr, left + 8f, y + 36f, boldBody)
            }
            y += 72f

            // Student Rank Table
            canvas.drawText("Student Merit List", 36f, y, secTitle)
            y += 14f

            fun drawTableHeader(c: Canvas, topY: Float): Float {
                val rowFill = Paint().apply { color = Color.rgb(235, 243, 238) }
                c.drawRect(36f, topY, PAGE_W - 36f, topY + 22f, rowFill)
                c.drawText("Rank", 44f, topY + 15f, boldBody)
                c.drawText("Roll No", 90f, topY + 15f, boldBody)
                c.drawText("Student Name", 170f, topY + 15f, boldBody)
                c.drawText("Set", 345f, topY + 15f, boldBody)
                c.drawText("Score", 385f, topY + 15f, boldBody)
                c.drawText("%", 460f, topY + 15f, boldBody)
                if (options.showLetterGrades) {
                    c.drawText("Grade", 510f, topY + 15f, boldBody)
                }
                return topY + 26f
            }

            y = drawTableHeader(canvas, y)
            val lineP = Paint().apply { color = Color.rgb(230, 230, 230); strokeWidth = 0.8f }

            ranked.forEachIndexed { idx, scan ->
                if (y > PAGE_H - 56f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                    canvas = page.canvas
                    y = drawTableHeader(canvas, 40f)
                }
                canvas.drawText("#${idx + 1}", 44f, y + 13f, boldBody)
                canvas.drawText(scan.rollNumber, 90f, y + 13f, bodyP)
                canvas.drawText(scan.studentNameSnapshot.take(26), 170f, y + 13f, bodyP)
                canvas.drawText(scan.detectedSetCode, 348f, y + 13f, bodyP)
                canvas.drawText(
                    "${GradingEngine.formatScore(scan.totalScore)}/${GradingEngine.formatScore(scan.maxScore)}",
                    385f, y + 13f, boldBody
                )
                canvas.drawText("${GradingEngine.formatScore(scan.percentage)}%", 460f, y + 13f, bodyP)
                if (options.showLetterGrades) {
                    canvas.drawText(scan.letterGrade, 515f, y + 13f, boldBody)
                }
                canvas.drawLine(36f, y + 18f, PAGE_W - 36f, y + 18f, lineP)
                y += 22f
            }

            doc.finishPage(page)

            val dir = File(context.filesDir, "exports").apply { mkdirs() }
            val outFile = File(dir, "Class_Summary_${exam.id}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return outFile
        } finally {
            runCatching { doc.close() }
        }
    }

    private fun drawStudentPage(
        canvas: android.graphics.Canvas,
        exam: ExamConfig,
        scan: ScanResultEntity,
        rank: Int,
        totalStudents: Int,
        workspace: WorkspaceEntity?,
        cachedLogoBmp: android.graphics.Bitmap?,
        options: ReportOptions
    ) {
        val accent = when (options.templateStyle) {
            ReportTemplateStyle.CLASSIC_EMERALD -> Color.rgb(21, 71, 56)
            ReportTemplateStyle.MINIMAL_ACADEMIC -> Color.rgb(30, 41, 59)
            ReportTemplateStyle.COMPACT_COMPETITIVE -> Color.rgb(15, 92, 69)
        }
        val fillAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        val softBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(242, 247, 244) }
        val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(205, 220, 212); style = Paint.Style.STROKE; strokeWidth = 1f
        }
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(225, 240, 232); textSize = 10.5f }
        val headingP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent; textSize = 12.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 10f }
        val boldP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 10.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Top Header
        canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 96f, fillAccent)
        var textStartX = 36f
        if (options.includeOrgBranding && cachedLogoBmp != null && !cachedLogoBmp.isRecycled) {
            runCatching {
                canvas.drawBitmap(cachedLogoBmp, null, RectF(32f, 20f, 84f, 72f), null)
                textStartX = 96f
            }
        }
        val brandName = if (options.includeOrgBranding && workspace?.isOrganisation == true) {
            workspace.name
        } else "ScanScore Free"
        canvas.drawText(brandName, textStartX, 38f, titleP)
        canvas.drawText("${options.documentTitle.title} • ${exam.title} (${exam.subject})", textStartX, 60f, subWhite)
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(scan.scannedAt))
        canvas.drawText("Exam Date: $dateStr", textStartX, 78f, subWhite)

        // Student Card
        var y = 114f
        canvas.drawRoundRect(RectF(36f, y, PAGE_W - 36f, y + 76f), 8f, 8f, softBg)
        canvas.drawRoundRect(RectF(36f, y, PAGE_W - 36f, y + 76f), 8f, 8f, strokeP)

        canvas.drawText("Student: ${scan.studentNameSnapshot}", 50f, y + 24f, boldP)
        canvas.drawText("Roll No: ${scan.rollNumber}   •   Set: ${scan.detectedSetCode}", 50f, y + 44f, labelP)
        canvas.drawText("Rank: #$rank of $totalStudents", 50f, y + 62f, headingP)

        val bigScoreP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent; textSize = 22f; textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            "${GradingEngine.formatScore(scan.totalScore)} / ${GradingEngine.formatScore(scan.maxScore)}",
            PAGE_W - 50f, y + 34f, bigScoreP
        )
        val pctAlign = Paint(boldP).apply { textAlign = Paint.Align.RIGHT }
        val gradeSuffix = if (options.showLetterGrades) " • Grade ${scan.letterGrade}" else ""
        canvas.drawText("${GradingEngine.formatScore(scan.percentage)}%$gradeSuffix", PAGE_W - 50f, y + 58f, pctAlign)

        y += 96f

        // 3 Summary Boxes (Correct, Wrong, Skipped)
        val boxW = (PAGE_W - 72f - 20f) / 3f
        val summaryItems = listOf(
            Triple("Correct", scan.correctCount.toString(), Color.rgb(26, 158, 90)),
            Triple("Wrong", scan.wrongCount.toString(), Color.rgb(217, 56, 58)),
            Triple("Skipped", scan.skippedCount.toString(), Color.rgb(100, 116, 139))
        )
        summaryItems.forEachIndexed { idx, (lbl, countStr, clr) ->
            val bx = 36f + idx * (boxW + 10f)
            canvas.drawRoundRect(RectF(bx, y, bx + boxW, y + 52f), 8f, 8f, strokeP)
            val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = clr; textSize = 17f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val lblP = Paint(labelP).apply { textAlign = Paint.Align.CENTER }
            canvas.drawText(countStr, bx + boxW * 0.5f, y + 25f, valP)
            canvas.drawText(lbl, bx + boxW * 0.5f, y + 42f, lblP)
        }
        y += 72f

        // Section / Subject Mastery
        val sections = JsonCodec.fromSectionScoresJson(scan.sectionScoresJson)
        if (options.includeSubjectMastery && sections.isNotEmpty()) {
            canvas.drawText("Subjects / Sections Mastery", 36f, y, headingP)
            y += 14f
            for (sec in sections.take(6)) {
                val pct = if (sec.maxScore > 0) (sec.score / sec.maxScore).toFloat().coerceIn(0f, 1f) else 0f
                canvas.drawText(
                    "${sec.sectionName}: ${GradingEngine.formatScore(sec.score)} / ${GradingEngine.formatScore(sec.maxScore)} (✓${sec.correct} ✕${sec.wrong})",
                    36f, y + 12f, labelP
                )
                val barTop = y + 18f
                canvas.drawRoundRect(RectF(36f, barTop, PAGE_W - 36f, barTop + 8f), 4f, 4f, softBg)
                canvas.drawRoundRect(
                    RectF(36f, barTop, 36f + (PAGE_W - 72f) * pct, barTop + 8f),
                    4f, 4f, fillAccent
                )
                y += 34f
            }
            y += 6f
        }

        // Topic Breakdown
        val topics = JsonCodec.fromTopicScoresJson(scan.topicScoresJson)
        if (options.includeTopicBreakdown && topics.isNotEmpty() && y < PAGE_H - 120f) {
            canvas.drawText("Topics Breakdown", 36f, y, headingP)
            y += 14f
            for (t in topics.take(8)) {
                if (y > PAGE_H - 50f) break
                canvas.drawText(
                    "• ${t.topic}: ${t.correct}/${t.totalQuestions} (${GradingEngine.formatScore(t.accuracyPercent)}%)",
                    42f, y + 12f, labelP
                )
                y += 18f
            }
        }

        val footerP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY; textSize = 8.5f; textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Generated offline by ScanScore Free", PAGE_W * 0.5f, PAGE_H - 22f, footerP)
    }
}
