package com.freeomr.scanscore.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.OmrTemplateLayout
import com.freeomr.scanscore.domain.omr.OmrTemplateGeometry
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders print-ready A4 (595 x 842 pt) OMR answer sheets modeled on DOC-20261211-WA0025.pdf.
 * - <= 50 questions: renders 2 independent Half-A4 student OMR slips per A4 page (top + bottom)
 *   separated by a center cut line so teachers can distribute and scan half-by-half.
 * - > 50 questions: renders 1 full A4 OMR sheet compressed dynamically for 100 / 150 / 200 questions.
 */
object OmrPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val DEFAULT_OMR_ROYAL_BLUE = 0xFF0B3D78.toInt()

    private class SheetPaints(
        val accentColor: Int,
        val softTintColor: Int,
        ultraCompact200: Boolean
    ) {
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = if (ultraCompact200) 1.35f else 1.65f
        }
        val thinGrayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            style = Paint.Style.STROKE
            strokeWidth = if (ultraCompact200) 0.90f else 1.08f
        }
        val fillBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val fillAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }
        val fillSoftTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = softTintColor
            style = Paint.Style.FILL
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 7.5f else 8.4f
        }
        val metaLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 7.0f else 7.8f
        }
        val metaValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 7.4f else 8.2f
        }
        val bubbleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = if (ultraCompact200) 1.00f else 1.40f
        }
        val bubbleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    fun generateOmrSheetPdf(
        context: Context,
        exam: ExamConfig,
        workspace: WorkspaceEntity?
    ): File {
        val spec = exam.toTemplateSpec()
        val layout = OmrTemplateGeometry.computeLayout(spec)
        val doc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            val accentColor = resolveAccentColor(workspace)
            val softTintColor = tintColor(accentColor, 0.92f)
            val paints = SheetPaints(accentColor, softTintColor, ultraCompact200 = spec.questionCount > 150)

            canvas.drawColor(Color.WHITE)

            if (layout.isHalfSheet) {
                val halfH = PAGE_H * 0.5f

                // Top Half OMR Slip (Student Copy 1)
                canvas.save()
                drawHalfOmrSheet(canvas, PAGE_W.toFloat(), halfH, 1, exam, workspace, layout, paints)
                canvas.restore()

                // Dashed Center Scissor Cut Line at y = 421 pt
                drawCenterCutLine(canvas, PAGE_W.toFloat(), halfH)

                // Bottom Half OMR Slip (Student Copy 2)
                canvas.save()
                canvas.translate(0f, halfH)
                drawHalfOmrSheet(canvas, PAGE_W.toFloat(), halfH, 2, exam, workspace, layout, paints)
                canvas.restore()
            } else {
                drawFullOmrSheet(canvas, exam, workspace, layout, paints)
            }

            doc.finishPage(page)

            val dir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeName = exam.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "omr" }
            val suffix = if (layout.isHalfSheet) "${exam.questionCount}Q_2perA4" else "${exam.questionCount}Q"
            val outFile = File(dir, "OMR_${safeName}_$suffix.pdf")
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return outFile
        } finally {
            runCatching { doc.close() }
        }
    }

    private fun drawCenterCutLine(canvas: Canvas, pageW: Float, midY: Float) {
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 1.35f
            pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
        }
        canvas.drawLine(8f, midY, pageW - 8f, midY, dashPaint)

        val label = "✂  CUT ALONG DOTTED LINE — COPY 1 (TOP) / COPY 2 (BOTTOM)  ✂"
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.4f
            textAlign = Paint.Align.CENTER
        }
        val tw = textP.measureText(label)
        canvas.drawRect(pageW * 0.5f - tw * 0.53f, midY - 4.5f, pageW * 0.5f + tw * 0.53f, midY + 4.5f, pillBg)
        canvas.drawText(label, pageW * 0.5f, midY + 2.0f, textP)
    }

    private fun drawHalfOmrSheet(
        canvas: Canvas,
        sheetW: Float,
        sheetH: Float,
        copyIndex: Int,
        exam: ExamConfig,
        workspace: WorkspaceEntity?,
        layout: OmrTemplateLayout,
        paints: SheetPaints
    ) {
        val spec = layout.spec
        drawRegistrationFrame(canvas, sheetW, sheetH, fTopFrac = 0.014f, fBotFrac = 0.986f, railTopFrac = 0.015f, railBotFrac = 0.985f, blackPaint = paints.fillBlack, halfSheet = true)
        drawFiducialMarkers(canvas, sheetW, sheetH, layout, paints.fillBlack)

        // Header Bar cleanly inset inside [0.068..0.932] so TL/TR corner fiducials have >=10 pt white margin
        drawHeaderCard(
            canvas = canvas,
            hdrTop = 0.054f * sheetH,
            hdrBot = layout.headerBottomY * sheetH,
            hdrLeft = 0.068f * sheetW,
            hdrRight = 0.932f * sheetW,
            exam = exam,
            workspace = workspace,
            paints = paints,
            compact = true,
            extraTag = "COPY $copyIndex/2"
        )

        val bodyTop = 0.190f * sheetH
        val bodyBot = layout.candidateSectionBottomY * sheetH
        val barH = 12.0f

        // Left Panel: Student Info + Roll Number (0..9) + Paper Set
        val leftL = 0.068f * sheetW
        val leftR = 0.348f * sheetW
        canvas.drawRect(leftL, bodyTop, leftR, bodyBot, paints.borderPaint)
        canvas.drawRect(leftL, bodyTop, leftR, bodyTop + barH, paints.fillAccent)
        paints.subHeaderPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("STUDENT & ROLL (${spec.rollDigits} DIGITS)", leftL + 6f, bodyTop + barH - 2.8f, paints.subHeaderPaint)

        val fieldLabelP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paints.accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.5f
        }
        val row1Y = 0.232f * sheetH
        val fieldH = 12.5f
        listOf("NAME" to row1Y, "CLASS" to row1Y + 16.5f).forEach { (lbl, fy) ->
            canvas.drawText(lbl, leftL + 6f, fy + fieldH * 0.72f, fieldLabelP)
            val box = RectF(leftL + 36f, fy, leftR - 6f, fy + fieldH)
            canvas.drawRect(box, paints.fillSoftTint)
            canvas.drawRect(box, paints.thinGrayPaint)
        }

        // Write-in digit boxes right above Roll bubble columns
        val firstRollCol = layout.rollColumns.firstOrNull()
        if (firstRollCol != null) {
            val writeBoxTop = 0.336f * sheetH
            val writeBoxBot = 0.376f * sheetH
            for (col in layout.rollColumns) {
                val cx = col.first().cx * sheetW
                val halfBox = (col.first().radius * sheetW) * 1.12f
                val wRect = RectF(cx - halfBox, writeBoxTop, cx + halfBox, writeBoxBot)
                canvas.drawRect(wRect, paints.fillSoftTint)
                canvas.drawRect(wRect, paints.borderPaint)
                col.forEachIndexed { digit, slot ->
                    drawLabeledBubble(canvas, slot.cx * sheetW, slot.cy * sheetH, slot.radius * sheetW, digit.toString(), paints, maxLabelSp = 6.6f)
                }
            }
        }

        // Paper Set row at bottom of Left Panel when setCount > 1
        if (layout.setBubbles.isNotEmpty()) {
            val setTop = 0.794f * sheetH
            canvas.drawLine(leftL, setTop, leftR, setTop, paints.borderPaint)
            canvas.drawText("SET:", leftL + 6f, setTop + 14f, fieldLabelP)
            layout.setBubbles.forEachIndexed { idx, slot ->
                drawLabeledBubble(canvas, slot.cx * sheetW, slot.cy * sheetH, slot.radius * sheetW, ('A' + idx).toString(), paints, maxLabelSp = 6.6f)
            }
        }

        // Right Panel: 3-Column Question Bubble Grid (up to 50 Q)
        val rightL = 0.360f * sheetW
        val rightR = 0.932f * sheetW
        canvas.drawRect(rightL, bodyTop, rightR, bodyBot, paints.borderPaint)
        canvas.drawRect(rightL, bodyTop, rightR, bodyTop + barH, paints.fillAccent)

        val gridColW = (0.930f - 0.363f) * sheetW / layout.columnCount
        val numOffset = 0.185f
        val colHdrTextP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.8f
        }
        for (c in 0 until layout.columnCount) {
            val colStartX = (0.363f * sheetW) + c * gridColW
            if (c > 0) {
                canvas.drawLine(colStartX, bodyTop, colStartX, bodyBot, paints.thinGrayPaint)
            }
            val hdrRow = layout.questionRows.getOrNull(c * layout.rowsPerColumn)
            if (hdrRow != null) {
                colHdrTextP.textAlign = Paint.Align.RIGHT
                canvas.drawText("Q.", colStartX + gridColW * numOffset, bodyTop + barH - 2.8f, colHdrTextP)
                colHdrTextP.textAlign = Paint.Align.CENTER
                hdrRow.bubbles.forEachIndexed { optIdx, slot ->
                    canvas.drawText(('A' + optIdx).toString(), slot.cx * sheetW, bodyTop + barH - 2.8f, colHdrTextP)
                }
            }
        }

        drawQuestionRowsGrid(canvas, sheetW, sheetH, 0.363f * sheetW, gridColW, numOffset, layout, paints)

        // Half-Sheet Footer (kept cleanly inside x in [0.15..0.80] away from corner fiducials & BR orientation dot)
        val sigLineY = 0.936f * sheetH
        val sigTextY = sigLineY + 7.2f
        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.0f
            textAlign = Paint.Align.CENTER
        }
        val sigBorderP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 1.0f
        }
        canvas.drawLine(0.16f * sheetW, sigLineY, 0.35f * sheetW, sigLineY, sigBorderP)
        canvas.drawText("SIGNATURE OF STUDENT", 0.255f * sheetW, sigTextY, sigPaint)
        canvas.drawLine(0.38f * sheetW, sigLineY, 0.57f * sheetW, sigLineY, sigBorderP)
        canvas.drawText("INVIGILATOR SIGN", 0.475f * sheetW, sigTextY, sigPaint)

        val footBrandP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.0f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("SCANSCORE FREE · SLIP $copyIndex/2", 0.71f * sheetW, sigLineY + 2f, footBrandP)
    }

    private fun drawFullOmrSheet(
        canvas: Canvas,
        exam: ExamConfig,
        workspace: WorkspaceEntity?,
        layout: OmrTemplateLayout,
        paints: SheetPaints
    ) {
        val pageW = PAGE_W.toFloat()
        val pageH = PAGE_H.toFloat()
        val spec = layout.spec
        val ultraCompact200 = spec.questionCount > 150

        drawRegistrationFrame(canvas, pageW, pageH, fTopFrac = 0.010f, fBotFrac = 0.990f, railTopFrac = 0.015f, railBotFrac = 0.985f, blackPaint = paints.fillBlack)
        drawFiducialMarkers(canvas, pageW, pageH, layout, paints.fillBlack)

        drawHeaderCard(
            canvas = canvas,
            hdrTop = 0.062f * pageH,
            hdrBot = layout.headerBottomY * pageH,
            hdrLeft = 0.055f * pageW,
            hdrRight = 0.945f * pageW,
            exam = exam,
            workspace = workspace,
            paints = paints,
            compact = ultraCompact200,
            extraTag = if (exam.className.isNotBlank()) exam.className.take(10) else ""
        )

        // Student Info & Roll Number Box
        val candTop = (layout.headerBottomY + 0.008f) * pageH
        val candBot = layout.candidateSectionBottomY * pageH
        val candLeft = 0.055f * pageW
        val candRight = 0.945f * pageW
        val midSplitX = 0.505f * pageW
        val barH = if (ultraCompact200) 12f else 14f

        canvas.drawRect(candLeft, candTop, candRight, candBot, paints.borderPaint)
        canvas.drawRect(candLeft, candTop, candRight, candTop + barH, paints.fillAccent)
        canvas.drawLine(midSplitX, candTop, midSplitX, candBot, paints.borderPaint)

        paints.subHeaderPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("STUDENT INFORMATION", candLeft + 8f, candTop + barH - 3f, paints.subHeaderPaint)
        paints.subHeaderPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("ROLL NUMBER · UP TO ${exam.rollDigits} DIGITS", (midSplitX + candRight) * 0.5f, candTop + barH - 3f, paints.subHeaderPaint)
        paints.subHeaderPaint.textAlign = Paint.Align.LEFT

        val infoTop = candTop + barH + (if (ultraCompact200) 4f else 7f)
        val setReserve = if (layout.setBubbles.isNotEmpty()) {
            (if (ultraCompact200) 0.042f else 0.056f) * pageH
        } else 0f
        val infoBottom = candBot - setReserve - 4f
        val infoH = (infoBottom - infoTop).coerceAtLeast(40f)

        val fieldCount = if (ultraCompact200) 2 else 3
        val fieldLabels = if (ultraCompact200) listOf("NAME", "CLASS / ROLL") else listOf("NAME", "CLASS", "ROLL NO")
        val fieldH = (infoH * (if (ultraCompact200) 0.19f else 0.14f)).coerceIn(10f, 16f)
        val fieldGap = if (ultraCompact200) 3.5f else 5.5f
        val fieldLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paints.accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 6.5f else 7.3f
        }

        var curY = infoTop
        for (i in 0 until fieldCount) {
            canvas.drawText(fieldLabels[i], candLeft + 8f, curY + fieldH * 0.72f, fieldLabelPaint)
            val boxRect = RectF(candLeft + 68f, curY, midSplitX - 10f, curY + fieldH)
            canvas.drawRect(boxRect, paints.fillSoftTint)
            canvas.drawRect(boxRect, paints.thinGrayPaint)
            curY += fieldH + fieldGap
        }

        val howTop = curY + (if (ultraCompact200) 1f else 3f)
        if (infoBottom - howTop > 18f) {
            val howRect = RectF(candLeft + 8f, howTop, midSplitX - 10f, infoBottom)
            val creamFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(254, 249, 231) }
            val amberBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(146, 64, 14); style = Paint.Style.STROKE; strokeWidth = 1.05f
            }
            canvas.drawRoundRect(howRect, 3f, 3f, creamFill)
            canvas.drawRoundRect(howRect, 3f, 3f, amberBorder)

            val howTitleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(120, 53, 15)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (ultraCompact200) 6.3f else 7.1f
            }
            val howBodyP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (ultraCompact200) 5.5f else 6.3f
            }
            canvas.drawText("HOW TO MARK", howRect.left + 6f, howRect.top + 9f, howTitleP)
            val instructions = if (ultraCompact200) {
                listOf("• Fill bubble completely — do not tick or cross", "• Use Blue/Black ball pen • Mark only 1 bubble")
            } else {
                listOf(
                    "• Fill the bubble completely — do not tick or cross it.",
                    "• Mark only one bubble for each question.",
                    "• Use a blue/black ball pen or dark HB pencil.",
                    "• Do not fold the sheet or make stray marks."
                )
            }
            val lineStep = ((howRect.bottom - (howRect.top + 13f)) / instructions.size).coerceIn(6.5f, 10f)
            instructions.forEachIndexed { idx, line ->
                val ly = howRect.top + 17f + idx * lineStep
                if (ly < howRect.bottom - 2f) canvas.drawText(line, howRect.left + 6f, ly, howBodyP)
            }
        }

        if (layout.setBubbles.isNotEmpty()) {
            val setTop = candBot - setReserve
            canvas.drawLine(candLeft, setTop, midSplitX, setTop, paints.borderPaint)
            canvas.drawText("SET:", candLeft + 8f, setTop + 10f, fieldLabelPaint)
            layout.setBubbles.forEachIndexed { idx, slot ->
                drawLabeledBubble(canvas, slot.cx * pageW, slot.cy * pageH, slot.radius * pageW, ('A' + idx).toString(), paints, maxLabelSp = 7.0f)
            }
        }

        val firstRollCol = layout.rollColumns.firstOrNull()
        if (firstRollCol != null) {
            val firstBubbleTop = (firstRollCol.first().cy * pageH) - (firstRollCol.first().radius * pageW)
            val writeBoxTop = candTop + barH + 3f
            val writeBoxBot = (firstBubbleTop - 3f).coerceAtLeast(writeBoxTop + 9f)
            for (col in layout.rollColumns) {
                val cx = col.first().cx * pageW
                val halfBox = (col.first().radius * pageW) * 1.12f
                val wRect = RectF(cx - halfBox, writeBoxTop, cx + halfBox, writeBoxBot)
                canvas.drawRect(wRect, paints.fillSoftTint)
                canvas.drawRect(wRect, paints.borderPaint)
                col.forEachIndexed { digit, slot ->
                    drawLabeledBubble(canvas, slot.cx * pageW, slot.cy * pageH, slot.radius * pageW, digit.toString(), paints, maxLabelSp = 6.8f)
                }
            }
        }

        // Full A4 Question Bubble Grid — always use max row Y across all columns so 75Q/90Q fit cleanly inside border
        val gridTop = (layout.candidateSectionBottomY + (if (ultraCompact200) 0.005f else 0.008f)) * pageH
        val maxBubbleBottom = layout.questionRows.maxOfOrNull { row ->
            row.bubbles.first().let { it.cy * pageH + it.radius * pageW }
        }
        val gridBot = (maxBubbleBottom?.plus(if (ultraCompact200) 4.5f else 7.5f) ?: (0.905f * pageH))
            .coerceAtMost(0.924f * pageH)
        val gridLeft = 0.050f * pageW
        val gridRight = 0.950f * pageW
        canvas.drawRect(gridLeft, gridTop, gridRight, gridBot, paints.borderPaint)

        val firstRow = layout.questionRows.firstOrNull()
        val headerStripH = if (firstRow != null) {
            val rowTopY = firstRow.bubbles.first().cy * pageH - firstRow.bubbles.first().radius * pageW
            (rowTopY - gridTop - 1.8f).coerceIn(7.2f, 9.8f)
        } else 9.0f
        canvas.drawRect(gridLeft, gridTop, gridRight, gridTop + headerStripH, paints.fillAccent)

        val gridColW = (0.945f - 0.055f) * pageW / layout.columnCount
        val numOffset = 0.195f
        val colHdrTextP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = (headerStripH * 0.68f).coerceIn(5.2f, 6.8f)
        }
        for (c in 0 until layout.columnCount) {
            val colStartX = (0.055f * pageW) + c * gridColW
            if (c > 0) {
                canvas.drawLine(colStartX, gridTop, colStartX, gridBot, paints.thinGrayPaint)
            }
            val hdrRow = layout.questionRows.getOrNull(c * layout.rowsPerColumn)
            if (hdrRow != null) {
                colHdrTextP.textAlign = Paint.Align.RIGHT
                canvas.drawText("Q.", colStartX + gridColW * numOffset, gridTop + headerStripH - 1.8f, colHdrTextP)
                colHdrTextP.textAlign = Paint.Align.CENTER
                hdrRow.bubbles.forEachIndexed { optIdx, slot ->
                    canvas.drawText(('A' + optIdx).toString(), slot.cx * pageW, gridTop + headerStripH - 1.8f, colHdrTextP)
                }
            }
        }

        drawQuestionRowsGrid(canvas, pageW, pageH, 0.055f * pageW, gridColW, numOffset, layout, paints)

        // Footer Signatures
        val sigLineY = (gridBot + 16f).coerceAtMost(0.942f * pageH)
        val sigTextY = sigLineY + 7.5f
        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.4f
            textAlign = Paint.Align.CENTER
        }
        val sigBorderP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 1.0f
        }
        canvas.drawLine(0.24f * pageW, sigLineY, 0.43f * pageW, sigLineY, sigBorderP)
        canvas.drawText("SIGNATURE OF CANDIDATE", 0.335f * pageW, sigTextY, sigPaint)
        canvas.drawLine(0.46f * pageW, sigLineY, 0.65f * pageW, sigLineY, sigBorderP)
        canvas.drawText("SIGNATURE OF INVIGILATOR", 0.555f * pageW, sigTextY, sigPaint)
        val brandFootP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.6f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("SCANSCORE FREE", 0.75f * pageW, sigLineY - 2f, brandFootP)
        brandFootP.textSize = 5.9f
        canvas.drawText("Offline A4 OMR", 0.75f * pageW, sigTextY, brandFootP)
    }

    private fun drawFiducialMarkers(
        canvas: Canvas,
        sheetW: Float,
        sheetH: Float,
        layout: OmrTemplateLayout,
        fillBlack: Paint
    ) {
        val cHalf = (layout.cornerSize * sheetW) * 0.5f
        listOf(layout.cornerTL, layout.cornerTR, layout.cornerBR, layout.cornerBL).forEach { c ->
            val cx = c.x * sheetW
            val cy = c.y * sheetH
            canvas.drawRect(cx - cHalf, cy - cHalf, cx + cHalf, cy + cHalf, fillBlack)
        }
        canvas.drawCircle(
            layout.orientationDotBR.x * sheetW,
            layout.orientationDotBR.y * sheetH,
            layout.orientationDotRadius * sheetW,
            fillBlack
        )
    }

    private fun drawHeaderCard(
        canvas: Canvas,
        hdrTop: Float,
        hdrBot: Float,
        hdrLeft: Float,
        hdrRight: Float,
        exam: ExamConfig,
        workspace: WorkspaceEntity?,
        paints: SheetPaints,
        compact: Boolean,
        extraTag: String
    ) {
        val hdrH = hdrBot - hdrTop
        val brandSplitX = hdrLeft + (hdrRight - hdrLeft) * 0.54f
        val marksW = if (compact) 44f else 52f
        val marksLeft = hdrRight - marksW

        val brandRect = RectF(hdrLeft, hdrTop, brandSplitX - 4f, hdrBot)
        canvas.drawRect(brandRect, paints.borderPaint)

        val logoPad = if (compact) 3.5f else 4.5f
        val logoSize = (hdrH - logoPad * 2f).coerceIn(22f, 44f)
        val logoRect = RectF(
            brandRect.left + logoPad,
            brandRect.centerY() - logoSize * 0.5f,
            brandRect.left + logoPad + logoSize,
            brandRect.centerY() + logoSize * 0.5f
        )
        drawCoachingLogo(canvas, workspace, logoRect, paints.accentColor)

        val orgName = workspace?.takeIf { it.isOrganisation && it.name.isNotBlank() }?.name
            ?: "SCANSCORE FREE OMR"

        val textAreaLeft = logoRect.right + 6.5f
        val textAreaWidth = (brandRect.right - textAreaLeft - 4.5f).toInt().coerceAtLeast(60)
        val subtitleReserve = if (compact) 11.5f else 20.5f
        val maxNameHeight = (hdrH - subtitleReserve - if (compact) 5f else 8f).coerceAtLeast(16f)

        val orgTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paints.accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxStartSize = if (compact) 15.0f else 19.0f
        var chosenSize = maxStartSize
        var staticLayout: StaticLayout? = null
        while (chosenSize >= 9.0f) {
            orgTextPaint.textSize = chosenSize
            val candidate = StaticLayout.Builder
                .obtain(orgName, 0, orgName.length, orgTextPaint, textAreaWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2)
                .setLineSpacing(0f, 0.94f)
                .build()
            staticLayout = candidate
            if (candidate.height <= maxNameHeight) break
            chosenSize -= 0.5f
        }
        val finalLayout = staticLayout ?: StaticLayout.Builder
            .obtain(orgName, 0, orgName.length, orgTextPaint.apply { textSize = 9.0f }, textAreaWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .build()

        val nameTopY = brandRect.top + if (compact) 3.5f else 5.5f
        canvas.save()
        canvas.translate(textAreaLeft, nameTopY)
        finalLayout.draw(canvas)
        val orgTextBottom = finalLayout.height.toFloat()
        canvas.restore()

        val subtitleY = (nameTopY + orgTextBottom + if (compact) 7.0f else 10.5f)
            .coerceAtMost(brandRect.bottom - (if (compact) 3.5f else 11.5f))
        val subBannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paints.accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (compact) 6.5f else 8.0f
        }
        canvas.drawText("OMR ANSWER SHEET", textAreaLeft, subtitleY, subBannerPaint)

        if (!compact) {
            val docLineY = (subtitleY + 9.2f).coerceAtMost(brandRect.bottom - 2.8f)
            val docHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 6.5f
            }
            canvas.drawLine(textAreaLeft, subtitleY + 1.8f, brandRect.right - 6f, subtitleY + 1.8f, paints.thinGrayPaint)
            canvas.drawText("OFFICIAL DOCUMENT · SCANSCORE FREE", textAreaLeft, docLineY, docHintPaint)
        }

        // Metadata Card
        val metaRect = RectF(brandSplitX, hdrTop, marksLeft - 4f, hdrBot)
        canvas.drawRect(metaRect, paints.borderPaint)
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
        val metaRows = listOf(
            "EXAM:" to exam.title.take(19),
            "QUESTIONS:" to "${exam.questionCount} (${exam.optionCount} Opt)",
            "SUBJECT:" to exam.subject.take(17),
            "DATE / INFO:" to if (extraTag.isNotBlank()) "$dateStr • $extraTag" else dateStr
        )
        val metaRowStep = hdrH / 4.2f
        metaRows.forEachIndexed { idx, (lbl, value) ->
            val y = metaRect.top + metaRowStep * (idx + 0.85f)
            canvas.drawText(lbl, metaRect.left + 5f, y, paints.metaLabelPaint)
            paints.metaValPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(value, metaRect.right - 5f, y, paints.metaValPaint)
            paints.metaValPaint.textAlign = Paint.Align.LEFT
        }

        // Marks Box
        val marksRect = RectF(marksLeft, hdrTop, hdrRight, hdrBot)
        canvas.drawRect(marksRect, paints.borderPaint)
        val marksBarH = if (compact) 10.5f else 13f
        canvas.drawRect(marksRect.left, marksRect.top, marksRect.right, marksRect.top + marksBarH, paints.fillAccent)
        paints.subHeaderPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("MARKS", marksRect.centerX(), marksRect.top + marksBarH - 2.3f, paints.subHeaderPaint)
        paints.subHeaderPaint.textAlign = Paint.Align.LEFT
    }

    private fun drawQuestionRowsGrid(
        canvas: Canvas,
        sheetW: Float,
        sheetH: Float,
        gridStartX: Float,
        gridColW: Float,
        numOffset: Float,
        layout: OmrTemplateLayout,
        paints: SheetPaints
    ) {
        val colDivLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            style = Paint.Style.STROKE
            strokeWidth = 0.80f
        }
        val qNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        for (row in layout.questionRows) {
            val firstBubble = row.bubbles.first()
            val r = firstBubble.radius * sheetW
            val qTextSize = (r * 1.42f).coerceIn(5.6f, 9.2f)
            qNumPaint.textSize = qTextSize

            val colIdx = (row.questionNumber - 1) / layout.rowsPerColumn
            val rowInCol = (row.questionNumber - 1) % layout.rowsPerColumn
            val colStartX = gridStartX + colIdx * gridColW
            val numX = colStartX + gridColW * numOffset
            val cy = firstBubble.cy * sheetH

            canvas.drawText("${row.questionNumber}.", numX, cy + qTextSize * 0.35f, qNumPaint)

            row.bubbles.forEachIndexed { optIdx, slot ->
                drawLabeledBubble(canvas, slot.cx * sheetW, slot.cy * sheetH, r, ('A' + optIdx).toString(), paints, maxLabelSp = 7.0f)
            }

            if (rowInCol % 5 == 4 && rowInCol + 1 < layout.rowsPerColumn && row.questionNumber < layout.spec.questionCount) {
                val nextCy = layout.questionRows.getOrNull(row.questionNumber)?.bubbles?.firstOrNull()?.cy?.times(sheetH)
                if (nextCy != null) {
                    val divY = (cy + nextCy) * 0.5f
                    canvas.drawLine(colStartX + 4f, divY, colStartX + gridColW - 4f, divY, colDivLight)
                }
            }
        }
    }

    private fun drawLabeledBubble(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        label: String,
        paints: SheetPaints,
        maxLabelSp: Float
    ) {
        // Scale stroke & centered glyph proportionally so 50Q/100Q/200Q stay dark yet keep a crisp white moat
        paints.bubbleStroke.strokeWidth = (radius * 0.165f).coerceIn(0.85f, 1.35f)
        canvas.drawCircle(cx, cy, radius, paints.bubbleStroke)
        val capLabel = minOf(maxLabelSp, 5.8f)
        paints.bubbleLabelPaint.textSize = (radius * 0.66f).coerceIn(3.0f, capLabel)
        canvas.drawText(label, cx, cy + paints.bubbleLabelPaint.textSize * 0.35f, paints.bubbleLabelPaint)
    }

    private fun resolveAccentColor(workspace: WorkspaceEntity?): Int {
        if (workspace == null || !workspace.isOrganisation) return DEFAULT_OMR_ROYAL_BLUE
        val hex = workspace.accentColorHex.toInt()
        val chosen = if (hex == 0xFF154738.toInt()) DEFAULT_OMR_ROYAL_BLUE else hex
        return darkenForPrint(chosen, 0.86f)
    }

    private fun darkenForPrint(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun tintColor(base: Int, whiteMix: Float): Int {
        val r = (Color.red(base) + (255 - Color.red(base)) * whiteMix).toInt().coerceIn(0, 255)
        val g = (Color.green(base) + (255 - Color.green(base)) * whiteMix).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) + (255 - Color.blue(base)) * whiteMix).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun drawCoachingLogo(canvas: Canvas, workspace: WorkspaceEntity?, dst: RectF, accentColor: Int) {
        val pathStr = workspace?.logoPath
        if (!pathStr.isNullOrBlank()) {
            val file = File(pathStr)
            if (file.exists()) {
                val drawn = runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false
                    var sample = 1
                    val rawMax = maxOf(bounds.outWidth, bounds.outHeight)
                    while (rawMax / (sample * 2) >= 512) sample *= 2
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching false
                    var cropped: Bitmap? = null
                    val saveCount = canvas.save()
                    try {
                        val side = minOf(bmp.width, bmp.height)
                        if (side <= 0) return@runCatching false
                        val clipPath = Path().apply { addOval(dst, Path.Direction.CW) }
                        canvas.clipPath(clipPath)
                        val srcX = (bmp.width - side) / 2
                        val srcY = (bmp.height - side) / 2
                        cropped = Bitmap.createBitmap(bmp, srcX, srcY, side, side)
                        canvas.drawBitmap(cropped, null, dst, null)
                        true
                    } finally {
                        canvas.restoreToCount(saveCount)
                        if (cropped != null && cropped !== bmp && !cropped.isRecycled) cropped.recycle()
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }.getOrDefault(false)
                if (drawn) {
                    val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = accentColor; style = Paint.Style.STROKE; strokeWidth = 1.35f
                    }
                    canvas.drawOval(dst, ringP)
                    return
                }
            }
        }

        val fillCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintColor(accentColor, 0.88f) }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor; style = Paint.Style.STROKE; strokeWidth = 1.4f
        }
        val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        canvas.drawOval(dst, fillCircle)
        canvas.drawOval(dst, ring)
        val cx = dst.centerX()
        val cy = dst.centerY()
        val s = dst.width() * 0.14f
        canvas.drawCircle(cx - s * 1.1f, cy - s * 0.9f, s * 0.65f, dotFill)
        canvas.drawCircle(cx + s * 1.1f, cy - s * 0.9f, s * 0.65f, ring)
        canvas.drawCircle(cx - s * 1.1f, cy + s * 0.9f, s * 0.65f, ring)
        canvas.drawCircle(cx + s * 1.1f, cy + s * 0.9f, s * 0.65f, dotFill)
    }

    private fun drawRegistrationFrame(
        canvas: Canvas,
        sheetW: Float,
        sheetH: Float,
        fTopFrac: Float,
        fBotFrac: Float,
        railTopFrac: Float,
        railBotFrac: Float,
        blackPaint: Paint,
        halfSheet: Boolean = false
    ) {
        val fL = (if (halfSheet) 0.008f else 0.012f) * sheetW
        val fT = fTopFrac * sheetH
        val fR = (if (halfSheet) 0.992f else 0.988f) * sheetW
        val fB = fBotFrac * sheetH
        val arm = 0.068f * sheetW
        val thick = if (halfSheet) 3.4f else 4.0f

        canvas.drawRect(fL, fT, fL + arm, fT + thick, blackPaint)
        canvas.drawRect(fL, fT, fL + thick, fT + arm, blackPaint)
        canvas.drawRect(fR - arm, fT, fR, fT + thick, blackPaint)
        canvas.drawRect(fR - thick, fT, fR, fT + arm, blackPaint)
        canvas.drawRect(fR - arm, fB - thick, fR, fB, blackPaint)
        canvas.drawRect(fR - thick, fB - arm, fR, fB, blackPaint)
        canvas.drawRect(fL, fB - thick, fL + arm, fB, blackPaint)
        canvas.drawRect(fL, fB - arm, fL + thick, fB, blackPaint)

        val tickW = if (halfSheet) 7.4f else 8.4f
        val tickH = if (halfSheet) 4.1f else 4.7f
        var fx = 0.135f
        while (fx <= 0.845f) {
            val x = fx * sheetW
            canvas.drawRect(x, railTopFrac * sheetH, x + tickW, railTopFrac * sheetH + tickH, blackPaint)
            canvas.drawRect(x, railBotFrac * sheetH - tickH, x + tickW, railBotFrac * sheetH, blackPaint)
            fx += 0.048f
        }
        var fy = if (halfSheet) 0.145f else 0.14f
        val fyMax = if (halfSheet) 0.835f else 0.85f
        while (fy <= fyMax) {
            val y = fy * sheetH
            canvas.drawRect((if (halfSheet) 0.010f else 0.015f) * sheetW, y, (if (halfSheet) 0.010f else 0.015f) * sheetW + tickH, y + tickW, blackPaint)
            canvas.drawRect((if (halfSheet) 0.990f else 0.985f) * sheetW - tickH, y, (if (halfSheet) 0.990f else 0.985f) * sheetW, y + tickW, blackPaint)
            fy += if (halfSheet) 0.072f else 0.036f
        }
    }
}
