package com.freeomr.scanscore.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.TextPaint
import android.text.TextUtils
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.StudentRosterParser
import com.freeomr.scanscore.domain.omr.GradingEngine
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale
import kotlin.math.roundToInt

data class ReportOptions(
    val includeOrgBranding: Boolean = true,
    val classSortBy: String = "RANK"
)

private data class ReportPalette(
    val primary: Int,
    val dark: Int,
    val softTint: Int,
    val borderTint: Int,
    val subOnPrimary: Int
)

private data class KpiMetricSpec(
    val label: String,
    val value: String,
    val bgColor: Int,
    val borderColor: Int,
    val valueColor: Int
)

private data class ResponseCellStyle(
    val bgColor: Int,
    val borderColor: Int,
    val textColor: Int,
    val label: String
)

object ReportPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN_X = 32f
    private const val CONTENT_W = PAGE_W - MARGIN_X * 2f
    private const val MAX_BULK_STUDENT_PAGES = 250

    fun generateStudentReportPdf(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        workspace: WorkspaceEntity?,
        options: ReportOptions,
        singleScan: ScanResultEntity? = null,
        answerKeysBySet: Map<String, Map<Int, Int>> = emptyMap()
    ): File {
        val ranked = scans
            .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
            .sortedByDescending { it.totalScore }

        val targetScans = if (singleScan != null) listOf(singleScan) else ranked.take(MAX_BULK_STUDENT_PAGES)
        val doc = PdfDocument()
        val logoBmp = loadLogoBitmap(workspace, options.includeOrgBranding)
        val palette = DEFAULT_PALETTE

        try {
            var nextPageNo = 1
            targetScans.forEachIndexed { idx, scan ->
                val rank = ranked.indexOfFirst { it.id == scan.id }.let { if (it >= 0) it + 1 else idx + 1 }
                val keyForSet = answerKeysBySet[scan.detectedSetCode]
                    ?.takeIf { it.isNotEmpty() }
                    ?: answerKeysBySet["A"]
                    ?: emptyMap()
                nextPageNo = drawStudentPages(
                    doc = doc,
                    startPageNo = nextPageNo,
                    exam = exam,
                    scan = scan,
                    rank = rank,
                    totalStudents = ranked.size,
                    workspace = workspace,
                    logoBmp = logoBmp,
                    options = options,
                    palette = palette,
                    answerKey = keyForSet
                )
            }

            if (targetScans.isEmpty()) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f; color = Color.DKGRAY }
                page.canvas.drawText("No scanned sheets available yet for ${exam.title}", 40f, 100f, p)
                doc.finishPage(page)
            }

            val dir = File(context.filesDir, "exports").apply { mkdirs() }
            val suffix = if (singleScan != null) "Roll_${singleScan.rollNumber}" else "All_Students"
            val outFile = File(dir, "Report_Card_${suffix}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return outFile
        } finally {
            runCatching { logoBmp?.recycle() }
            runCatching { doc.close() }
        }
    }

    /**
     * Renders Page 1 of the official student Report Card PDF as a crisp 2.2x retina PNG
     * (1309 x 1852 px) on a solid white background so WhatsApp / Telegram / Share sheets
     * send a full visual scorecard image instead of plain text.
     */
    fun generateStudentScorecardImage(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        workspace: WorkspaceEntity?,
        singleScan: ScanResultEntity,
        answerKeysBySet: Map<String, Map<Int, Int>> = emptyMap()
    ): File {
        val pdfFile = generateStudentReportPdf(
            context = context,
            exam = exam,
            scans = scans,
            workspace = workspace,
            options = ReportOptions(includeOrgBranding = true),
            singleScan = singleScan,
            answerKeysBySet = answerKeysBySet
        )
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        var bitmap: Bitmap? = null
        return try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) {
                throw IllegalStateException("Rendered report card has no pages")
            }
            page = renderer.openPage(0)
            val outW = (page.width * 2.2f).roundToInt().coerceAtLeast(1080)
            val outH = (outW.toFloat() * page.height / page.width.coerceAtLeast(1))
                .roundToInt()
                .coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            bitmap = bmp
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            val shareDir = File(context.cacheDir, "share_cards").apply { mkdirs() }
            pruneOldShareCards(shareDir)
            val safeRoll = ShareAndExportHelper.sanitizeFilenamePart(singleScan.rollNumber, "Student")
            val outPng = File(shareDir, "Report_Card_${safeRoll}_${System.currentTimeMillis()}.png")
            FileOutputStream(outPng).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            outPng
        } finally {
            runCatching { page?.close() }
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching {
                bitmap?.let { if (!it.isRecycled) it.recycle() }
            }
            runCatching { pdfFile.delete() }
        }
    }

    private fun pruneOldShareCards(shareDir: File) {
        val cutoff = System.currentTimeMillis() - 10 * 60 * 1000L
        shareDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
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
        val logoBmp = loadLogoBitmap(workspace, options.includeOrgBranding)
        val palette = DEFAULT_PALETTE
        try {
            val ranked = scans
                .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
                .sortedWith(
                    compareByDescending<ScanResultEntity> { it.totalScore }
                        .thenComparator { a, b -> StudentRosterParser.compareRollNumbers(a.rollNumber, b.rollNumber) }
                )
            val meritRankMap = IdentityHashMap<ScanResultEntity, Int>()
            ranked.forEachIndexed { idx, s -> meritRankMap[s] = idx + 1 }
            val displayRows = when (options.classSortBy) {
                "ROLL" -> ranked.sortedWith { a, b -> StudentRosterParser.compareRollNumbers(a.rollNumber, b.rollNumber) }
                "NAME" -> ranked.sortedWith(
                    compareBy<ScanResultEntity> { it.studentNameSnapshot.lowercase(Locale.getDefault()) }
                        .thenComparator { a, b -> StudentRosterParser.compareRollNumbers(a.rollNumber, b.rollNumber) }
                )
                else -> ranked
            }
            val absentCount = scans.count { it.attendanceStatus == AttendanceStatus.ABSENT.name }
            val brandName = resolveBrandName(workspace, options.includeOrgBranding)
            val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            var canvas = page.canvas

            drawTopHeaderBanner(
                canvas = canvas,
                brandName = brandName,
                tagline = workspace?.takeIf { options.includeOrgBranding && it.isOrganisation }?.tagline.orEmpty(),
                subtitleLine1 = "${exam.title}  •  ${exam.subject}  •  ${exam.questionCount} Questions",
                subtitleLine2 = "Generated: $dateStr  •  Pass Criteria: ${GradingEngine.formatScore(exam.passPercentage)}%",
                pillLabel = "CLASS MERIT LIST",
                logoBmp = logoBmp,
                palette = palette
            )

            var y = 108f
            y = drawSectionHeading(canvas, "Class Performance Overview (${analysis.totalGraded} Present)", MARGIN_X, y, palette)

            // 4 KPI Cards
            val passCount = ranked.count { it.passed || it.percentage >= exam.passPercentage }
            val cards = listOf(
                Triple("Average Score", "${GradingEngine.formatScore(analysis.averageScore)} (${GradingEngine.formatScore(analysis.averagePercent)}%)", palette.primary),
                Triple("Median Score", GradingEngine.formatScore(analysis.medianScore), Color.rgb(37, 99, 235)),
                Triple("Highest Score", GradingEngine.formatScore(analysis.highestScore), Color.rgb(22, 163, 74)),
                Triple("Pass Rate", "${GradingEngine.formatScore(analysis.passRatePercent)}% ($passCount/${ranked.size})", Color.rgb(217, 119, 6))
            )
            val cardW = (CONTENT_W - 24f) / 4f
            cards.forEachIndexed { idx, (lbl, valStr, accentClr) ->
                val left = MARGIN_X + idx * (cardW + 8f)
                drawKpiMetricCard(
                    canvas = canvas,
                    rect = RectF(left, y, left + cardW, y + 48f),
                    label = lbl,
                    value = valStr,
                    bgColor = Color.rgb(248, 250, 252),
                    borderColor = palette.borderTint,
                    valueColor = accentClr
                )
            }
            y += 60f

            // Top Performer Spotlight + Absent Badge Strip
            val topper = ranked.firstOrNull()
            val stripRect = RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 30f)
            val stripFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.softTint }
            val stripBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.borderTint; style = Paint.Style.STROKE; strokeWidth = 1f
            }
            canvas.drawRoundRect(stripRect, 8f, 8f, stripFill)
            canvas.drawRoundRect(stripRect, 8f, 8f, stripBorder)
            val stripBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.dark; textSize = 9.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val topperText = if (topper != null) {
                "Top Performer: ${topper.studentNameSnapshot} (Roll ${topper.rollNumber})  •  ${GradingEngine.formatScore(topper.scoreOrTotal())}/${GradingEngine.formatScore(topper.maxScore)} (${GradingEngine.formatScore(topper.percentage)}%)"
            } else {
                "No graded student records yet"
            }
            drawEllipsizedText(canvas, topperText, stripRect.left + 10f, y + 18.5f, CONTENT_W - 115f, stripBold)
            if (absentCount > 0) {
                val absP = Paint(stripBold).apply { color = Color.rgb(180, 83, 9); textAlign = Paint.Align.RIGHT }
                canvas.drawText("Absent: $absentCount", stripRect.right - 10f, y + 18.5f, absP)
            }
            y += 44f

            val listHeading = when (options.classSortBy) {
                "ROLL" -> "Student Result List (By Roll No)"
                "NAME" -> "Student Result List (By Name A–Z)"
                else -> "Student Merit List"
            }
            y = drawSectionHeading(canvas, listHeading, MARGIN_X, y, palette)

            fun drawTableHeader(c: Canvas, topY: Float): Float {
                val hdrRect = RectF(MARGIN_X, topY, PAGE_W - MARGIN_X, topY + 23f)
                val hdrFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primary }
                c.drawRoundRect(hdrRect, 5f, 5f, hdrFill)
                val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = 8.8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                c.drawText("Rank", MARGIN_X + 8f, topY + 15f, hPaint)
                c.drawText("Roll No", MARGIN_X + 52f, topY + 15f, hPaint)
                c.drawText("Student Name", MARGIN_X + 122f, topY + 15f, hPaint)
                c.drawText("Set", MARGIN_X + 296f, topY + 15f, hPaint)
                c.drawText("C / W", MARGIN_X + 332f, topY + 15f, hPaint)
                c.drawText("Score", MARGIN_X + 388f, topY + 15f, hPaint)
                c.drawText("%", MARGIN_X + 458f, topY + 15f, hPaint)
                c.drawText("Grade", MARGIN_X + 500f, topY + 15f, hPaint)
                return topY + 26f
            }

            y = drawTableHeader(canvas, y)
            val zebraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(248, 250, 252) }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(226, 232, 240); strokeWidth = 0.7f }
            val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 41, 59); textSize = 9.2f }
            val cellBold = Paint(cellPaint).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

            displayRows.forEachIndexed { idx, scan ->
                if (y > PAGE_H - 54f) {
                    drawReportFooter(canvas, brandName, "Page $pageNum")
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                    canvas = page.canvas
                    val contP = Paint(cellBold).apply { color = palette.primary; textSize = 11f }
                    drawEllipsizedText(canvas, "${exam.title} — $listHeading (Continued)", MARGIN_X, 34f, CONTENT_W - 60f, contP)
                    y = drawTableHeader(canvas, 44f)
                }
                val rowBot = y + 20f
                if (idx % 2 == 1) {
                    canvas.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, rowBot, zebraPaint)
                }
                val rankNo = meritRankMap[scan] ?: (idx + 1)
                val baselineY = y + 13.5f
                if (rankNo <= 3) {
                    val medalColor = when (rankNo) {
                        1 -> Color.rgb(217, 119, 6)
                        2 -> Color.rgb(71, 85, 105)
                        else -> Color.rgb(180, 83, 9)
                    }
                    val badgeP = Paint(cellBold).apply { color = medalColor }
                    canvas.drawText("#$rankNo", MARGIN_X + 8f, baselineY, badgeP)
                } else {
                    canvas.drawText("#$rankNo", MARGIN_X + 8f, baselineY, cellBold)
                }
                drawEllipsizedText(canvas, scan.rollNumber, MARGIN_X + 52f, baselineY, 64f, cellBold)
                drawEllipsizedText(canvas, scan.studentNameSnapshot, MARGIN_X + 122f, baselineY, 166f, cellPaint)
                canvas.drawText(scan.detectedSetCode, MARGIN_X + 300f, baselineY, cellPaint)
                canvas.drawText("${scan.correctCount} / ${scan.wrongCount}", MARGIN_X + 332f, baselineY, cellPaint)
                drawEllipsizedText(
                    canvas,
                    "${GradingEngine.formatScore(scan.totalScore)}/${GradingEngine.formatScore(scan.maxScore)}",
                    MARGIN_X + 388f, baselineY, 66f, cellBold
                )
                val isPass = scan.passed || scan.percentage >= exam.passPercentage
                val pctPaint = Paint(cellBold).apply {
                    color = if (isPass) Color.rgb(22, 163, 74) else Color.rgb(220, 38, 38)
                }
                canvas.drawText("${GradingEngine.formatScore(scan.percentage)}%", MARGIN_X + 455f, baselineY, pctPaint)
                canvas.drawText(scan.letterGrade, MARGIN_X + 506f, baselineY, cellBold)
                canvas.drawLine(MARGIN_X, rowBot, PAGE_W - MARGIN_X, rowBot, dividerPaint)
                y = rowBot + 1f
            }

            drawReportFooter(canvas, brandName, "Page $pageNum  •  Total Present: ${ranked.size}")
            doc.finishPage(page)

            val dir = File(context.filesDir, "exports").apply { mkdirs() }
            val outFile = File(dir, "Class_Summary_${exam.id}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return outFile
        } finally {
            runCatching { logoBmp?.recycle() }
            runCatching { doc.close() }
        }
    }

    private fun drawStudentPages(
        doc: PdfDocument,
        startPageNo: Int,
        exam: ExamConfig,
        scan: ScanResultEntity,
        rank: Int,
        totalStudents: Int,
        workspace: WorkspaceEntity?,
        logoBmp: Bitmap?,
        options: ReportOptions,
        palette: ReportPalette,
        answerKey: Map<Int, Int>
    ): Int {
        var pageNo = startPageNo
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
        var canvas = page.canvas

        val brandName = resolveBrandName(workspace, options.includeOrgBranding)
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(scan.scannedAt))
        val tagline = workspace?.takeIf { options.includeOrgBranding && it.isOrganisation }?.tagline.orEmpty()

        drawTopHeaderBanner(
            canvas = canvas,
            brandName = brandName,
            tagline = tagline,
            subtitleLine1 = "${exam.title} (${exam.subject})  •  ${exam.questionCount} Questions",
            subtitleLine2 = "Exam Date: $dateStr  •  Set: ${scan.detectedSetCode}",
            pillLabel = "REPORT CARD",
            logoBmp = logoBmp,
            palette = palette
        )

        // Hero Student Profile + Score Card
        var y = 104f
        val heroRect = RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 86f)
        val softBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.softTint }
        val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.borderTint; style = Paint.Style.STROKE; strokeWidth = 1.15f
        }
        canvas.drawRoundRect(heroRect, 10f, 10f, softBg)
        canvas.drawRoundRect(heroRect, 10f, 10f, cardBorder)

        val splitX = MARGIN_X + CONTENT_W * 0.59f
        val vSep = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.borderTint; strokeWidth = 1f }
        canvas.drawLine(splitX, y + 12f, splitX, heroRect.bottom - 12f, vSep)

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42); textSize = 13.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(51, 65, 85); textSize = 10f }
        drawEllipsizedText(canvas, scan.studentNameSnapshot.ifBlank { "Roll ${scan.rollNumber}" }, heroRect.left + 14f, y + 25f, splitX - heroRect.left - 24f, namePaint)
        drawEllipsizedText(canvas, "Roll No: ${scan.rollNumber}   •   Paper Set: ${scan.detectedSetCode}", heroRect.left + 14f, y + 43f, splitX - heroRect.left - 24f, infoPaint)

        val isPass = scan.passed || scan.percentage >= exam.passPercentage
        val pillY = y + 54f
        val nextPillX = drawStatusBadge(
            canvas = canvas,
            text = "Rank #$rank of $totalStudents",
            left = heroRect.left + 14f,
            top = pillY,
            bgColor = Color.WHITE,
            borderColor = palette.borderTint,
            textColor = palette.dark
        )
        drawStatusBadge(
            canvas = canvas,
            text = if (isPass) "PASSED" else "NEEDS IMPROVEMENT",
            left = nextPillX + 8f,
            top = pillY,
            bgColor = if (isPass) Color.rgb(220, 252, 231) else Color.rgb(254, 226, 226),
            borderColor = if (isPass) Color.rgb(134, 239, 172) else Color.rgb(252, 165, 165),
            textColor = if (isPass) Color.rgb(21, 128, 61) else Color.rgb(185, 28, 28)
        )

        // Right half: Score, %, Grade & Accuracy
        val scoreStr = "${GradingEngine.formatScore(scan.totalScore)} / ${GradingEngine.formatScore(scan.maxScore)}"
        val bigScoreP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.primary; textSize = 20f; textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxScoreBoxW = heroRect.right - 14f - (splitX + 10f)
        while (bigScoreP.textSize > 13f && bigScoreP.measureText(scoreStr) > maxScoreBoxW) {
            bigScoreP.textSize -= 0.5f
        }
        canvas.drawText(scoreStr, heroRect.right - 14f, y + 34f, bigScoreP)

        val gradeSuffix = "  •  Grade ${scan.letterGrade}"
        val pctP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42); textSize = 11f; textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${GradingEngine.formatScore(scan.percentage)}%$gradeSuffix", heroRect.right - 14f, y + 54f, pctP)

        val attempted = scan.correctCount + scan.wrongCount + scan.multiMarkedCount
        val accPct = if (attempted > 0) (scan.correctCount * 100.0 / attempted) else 0.0
        val accP = Paint(infoPaint).apply { textAlign = Paint.Align.RIGHT; textSize = 9.2f }
        canvas.drawText("Accuracy: ${GradingEngine.formatScore(accPct)}% ($attempted/${exam.questionCount} attempted)", heroRect.right - 14f, y + 71f, accP)

        y += 98f

        // 4 KPI Summary Cards + Stacked Proportion Bar
        val boxW = (CONTENT_W - 24f) / 4f
        val kpiItems = listOf(
            KpiMetricSpec("Correct", "${scan.correctCount}", Color.rgb(232, 247, 238), Color.rgb(187, 247, 208), Color.rgb(21, 128, 61)),
            KpiMetricSpec("Wrong", "${scan.wrongCount}", Color.rgb(254, 236, 236), Color.rgb(254, 202, 202), Color.rgb(185, 28, 28)),
            KpiMetricSpec("Skipped", "${scan.skippedCount}", Color.rgb(241, 245, 249), Color.rgb(203, 213, 225), Color.rgb(71, 85, 105)),
            KpiMetricSpec("Multi / Cancelled", "${scan.multiMarkedCount} / ${scan.cancelledAwardedCount}", Color.rgb(254, 249, 231), Color.rgb(253, 230, 138), Color.rgb(146, 64, 14))
        )
        kpiItems.forEachIndexed { idx, spec ->
            val bx = MARGIN_X + idx * (boxW + 8f)
            drawKpiMetricCard(
                canvas = canvas,
                rect = RectF(bx, y, bx + boxW, y + 48f),
                label = spec.label,
                value = spec.value,
                bgColor = spec.bgColor,
                borderColor = spec.borderColor,
                valueColor = spec.valueColor
            )
        }
        y += 56f

        // Visual Proportion Bar (Correct vs Wrong vs Skipped)
        val totalQ = exam.questionCount.coerceAtLeast(1).toFloat()
        val cFrac = (scan.correctCount / totalQ).coerceIn(0f, 1f)
        val wFrac = (scan.wrongCount / totalQ).coerceIn(0f, 1f - cFrac)
        val trackRect = RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 8f)
        canvas.drawRoundRect(trackRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(226, 232, 240) })
        if (cFrac > 0f) {
            canvas.drawRoundRect(
                RectF(trackRect.left, trackRect.top, trackRect.left + CONTENT_W * cFrac, trackRect.bottom),
                4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 163, 74) }
            )
        }
        if (wFrac > 0f) {
            val wLeft = trackRect.left + CONTENT_W * cFrac
            canvas.drawRect(wLeft, trackRect.top, wLeft + CONTENT_W * wFrac, trackRect.bottom, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 38, 38) })
        }
        y += 20f

        // Subjects / Sections Mastery
        val sections = JsonCodec.fromSectionScoresJson(scan.sectionScoresJson)
        val bodyText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 41, 59); textSize = 9.5f }
        val boldBody = Paint(bodyText).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val barFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primary }
        val barBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.softTint }

        if (sections.isNotEmpty()) {
            y = drawSectionHeading(canvas, "Subjects / Sections Mastery", MARGIN_X, y, palette)
            for (sec in sections.take(5)) {
                val pct = if (sec.maxScore > 0) (sec.score / sec.maxScore).toFloat().coerceIn(0f, 1f) else 0f
                val pctInt = (pct * 100f).toInt()
                drawEllipsizedText(
                    canvas,
                    "${sec.sectionName}  •  ${GradingEngine.formatScore(sec.score)} / ${GradingEngine.formatScore(sec.maxScore)}  (✓${sec.correct} ✕${sec.wrong})",
                    MARGIN_X, y + 10f, CONTENT_W - 46f, bodyText
                )
                val pctAlignP = Paint(boldBody).apply { textAlign = Paint.Align.RIGHT; color = palette.primary }
                canvas.drawText("$pctInt%", PAGE_W - MARGIN_X, y + 10f, pctAlignP)
                val barTop = y + 14f
                canvas.drawRoundRect(RectF(MARGIN_X, barTop, PAGE_W - MARGIN_X, barTop + 7f), 3.5f, 3.5f, barBg)
                if (pct > 0f) {
                    canvas.drawRoundRect(RectF(MARGIN_X, barTop, MARGIN_X + CONTENT_W * pct, barTop + 7f), 3.5f, 3.5f, barFill)
                }
                y += 29f
            }
            y += 6f
        }

        // Topics Breakdown (Clean 2-Column Pills)
        val topics = JsonCodec.fromTopicScoresJson(scan.topicScoresJson)
        if (topics.isNotEmpty() && y < PAGE_H - 125f) {
            y = drawSectionHeading(canvas, "Topic-Wise Accuracy", MARGIN_X, y, palette)
            val colGap = 10f
            val colW = (CONTENT_W - colGap) * 0.5f
            val rowsNeeded = topics.take(6).chunked(2)
            for (pair in rowsNeeded) {
                if (y > PAGE_H - 86f) break
                pair.forEachIndexed { colIdx, t ->
                    val cx = MARGIN_X + colIdx * (colW + colGap)
                    val tRect = RectF(cx, y, cx + colW, y + 26f)
                    canvas.drawRoundRect(tRect, 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(248, 250, 252) })
                    canvas.drawRoundRect(tRect, 6f, 6f, cardBorder)
                    drawEllipsizedText(canvas, t.topic, cx + 8f, y + 13f, colW - 76f, boldBody)
                    val tStatP = Paint(boldBody).apply { textAlign = Paint.Align.RIGHT; color = palette.primary; textSize = 8.8f }
                    canvas.drawText("${t.correct}/${t.totalQuestions} (${t.accuracyPercent.toInt()}%)", cx + colW - 8f, y + 13f, tStatP)
                    val tPct = (t.accuracyPercent / 100.0).toFloat().coerceIn(0f, 1f)
                    canvas.drawRoundRect(RectF(cx + 8f, y + 18f, cx + colW - 8f, y + 21.5f), 2f, 2f, barBg)
                    if (tPct > 0f) {
                        canvas.drawRoundRect(RectF(cx + 8f, y + 18f, cx + 8f + (colW - 16f) * tPct, y + 21.5f), 2f, 2f, barFill)
                    }
                }
                y += 31f
            }
            y += 6f
        }

        // Question-by-Question Response Summary Matrix (when answer data exists)
        val markedMap = JsonCodec.fromMarkedOptionsJson(scan.markedOptionsJson)
        if (markedMap.isNotEmpty() || answerKey.isNotEmpty()) {
            val cols = 10
            val totalRows = (exam.questionCount + cols - 1) / cols
            val cellH = 15.5f
            val neededH = 26f + totalRows * cellH + 14f
            val page1FooterTop = PAGE_H - 64f
            if (y + neededH > page1FooterTop) {
                drawSignaturesAndFooter(canvas, brandName, "Page 1")
                doc.finishPage(page)
                pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                canvas = page.canvas
                drawTopHeaderBanner(
                    canvas = canvas,
                    brandName = brandName,
                    tagline = "",
                    subtitleLine1 = "${scan.studentNameSnapshot}  •  Roll ${scan.rollNumber}  •  Set ${scan.detectedSetCode}",
                    subtitleLine2 = "${exam.title}  •  Question-by-Question OMR Response Sheet",
                    pillLabel = "RESPONSE SHEET",
                    logoBmp = logoBmp,
                    palette = palette
                )
                y = 108f
            }
            y = drawSectionHeading(canvas, "Question-by-Question Response (${exam.questionCount} Q)", MARGIN_X, y, palette)
            val gapX = 3f
            val cellW = (CONTENT_W - gapX * (cols - 1)) / cols
            val cellBgP = Paint(Paint.ANTI_ALIAS_FLAG)
            val cellBorderP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.65f }
            val cellTextP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 7.1f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            var q = 1
            while (q <= exam.questionCount) {
                if (y + cellH > PAGE_H - 72f) {
                    drawReportFooter(canvas, brandName, "Response Sheet")
                    doc.finishPage(page)
                    pageNo++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                    canvas = page.canvas
                    y = 40f
                }
                for (c in 0 until cols) {
                    if (q > exam.questionCount) break
                    val cx = MARGIN_X + c * (cellW + gapX)
                    val cRect = RectF(cx, y, cx + cellW, y + cellH - 2f)
                    val marked = markedMap[q].orEmpty()
                    val keyOpt = answerKey[q]
                    val cancelled = exam.cancelledQuestionsForSet(scan.detectedSetCode)[q]
                    val style = when {
                        cancelled == CancelMode.GIVE_TO_ALL || cancelled == CancelMode.REDISTRIBUTE ->
                            ResponseCellStyle(Color.rgb(224, 242, 254), Color.rgb(125, 211, 252), Color.rgb(3, 105, 161), "*")
                        marked.size > 1 ->
                            ResponseCellStyle(Color.rgb(254, 243, 199), Color.rgb(252, 211, 77), Color.rgb(146, 64, 14), "M")
                        marked.isEmpty() ->
                            ResponseCellStyle(Color.rgb(241, 245, 249), Color.rgb(203, 213, 225), Color.rgb(100, 116, 139), "–")
                        else -> {
                            val optChar = ('A' + marked.first()).toString()
                            when {
                                keyOpt == null -> ResponseCellStyle(Color.rgb(236, 253, 245), Color.rgb(167, 243, 208), Color.rgb(6, 95, 70), optChar)
                                marked.first() == keyOpt -> ResponseCellStyle(Color.rgb(220, 252, 231), Color.rgb(134, 239, 172), Color.rgb(21, 128, 61), "$optChar✓")
                                else -> ResponseCellStyle(Color.rgb(254, 226, 226), Color.rgb(252, 165, 165), Color.rgb(185, 28, 28), "$optChar✕")
                            }
                        }
                    }
                    cellBgP.color = style.bgColor
                    cellBorderP.color = style.borderColor
                    cellTextP.color = style.textColor
                    canvas.drawRoundRect(cRect, 3f, 3f, cellBgP)
                    canvas.drawRoundRect(cRect, 3f, 3f, cellBorderP)
                    canvas.drawText("$q:${style.label}", cRect.centerX(), cRect.centerY() + 2.5f, cellTextP)
                    q++
                }
                y += cellH
            }
        }

        drawSignaturesAndFooter(canvas, brandName, "Official Scorecard")
        doc.finishPage(page)
        return pageNo + 1
    }

    private fun drawTopHeaderBanner(
        canvas: Canvas,
        brandName: String,
        tagline: String,
        subtitleLine1: String,
        subtitleLine2: String,
        pillLabel: String,
        logoBmp: Bitmap?,
        palette: ReportPalette
    ) {
        val fillAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primary }
        val darkStrip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.dark }
        canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 90f, fillAccent)
        canvas.drawRect(0f, 90f, PAGE_W.toFloat(), 94f, darkStrip)

        var textStartX = MARGIN_X
        if (logoBmp != null && !logoBmp.isRecycled) {
            drawCircularLogo(canvas, logoBmp, RectF(MARGIN_X, 18f, MARGIN_X + 52f, 70f))
            textStartX = MARGIN_X + 64f
        }

        // Document Pill Badge top-right
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 8.4f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillW = (pillPaint.measureText(pillLabel) + 18f).coerceIn(72f, 150f)
        val pillRect = RectF(PAGE_W - MARGIN_X - pillW, 18f, PAGE_W - MARGIN_X, 35f)
        canvas.drawRoundRect(
            pillRect, 9f, 9f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) }
        )
        pillPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(pillLabel, pillRect.centerX(), pillRect.centerY() + 3f, pillPaint)

        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 17.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleMaxW = (pillRect.left - 10f - textStartX).coerceAtLeast(120f)
        drawEllipsizedText(canvas, brandName, textStartX, 34f, titleMaxW, titleP)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.subOnPrimary; textSize = 9.8f }
        if (tagline.isNotBlank()) {
            drawEllipsizedText(canvas, tagline, textStartX, 49f, PAGE_W - MARGIN_X - textStartX, Paint(subPaint).apply { textSize = 8.8f })
            drawEllipsizedText(canvas, subtitleLine1, textStartX, 64f, PAGE_W - MARGIN_X - textStartX, subPaint)
            drawEllipsizedText(canvas, subtitleLine2, textStartX, 78f, PAGE_W - MARGIN_X - textStartX, subPaint)
        } else {
            drawEllipsizedText(canvas, subtitleLine1, textStartX, 56f, PAGE_W - MARGIN_X - textStartX, subPaint)
            drawEllipsizedText(canvas, subtitleLine2, textStartX, 73f, PAGE_W - MARGIN_X - textStartX, subPaint)
        }
    }

    private fun drawCircularLogo(canvas: Canvas, bmp: Bitmap, dst: RectF) {
        val side = minOf(bmp.width, bmp.height).coerceAtLeast(1)
        val bgWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawOval(dst, bgWhite)
        var cropped: Bitmap? = null
        val saveCount = canvas.save()
        try {
            val clipPath = Path().apply { addOval(dst, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val srcX = (bmp.width - side) / 2
            val srcY = (bmp.height - side) / 2
            cropped = Bitmap.createBitmap(bmp, srcX, srcY, side, side)
            canvas.drawBitmap(cropped, null, dst, null)
        } finally {
            canvas.restoreToCount(saveCount)
            if (cropped != null && cropped !== bmp && !cropped.isRecycled) cropped.recycle()
        }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = 1.6f
        }
        canvas.drawOval(dst, ring)
    }

    private fun drawSectionHeading(canvas: Canvas, title: String, x: Float, y: Float, palette: ReportPalette): Float {
        canvas.drawRoundRect(
            RectF(x, y - 9f, x + 3.5f, y + 3f),
            2f, 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primary }
        )
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.dark; textSize = 11.8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(title, x + 9f, y + 1.5f, p)
        return y + 12f
    }

    private fun drawKpiMetricCard(
        canvas: Canvas,
        rect: RectF,
        label: String,
        value: String,
        bgColor: Int,
        borderColor: Int,
        valueColor: Int
    ) {
        canvas.drawRoundRect(rect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor })
        canvas.drawRoundRect(rect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor; style = Paint.Style.STROKE; strokeWidth = 0.95f
        })
        val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = valueColor; textSize = 13.5f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxW = rect.width() - 12f
        while (valP.textSize > 8.5f && valP.measureText(value) > maxW) {
            valP.textSize -= 0.5f
        }
        canvas.drawText(value, rect.centerX(), rect.top + 24f, valP)
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105); textSize = 8.4f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(label, rect.centerX(), rect.top + 39f, lblP)
    }

    private fun drawStatusBadge(
        canvas: Canvas,
        text: String,
        left: Float,
        top: Float,
        bgColor: Int,
        borderColor: Int,
        textColor: Int
    ): Float {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor; textSize = 8.2f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillW = p.measureText(text) + 14f
        val rect = RectF(left, top, left + pillW, top + 17f)
        canvas.drawRoundRect(rect, 8.5f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor })
        canvas.drawRoundRect(rect, 8.5f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor; style = Paint.Style.STROKE; strokeWidth = 0.8f
        })
        p.textAlign = Paint.Align.CENTER
        canvas.drawText(text, rect.centerX(), rect.centerY() + 2.8f, p)
        return rect.right
    }

    private fun drawSignaturesAndFooter(canvas: Canvas, brandName: String, tag: String) {
        val sigY = PAGE_H - 42f
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(148, 163, 184); strokeWidth = 0.9f }
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105); textSize = 8f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        listOf(
            Triple(MARGIN_X + 10f, MARGIN_X + 145f, "Candidate / Student"),
            Triple(PAGE_W * 0.5f - 68f, PAGE_W * 0.5f + 68f, "Parent / Guardian"),
            Triple(PAGE_W - MARGIN_X - 145f, PAGE_W - MARGIN_X - 10f, "Teacher / Principal")
        ).forEach { (x0, x1, label) ->
            canvas.drawLine(x0, sigY, x1, sigY, lineP)
            canvas.drawText(label, (x0 + x1) * 0.5f, sigY + 10f, lblP)
        }
        drawReportFooter(canvas, brandName, tag)
    }

    private fun drawReportFooter(canvas: Canvas, brandName: String, rightTag: String) {
        val footY = PAGE_H - 14f
        val divP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(226, 232, 240); strokeWidth = 0.7f }
        canvas.drawLine(MARGIN_X, footY - 10f, PAGE_W - MARGIN_X, footY - 10f, divP)
        val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(100, 116, 139); textSize = 8f }
        canvas.drawText("$brandName  •  Generated offline by ScanScore Free", MARGIN_X, footY, fp)
        fp.textAlign = Paint.Align.RIGHT
        canvas.drawText(rightTag, PAGE_W - MARGIN_X, footY, fp)
    }

    private fun drawEllipsizedText(canvas: Canvas, text: String, x: Float, y: Float, maxWidth: Float, paint: Paint) {
        val tp = TextPaint(paint)
        val clipped = TextUtils.ellipsize(text, tp, maxWidth.coerceAtLeast(16f), TextUtils.TruncateAt.END).toString()
        canvas.drawText(clipped, x, y, paint)
    }

    private fun resolveBrandName(workspace: WorkspaceEntity?, includeOrgBranding: Boolean): String =
        if (includeOrgBranding && workspace?.isOrganisation == true && workspace.name.isNotBlank()) {
            workspace.name
        } else "ScanScore Free"

    private fun loadLogoBitmap(workspace: WorkspaceEntity?, includeOrgBranding: Boolean): Bitmap? {
        if (!includeOrgBranding) return null
        val path = workspace?.logoPath ?: return null
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(file.absolutePath, opts)
                ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        }.getOrNull()
    }

    private val DEFAULT_PALETTE = ReportPalette(
        primary = Color.rgb(21, 71, 56),
        dark = Color.rgb(10, 46, 35),
        softTint = Color.rgb(236, 247, 241),
        borderTint = Color.rgb(187, 217, 201),
        subOnPrimary = Color.rgb(216, 243, 228)
    )

    private fun ScanResultEntity.scoreOrTotal(): Double = totalScore
}
