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
import android.text.TextUtils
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
        val rollBubbleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isFakeBoldText = true
        }
    }

    internal data class HalfSheetA4Placement(
        val slipScale: Float,
        val slipWidth: Float,
        val slipHeight: Float,
        val offsetX: Float,
        val copy1TopY: Float,
        val copy1BottomY: Float,
        val copy1BottomFrameY: Float,
        val cutLineY: Float,
        val copy2TopY: Float,
        val copy2TopFrameY: Float,
        val copy2BottomY: Float
    ) {
        val boxGapPt: Float get() = copy2TopY - copy1BottomY
        val boundaryGapPt: Float get() = copy2TopFrameY - copy1BottomFrameY
        val copy1CutMarginPt: Float get() = cutLineY - copy1BottomFrameY
        val copy2CutMarginPt: Float get() = copy2TopFrameY - cutLineY
    }

    internal fun computeHalfSheetA4Placement(): HalfSheetA4Placement {
        val pageW = PAGE_W.toFloat()
        val pageH = PAGE_H.toFloat()
        val halfH = pageH * 0.5f
        // Uniform 0.946x scale keeps aspect (595/421) exact while reserving >1 cm clear cutting gutter around midY=421pt
        val slipScale = 0.946f
        val slipW = pageW * slipScale
        val slipH = halfH * slipScale
        val offsetX = (pageW - slipW) * 0.5f
        val outerPadY = 3.0f
        val copy1TopY = outerPadY
        val copy1BottomY = copy1TopY + slipH
        val copy2TopY = pageH - outerPadY - slipH
        val copy2BottomY = pageH - outerPadY
        return HalfSheetA4Placement(
            slipScale = slipScale,
            slipWidth = slipW,
            slipHeight = slipH,
            offsetX = offsetX,
            copy1TopY = copy1TopY,
            copy1BottomY = copy1BottomY,
            copy1BottomFrameY = copy1TopY + 0.986f * slipH,
            cutLineY = halfH,
            copy2TopY = copy2TopY,
            copy2TopFrameY = copy2TopY + 0.014f * slipH,
            copy2BottomY = copy2BottomY
        )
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
                val placement = computeHalfSheetA4Placement()

                // Top Half OMR Slip (Student Copy 1) with >0.85 cm buffer above scissor cut line
                canvas.save()
                canvas.translate(placement.offsetX, placement.copy1TopY)
                canvas.scale(placement.slipScale, placement.slipScale)
                drawHalfOmrSheet(canvas, PAGE_W.toFloat(), halfH, 1, exam, workspace, layout, paints)
                canvas.restore()

                // Dashed Center Scissor Cut Line at y = 421 pt inside >1 cm empty white gutter
                drawCenterCutLine(canvas, PAGE_W.toFloat(), placement.cutLineY)

                // Bottom Half OMR Slip (Student Copy 2) with >0.85 cm buffer below scissor cut line
                canvas.save()
                canvas.translate(placement.offsetX, placement.copy2TopY)
                canvas.scale(placement.slipScale, placement.slipScale)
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

        val label = "✂  CUT HERE (1 CM SAFE MARGIN) — COPY 1 (TOP) / COPY 2 (BOTTOM)  ✂"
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
        drawFittedSingleLineText(
            canvas = canvas,
            text = "STUDENT & ROLL (${spec.rollDigits} DIGITS)",
            x = leftL + 6f,
            y = bodyTop + barH - 2.8f,
            maxWidth = leftR - leftL - 12f,
            paint = paints.subHeaderPaint
        )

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

        // Section divider + Roll label cleanly clear of CLASS box & write-in digit boxes
        val rollSectionDivY = row1Y + 16.5f + fieldH + 3.0f
        canvas.drawLine(leftL + 4f, rollSectionDivY, leftR - 4f, rollSectionDivY, paints.thinGrayPaint.apply { alpha = 75 })
        paints.thinGrayPaint.alpha = 255
        val rollTagP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isFakeBoldText = true
            textSize = 6.2f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "ROLL NUMBER (${spec.rollDigits} DIGITS) · FILL BUBBLES",
            (leftL + leftR) * 0.5f,
            0.336f * sheetH - 3.6f,
            rollTagP
        )

        // Write-in digit boxes + compact framed 0..9 roll grid
        drawRollNumberGrid(
            canvas = canvas,
            sheetW = sheetW,
            sheetH = sheetH,
            rollColumns = layout.rollColumns,
            paints = paints,
            writeBoxTop = 0.336f * sheetH,
            writeBoxBot = 0.376f * sheetH,
            panelLeft = leftL,
            panelRight = leftR,
            bubbleLabelMaxSp = 7.4f,
            isCompact = false
        )

        // Paper Set row at bottom of Left Panel when setCount > 1
        if (layout.setBubbles.isNotEmpty()) {
            val setTop = 0.794f * sheetH
            canvas.drawLine(leftL, setTop, leftR, setTop, paints.borderPaint)
            val setLabelP = Paint(fieldLabelP).apply { textSize = 6.2f }
            canvas.drawText("SET:", leftL + 6f, (setTop + bodyBot) * 0.5f + 2.2f, setLabelP)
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
        drawFittedSingleLineText(
            canvas = canvas,
            text = "STUDENT INFORMATION",
            x = candLeft + 8f,
            y = candTop + barH - 3f,
            maxWidth = midSplitX - candLeft - 16f,
            paint = paints.subHeaderPaint
        )
        paints.subHeaderPaint.textAlign = Paint.Align.CENTER
        drawFittedSingleLineText(
            canvas = canvas,
            text = "ROLL NUMBER · ${exam.rollDigits} DIGITS",
            x = (midSplitX + candRight) * 0.5f,
            y = candTop + barH - 3f,
            maxWidth = candRight - midSplitX - 14f,
            paint = paints.subHeaderPaint
        )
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
        val howAvailH = infoBottom - howTop
        if (howAvailH > 18f) {
            val howRect = RectF(candLeft + 8f, howTop, midSplitX - 10f, infoBottom)
            val creamFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(254, 249, 231) }
            val amberBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(146, 64, 14); style = Paint.Style.STROKE; strokeWidth = 1.05f
            }
            canvas.drawRoundRect(howRect, 3f, 3f, creamFill)
            canvas.drawRoundRect(howRect, 3f, 3f, amberBorder)

            val tightHowBox = ultraCompact200 || howAvailH < 42f
            val howTitleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(120, 53, 15)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (tightHowBox) 6.0f else 7.0f
            }
            val howBodyP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (tightHowBox) 5.4f else 6.1f
            }
            canvas.drawText("HOW TO MARK", howRect.left + 6f, howRect.top + (if (tightHowBox) 7.5f else 9.0f), howTitleP)
            val instructions = if (tightHowBox) {
                listOf("• Fill bubble completely — do not tick or cross", "• Use Blue/Black ball pen • Mark only 1 bubble")
            } else {
                listOf(
                    "• Fill the bubble completely — do not tick or cross it.",
                    "• Mark only one bubble for each question.",
                    "• Use a blue/black ball pen or dark HB pencil.",
                    "• Do not fold the sheet or make stray marks."
                )
            }
            val listTopY = howRect.top + (if (tightHowBox) 13.5f else 17.0f)
            val usableListH = (howRect.bottom - 2.5f - listTopY).coerceAtLeast(6f)
            val lineStep = (usableListH / instructions.size).coerceIn(6.2f, 9.6f)
            val maxTextW = (howRect.width() - 12f).coerceAtLeast(40f)
            instructions.forEachIndexed { idx, line ->
                val ly = listTopY + idx * lineStep
                if (ly <= howRect.bottom - 2.0f) {
                    drawFittedSingleLineText(canvas, line, howRect.left + 6f, ly, maxTextW, howBodyP)
                }
            }
        }

        if (layout.setBubbles.isNotEmpty()) {
            val setTop = candBot - setReserve
            canvas.drawLine(candLeft, setTop, midSplitX, setTop, paints.borderPaint)
            val setLblP = Paint(fieldLabelPaint).apply { textSize = 6.4f }
            canvas.drawText("SET:", candLeft + 6f, (setTop + candBot) * 0.5f + 2.2f, setLblP)
            layout.setBubbles.forEachIndexed { idx, slot ->
                drawLabeledBubble(canvas, slot.cx * pageW, slot.cy * pageH, slot.radius * pageW, ('A' + idx).toString(), paints, maxLabelSp = 7.0f)
            }
        }

        val firstRollCol = layout.rollColumns.firstOrNull()
        if (firstRollCol != null) {
            val firstBubbleTop = (firstRollCol.first().cy * pageH) - (firstRollCol.first().radius * pageW)
            val writeBoxTop = candTop + barH + 3f
            val writeBoxBot = (firstBubbleTop - 3f).coerceAtLeast(writeBoxTop + 9f)
            drawRollNumberGrid(
                canvas = canvas,
                sheetW = pageW,
                sheetH = pageH,
                rollColumns = layout.rollColumns,
                paints = paints,
                writeBoxTop = writeBoxTop,
                writeBoxBot = writeBoxBot,
                panelLeft = midSplitX,
                panelRight = candRight,
                bubbleLabelMaxSp = 7.4f,
                isCompact = ultraCompact200
            )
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
        val topPad = if (compact) 3.0f else 4.5f
        val maxNameHeight = (hdrH - subtitleReserve - topPad - 2.0f).coerceAtLeast(15f)

        val orgTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paints.accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxStartSize = if (compact) 15.0f else 19.0f
        var chosenSize = maxStartSize
        var staticLayout: StaticLayout? = null
        while (chosenSize >= 7.5f) {
            orgTextPaint.textSize = chosenSize
            val candidate = StaticLayout.Builder
                .obtain(orgName, 0, orgName.length, orgTextPaint, textAreaWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(0f, 0.92f)
                .build()
            staticLayout = candidate
            if (candidate.height <= maxNameHeight) break
            chosenSize -= 0.5f
        }
        val finalLayout = staticLayout ?: StaticLayout.Builder
            .obtain(orgName, 0, orgName.length, orgTextPaint.apply { textSize = 7.5f }, textAreaWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        val nameTopY = brandRect.top + topPad
        canvas.save()
        canvas.translate(textAreaLeft, nameTopY)
        finalLayout.draw(canvas)
        val orgTextBottom = finalLayout.height.toFloat()
        canvas.restore()

        val minSubY = nameTopY + orgTextBottom + (if (compact) 6.5f else 9.0f)
        val maxSubY = brandRect.bottom - (if (compact) 3.2f else 11.2f)
        val subtitleY = minSubY.coerceAtMost(maxSubY)
        val subBannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paints.accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (compact) 6.3f else 7.8f
        }
        canvas.drawText("OMR ANSWER SHEET", textAreaLeft, subtitleY, subBannerPaint)

        if (!compact) {
            val docLineY = (subtitleY + 8.8f).coerceAtMost(brandRect.bottom - 2.6f)
            val docHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 6.3f
            }
            canvas.drawLine(textAreaLeft, subtitleY + 1.6f, brandRect.right - 6f, subtitleY + 1.6f, paints.thinGrayPaint)
            drawFittedSingleLineText(canvas, "OFFICIAL DOCUMENT · SCANSCORE FREE", textAreaLeft, docLineY, textAreaWidth.toFloat(), docHintPaint)
        }

        // Metadata Card with guaranteed non-overlapping label + ellipsized value
        val metaRect = RectF(brandSplitX, hdrTop, marksLeft - 4f, hdrBot)
        canvas.drawRect(metaRect, paints.borderPaint)
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
        val metaRows = listOf(
            "EXAM:" to exam.title,
            "QUESTIONS:" to "${exam.questionCount} (${exam.optionCount} Opt)",
            "SUBJECT:" to exam.subject,
            "DATE / INFO:" to if (extraTag.isNotBlank()) "$dateStr • $extraTag" else dateStr
        )
        val metaRowStep = hdrH / 4.2f
        val valTp = TextPaint(paints.metaValPaint)
        metaRows.forEachIndexed { idx, (lbl, value) ->
            val y = metaRect.top + metaRowStep * (idx + 0.85f)
            canvas.drawText(lbl, metaRect.left + 5f, y, paints.metaLabelPaint)
            val lblW = paints.metaLabelPaint.measureText(lbl)
            val availValW = (metaRect.right - 5f - (metaRect.left + 5f + lblW + 5f)).coerceAtLeast(28f)
            val safeVal = TextUtils.ellipsize(value, valTp, availValW, TextUtils.TruncateAt.END).toString()
            paints.metaValPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(safeVal, metaRect.right - 5f, y, paints.metaValPaint)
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
            val colIdx = (row.questionNumber - 1) / layout.rowsPerColumn
            val rowInCol = (row.questionNumber - 1) % layout.rowsPerColumn
            val colStartX = gridStartX + colIdx * gridColW
            val numX = colStartX + gridColW * numOffset
            val cy = firstBubble.cy * sheetH
            val qStr = "${row.questionNumber}."

            var qTextSize = (r * 1.24f).coerceIn(5.2f, 8.2f)
            val maxNumW = (numX - colStartX - 3.5f).coerceAtLeast(10f)
            qNumPaint.textSize = qTextSize
            while (qTextSize > 4.6f && qNumPaint.measureText(qStr) > maxNumW) {
                qTextSize -= 0.3f
                qNumPaint.textSize = qTextSize
            }

            canvas.drawText(qStr, numX, cy + qTextSize * 0.35f, qNumPaint)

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

    /**
     * Draws write-in digit boxes, centered bubble columns, subtle vertical column guides, and
     * clear outer digit hints (0..9) for 2..8 roll digits cleanly without entering bubble quiet zones.
     */
    private fun drawRollNumberGrid(
        canvas: Canvas,
        sheetW: Float,
        sheetH: Float,
        rollColumns: List<List<com.freeomr.scanscore.domain.model.BubbleSlot>>,
        paints: SheetPaints,
        writeBoxTop: Float,
        writeBoxBot: Float,
        panelLeft: Float,
        panelRight: Float,
        bubbleLabelMaxSp: Float,
        isCompact: Boolean
    ) {
        val firstCol = rollColumns.firstOrNull() ?: return
        val r = firstCol.first().radius * sheetW
        val colStep = if (rollColumns.size >= 2) {
            rollColumns[1].first().cx * sheetW - rollColumns[0].first().cx * sheetW
        } else {
            minOf((panelRight - panelLeft) * 0.45f, 40f)
        }
        val gridLeft = (rollColumns.first().first().cx * sheetW - colStep * 0.5f).coerceAtLeast(panelLeft + 3f)
        val gridRight = (rollColumns.last().first().cx * sheetW + colStep * 0.5f).coerceAtMost(panelRight - 3f)
        val bubbleGridTop = writeBoxBot + 1.5f
        val bubbleGridBot = (firstCol.last().cy * sheetH + r + (if (isCompact) 1.8f else 2.5f))

        // Clean framed sub-box + column guide dividers around grouped Roll grids (especially crisp for 2-3 digits)
        val colGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paints.accentColor
            alpha = if (rollColumns.size < 4) 150 else 85
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        }
        if (rollColumns.size < 4) {
            val gridFrame = RectF(gridLeft, bubbleGridTop, gridRight, bubbleGridBot)
            canvas.drawRoundRect(gridFrame, 2.5f, 2.5f, colGuidePaint)
        }
        for (i in 1 until rollColumns.size) {
            val divX = (rollColumns[i - 1].first().cx + rollColumns[i].first().cx) * 0.5f * sheetW
            canvas.drawLine(divX, writeBoxTop, divX, bubbleGridBot - 1f, colGuidePaint)
        }

        // Bold 0..9 digit hints along the left margin whenever safe clearance exists (outside bubble quiet zones)
        val firstBubbleLeft = rollColumns.first().first().cx * sheetW - r
        val safeLeftBound = panelLeft + 2.5f
        val availHintWidth = (firstBubbleLeft - r * 0.40f) - safeLeftBound
        if (availHintWidth >= 7.0f) {
            val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                alpha = 255
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isFakeBoldText = true
                textSize = (r * 1.15f).coerceIn(5.2f, 7.8f)
                textAlign = Paint.Align.RIGHT
            }
            while (hintPaint.textSize > 4.6f && hintPaint.measureText("8") > availHintWidth - 1.5f) {
                hintPaint.textSize -= 0.3f
            }
            val hx = minOf(gridLeft - 2.5f, firstBubbleLeft - r * 0.42f).coerceAtLeast(safeLeftBound + hintPaint.measureText("8"))
            if (hx < firstBubbleLeft - r * 0.25f) {
                firstCol.forEachIndexed { digit, slot ->
                    canvas.drawText("$digit", hx, slot.cy * sheetH + hintPaint.textSize * 0.35f, hintPaint)
                }
            }
        }

        val halfBox = minOf(colStep * 0.37f, maxOf(r * 1.25f, if (isCompact) 7.5f else 9.5f))
        rollColumns.forEach { col ->
            val cx = col.first().cx * sheetW
            val wRect = RectF(cx - halfBox, writeBoxTop, cx + halfBox, writeBoxBot)
            canvas.drawRect(wRect, paints.fillSoftTint)
            canvas.drawRect(wRect, paints.borderPaint)
            col.forEachIndexed { digit, slot ->
                drawLabeledBubble(
                    canvas = canvas,
                    cx = slot.cx * sheetW,
                    cy = slot.cy * sheetH,
                    radius = r,
                    label = digit.toString(),
                    paints = paints,
                    maxLabelSp = bubbleLabelMaxSp,
                    isRollDigit = true
                )
            }
        }
    }

    private fun drawFittedSingleLineText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float,
        paint: Paint
    ) {
        if (text.isEmpty() || maxWidth <= 8f) return
        val tp = TextPaint(paint)
        val origSize = tp.textSize
        while (tp.textSize > 4.8f && tp.measureText(text) > maxWidth) {
            tp.textSize -= 0.4f
        }
        val trimmed = TextUtils.ellipsize(text, tp, maxWidth, TextUtils.TruncateAt.END).toString()
        canvas.drawText(trimmed, x, y, tp)
        tp.textSize = origSize
    }

    private fun drawLabeledBubble(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        label: String,
        paints: SheetPaints,
        maxLabelSp: Float,
        isRollDigit: Boolean = false
    ) {
        // Scale stroke & centered glyph proportionally so 50Q/100Q/200Q stay dark yet keep a crisp white moat
        paints.bubbleStroke.strokeWidth = (radius * 0.165f).coerceIn(0.85f, 1.35f)
        canvas.drawCircle(cx, cy, radius, paints.bubbleStroke)
        val labelPaint = if (isRollDigit) paints.rollBubbleLabelPaint else paints.bubbleLabelPaint
        if (isRollDigit) {
            val capRoll = minOf(maxLabelSp, 7.6f)
            labelPaint.textSize = (radius * 0.94f).coerceIn(4.2f, capRoll)
        } else {
            val capLabel = minOf(maxLabelSp, 5.8f)
            labelPaint.textSize = (radius * 0.66f).coerceIn(3.0f, capLabel)
        }
        canvas.drawText(label, cx, cy + labelPaint.textSize * 0.35f, labelPaint)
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
