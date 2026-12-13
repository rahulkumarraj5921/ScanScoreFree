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
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.omr.OmrTemplateGeometry
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders print-ready A4 (595 x 842 pt) OMR answer sheets modeled on DOC-20261211-WA0025.pdf
 * with dynamic space compression for 50, 100, 150, and 200 objective questions.
 */
object OmrPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842

    // Royal Blue default matching DOC-20261211-WA0025.pdf
    private const val DEFAULT_OMR_ROYAL_BLUE = 0xFF1557A0.toInt()

    fun generateOmrSheetPdf(
        context: Context,
        exam: ExamConfig,
        workspace: WorkspaceEntity?
    ): File {
        val spec = exam.toTemplateSpec()
        val layout = OmrTemplateGeometry.computeLayout(spec)
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val accentColor = resolveAccentColor(workspace)
        val softTintColor = tintColor(accentColor, 0.90f)
        val borderColor = accentColor

        val compact150 = spec.questionCount > 100
        val ultraCompact200 = spec.questionCount > 150

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
        }
        val thinGrayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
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
            textSize = if (ultraCompact200) 7.4f else 8.4f
        }
        val metaLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 6.8f else 7.8f
        }
        val metaValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 7.2f else 8.2f
        }
        val bubbleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            style = Paint.Style.STROKE
            strokeWidth = if (ultraCompact200) 0.85f else 1.05f
        }
        val bubbleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(122, 136, 154)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT
        }

        // Pure White Paper
        canvas.drawColor(Color.WHITE)

        // Outer Registration L-Brackets + Timing Rails (preserving corner quiet zones!)
        drawRegistrationFrame(canvas, fillBlack)

        // 4 Solid Black Corner Fiducial Squares (must have clean white quiet zone!)
        val cHalf = (layout.cornerSize * PAGE_W) * 0.5f
        val corners = listOf(layout.cornerTL, layout.cornerTR, layout.cornerBR, layout.cornerBL)
        for (c in corners) {
            val cx = c.x * PAGE_W
            val cy = c.y * PAGE_H
            canvas.drawRect(cx - cHalf, cy - cHalf, cx + cHalf, cy + cHalf, fillBlack)
        }

        // Bottom-right Asymmetric Orientation Dot
        canvas.drawCircle(
            layout.orientationDotBR.x * PAGE_W,
            layout.orientationDotBR.y * PAGE_H,
            layout.orientationDotRadius * PAGE_W,
            fillBlack
        )

        // ================= HEADER CARD (0.062 .. headerBottomY) =================
        val hdrTop = 0.062f * PAGE_H
        val hdrBot = layout.headerBottomY * PAGE_H
        val hdrLeft = 0.055f * PAGE_W
        val hdrRight = 0.945f * PAGE_W
        val hdrH = hdrBot - hdrTop

        val brandSplitX = hdrLeft + (hdrRight - hdrLeft) * 0.48f
        val marksW = 56f
        val marksLeft = hdrRight - marksW

        // Left Brand Box (Logo + Coaching Name + OMR ANSWER SHEET)
        val brandRect = RectF(hdrLeft, hdrTop, brandSplitX - 4f, hdrBot)
        canvas.drawRect(brandRect, borderPaint)

        val logoPad = 5f
        val logoSize = (hdrH - logoPad * 2f).coerceIn(24f, 44f)
        val logoRect = RectF(
            brandRect.left + logoPad,
            brandRect.centerY() - logoSize * 0.5f,
            brandRect.left + logoPad + logoSize,
            brandRect.centerY() + logoSize * 0.5f
        )
        drawCoachingLogo(canvas, workspace, logoRect, accentColor)

        val orgName = workspace?.takeIf { it.isOrganisation && it.name.isNotBlank() }?.name
            ?: "SCANSCORE FREE OMR"

        val textAreaLeft = logoRect.right + 7f
        val textAreaWidth = (brandRect.right - textAreaLeft - 4f).toInt().coerceAtLeast(60)
        val orgFontSize = when {
            ultraCompact200 -> if (orgName.length > 26) 9.2f else 10.6f
            orgName.length > 32 -> 10.2f
            orgName.length > 22 -> 11.6f
            else -> 13.0f
        }

        val orgTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = orgFontSize
        }
        val staticLayout = StaticLayout.Builder
            .obtain(orgName, 0, orgName.length, orgTextPaint, textAreaWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setLineSpacing(0f, 0.95f)
            .build()

        canvas.save()
        canvas.translate(textAreaLeft, brandRect.top + if (ultraCompact200) 4f else 6f)
        staticLayout.draw(canvas)
        val orgTextBottom = staticLayout.height.toFloat()
        canvas.restore()

        val subtitleY = (brandRect.top + (if (ultraCompact200) 4f else 6f) + orgTextBottom + if (ultraCompact200) 8f else 11f)
            .coerceAtMost(brandRect.bottom - (if (ultraCompact200) 8f else 12f))
        val subBannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 7.2f else 8.2f
        }
        canvas.drawText("OMR ANSWER SHEET", textAreaLeft, subtitleY, subBannerPaint)

        if (!ultraCompact200) {
            val docLineY = (subtitleY + 9.5f).coerceAtMost(brandRect.bottom - 3f)
            val docHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.GRAY
                textSize = 6.5f
            }
            canvas.drawLine(textAreaLeft, subtitleY + 2f, brandRect.right - 6f, subtitleY + 2f, thinGrayPaint)
            canvas.drawText("OFFICIAL DOCUMENT · SCANSCORE FREE", textAreaLeft, docLineY, docHintPaint)
        }

        // Middle Metadata Box (EXAM, QUESTIONS, SUBJECT, DATE)
        val metaRect = RectF(brandSplitX, hdrTop, marksLeft - 4f, hdrBot)
        canvas.drawRect(metaRect, borderPaint)

        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
        val metaRows = listOf(
            "EXAM:" to exam.title.take(26),
            "QUESTIONS:" to "${exam.questionCount} (${exam.optionCount} Opt)",
            "SUBJECT:" to exam.subject.take(22),
            "DATE / CLASS:" to "${dateStr}${if (exam.className.isNotBlank()) " • ${exam.className.take(10)}" else ""}"
        )
        val metaRowStep = hdrH / 4.2f
        metaRows.forEachIndexed { idx, (lbl, value) ->
            val y = metaRect.top + metaRowStep * (idx + 0.85f)
            canvas.drawText(lbl, metaRect.left + 6f, y, metaLabelPaint)
            metaValPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(value, metaRect.right - 6f, y, metaValPaint)
            metaValPaint.textAlign = Paint.Align.LEFT
        }

        // Right MARKS Box
        val marksRect = RectF(marksLeft, hdrTop, hdrRight, hdrBot)
        canvas.drawRect(marksRect, borderPaint)
        val marksBarH = if (ultraCompact200) 11f else 13f
        canvas.drawRect(marksRect.left, marksRect.top, marksRect.right, marksRect.top + marksBarH, fillAccent)
        subHeaderPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("MARKS", marksRect.centerX(), marksRect.top + marksBarH - 2.5f, subHeaderPaint)
        subHeaderPaint.textAlign = Paint.Align.LEFT

        // ================= STUDENT INFO & ROLL NUMBER BOX =================
        val candTop = (layout.headerBottomY + 0.008f) * PAGE_H
        val candBot = layout.candidateSectionBottomY * PAGE_H
        val candLeft = hdrLeft
        val candRight = hdrRight
        val midSplitX = 0.505f * PAGE_W
        val barH = if (ultraCompact200) 12f else 14f

        // Unified outer card + top header bar
        canvas.drawRect(candLeft, candTop, candRight, candBot, borderPaint)
        canvas.drawRect(candLeft, candTop, candRight, candTop + barH, fillAccent)
        canvas.drawLine(midSplitX, candTop, midSplitX, candBot, borderPaint)

        canvas.drawText("STUDENT INFORMATION", candLeft + 8f, candTop + barH - 3f, subHeaderPaint)
        subHeaderPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            "ROLL NUMBER · UP TO ${exam.rollDigits} DIGITS",
            (midSplitX + candRight) * 0.5f,
            candTop + barH - 3f,
            subHeaderPaint
        )
        subHeaderPaint.textAlign = Paint.Align.LEFT

        // Left side: NAME, CLASS, ROLL NO shaded boxes + HOW TO MARK + optional PAPER SET
        val infoTop = candTop + barH + (if (ultraCompact200) 4f else 7f)
        val setReserve = if (layout.setBubbles.isNotEmpty()) {
            (if (ultraCompact200) 0.042f else 0.056f) * PAGE_H
        } else 0f
        val infoBottom = candBot - setReserve - 4f
        val infoH = (infoBottom - infoTop).coerceAtLeast(40f)

        val fieldCount = if (ultraCompact200) 2 else 3
        val fieldLabels = if (ultraCompact200) listOf("NAME", "CLASS / ROLL") else listOf("NAME", "CLASS", "ROLL NO")
        val fieldH = (infoH * (if (ultraCompact200) 0.19f else 0.14f)).coerceIn(10f, 16f)
        val fieldGap = if (ultraCompact200) 3.5f else 5.5f
        val fieldLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (ultraCompact200) 6.5f else 7.3f
        }

        var curY = infoTop
        for (i in 0 until fieldCount) {
            canvas.drawText(fieldLabels[i], candLeft + 8f, curY + fieldH * 0.72f, fieldLabelPaint)
            val boxRect = RectF(candLeft + 68f, curY, midSplitX - 10f, curY + fieldH)
            canvas.drawRect(boxRect, fillSoftTint)
            canvas.drawRect(boxRect, thinGrayPaint)
            curY += fieldH + fieldGap
        }

        // HOW TO MARK inner box
        val howTop = curY + (if (ultraCompact200) 1f else 3f)
        if (infoBottom - howTop > 18f) {
            val howRect = RectF(candLeft + 8f, howTop, midSplitX - 10f, infoBottom)
            val creamFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 251, 235) }
            val amberBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(217, 119, 6); style = Paint.Style.STROKE; strokeWidth = 0.75f
            }
            canvas.drawRoundRect(howRect, 3f, 3f, creamFill)
            canvas.drawRoundRect(howRect, 3f, 3f, amberBorder)

            val howTitleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(180, 83, 9)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (ultraCompact200) 6.0f else 6.8f
            }
            val howBodyP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(71, 85, 105)
                textSize = if (ultraCompact200) 5.5f else 6.4f
            }
            canvas.drawText("HOW TO MARK", howRect.left + 6f, howRect.top + 9f, howTitleP)
            val instructions = if (ultraCompact200) {
                listOf(
                    "• Fill bubble completely — do not tick or cross",
                    "• Use Blue/Black ball pen • Mark only 1 bubble"
                )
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
                if (ly < howRect.bottom - 2f) {
                    canvas.drawText(line, howRect.left + 6f, ly, howBodyP)
                }
            }
        }

        // Paper Set Bubbles at bottom of left box
        if (layout.setBubbles.isNotEmpty()) {
            val setTop = candBot - setReserve
            canvas.drawLine(candLeft, setTop, midSplitX, setTop, borderPaint)
            canvas.drawText("SET:", candLeft + 8f, setTop + 10f, fieldLabelPaint)
            layout.setBubbles.forEachIndexed { idx, slot ->
                val bx = slot.cx * PAGE_W
                val by = slot.cy * PAGE_H
                val r = slot.radius * PAGE_W
                canvas.drawCircle(bx, by, r, bubbleStroke)
                bubbleLabelPaint.textSize = (r * 0.96f).coerceIn(4.6f, 7.6f)
                canvas.drawText(('A' + idx).toString(), bx, by + bubbleLabelPaint.textSize * 0.36f, bubbleLabelPaint)
            }
        }

        // Right side: Roll Number write-in shaded boxes + 0..9 black bubbles
        val firstRollCol = layout.rollColumns.firstOrNull()
        if (firstRollCol != null) {
            val firstBubbleTop = (firstRollCol.first().cy * PAGE_H) - (firstRollCol.first().radius * PAGE_W)
            val writeBoxTop = candTop + barH + 3f
            val writeBoxBot = (firstBubbleTop - 3f).coerceAtLeast(writeBoxTop + 9f)
            for (col in layout.rollColumns) {
                val cx = col.first().cx * PAGE_W
                val halfBox = (col.first().radius * PAGE_W) * 1.12f
                val wRect = RectF(cx - halfBox, writeBoxTop, cx + halfBox, writeBoxBot)
                canvas.drawRect(wRect, fillSoftTint)
                canvas.drawRect(wRect, borderPaint)
                col.forEachIndexed { digit, slot ->
                    val bx = slot.cx * PAGE_W
                    val by = slot.cy * PAGE_H
                    val r = slot.radius * PAGE_W
                    canvas.drawCircle(bx, by, r, bubbleStroke)
                    bubbleLabelPaint.textSize = (r * 0.96f).coerceIn(4.4f, 7.2f)
                    canvas.drawText(digit.toString(), bx, by + bubbleLabelPaint.textSize * 0.36f, bubbleLabelPaint)
                }
            }
        }

        // ================= QUESTION BUBBLE GRID =================
        val gridTop = (layout.candidateSectionBottomY + (if (ultraCompact200) 0.005f else 0.008f)) * PAGE_H
        val gridBot = (layout.questionRows.lastOrNull()?.bubbles?.firstOrNull()?.let {
            it.cy * PAGE_H + it.radius * PAGE_W + (if (ultraCompact200) 4f else 7f)
        } ?: (0.905f * PAGE_H)).coerceAtMost(0.922f * PAGE_H)
        val gridLeft = 0.050f * PAGE_W
        val gridRight = 0.950f * PAGE_W
        canvas.drawRect(gridLeft, gridTop, gridRight, gridBot, borderPaint)

        // Crisp Column Header Bar ("Q." + A B C D [E]) cleanly above Row 1 without shifting bubble coordinates
        val firstRow = layout.questionRows.firstOrNull()
        val headerStripH = if (firstRow != null) {
            val rowTopY = firstRow.bubbles.first().cy * PAGE_H - firstRow.bubbles.first().radius * PAGE_W
            (rowTopY - gridTop - 1.8f).coerceIn(7.2f, 9.8f)
        } else 9.0f
        canvas.drawRect(gridLeft, gridTop, gridRight, gridTop + headerStripH, fillAccent)

        // Subtle column dividers
        val gridColW = (0.945f - 0.055f) * PAGE_W / layout.columnCount
        val colDivLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(226, 232, 240)
            style = Paint.Style.STROKE
            strokeWidth = 0.55f
        }
        val numOffset = 0.195f
        val colHdrTextP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = (headerStripH * 0.68f).coerceIn(5.2f, 6.8f)
        }
        for (c in 0 until layout.columnCount) {
            val colStartX = (0.055f * PAGE_W) + c * gridColW
            if (c > 0) {
                canvas.drawLine(colStartX, gridTop, colStartX, gridBot, thinGrayPaint)
            }
            val hdrRow = layout.questionRows.getOrNull(c * layout.rowsPerColumn)
            if (hdrRow != null) {
                colHdrTextP.textAlign = Paint.Align.RIGHT
                canvas.drawText("Q.", colStartX + gridColW * numOffset, gridTop + headerStripH - 1.8f, colHdrTextP)
                colHdrTextP.textAlign = Paint.Align.CENTER
                hdrRow.bubbles.forEachIndexed { optIdx, slot ->
                    canvas.drawText(('A' + optIdx).toString(), slot.cx * PAGE_W, gridTop + headerStripH - 1.8f, colHdrTextP)
                }
            }
        }

        val qNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        for (row in layout.questionRows) {
            val firstBubble = row.bubbles.first()
            val r = firstBubble.radius * PAGE_W
            val qTextSize = (r * 1.42f).coerceIn(5.8f, 9.5f)
            qNumPaint.textSize = qTextSize

            val colIdx = (row.questionNumber - 1) / layout.rowsPerColumn
            val rowInCol = (row.questionNumber - 1) % layout.rowsPerColumn
            val colStartX = (0.055f * PAGE_W) + colIdx * gridColW
            val numX = colStartX + gridColW * numOffset
            val cy = firstBubble.cy * PAGE_H

            canvas.drawText("${row.questionNumber}.", numX, cy + qTextSize * 0.35f, qNumPaint)

            bubbleLabelPaint.textSize = (r * 0.96f).coerceIn(4.4f, 7.6f)
            row.bubbles.forEachIndexed { optIdx, slot ->
                val bx = slot.cx * PAGE_W
                val by = slot.cy * PAGE_H
                canvas.drawCircle(bx, by, r, bubbleStroke)
                canvas.drawText(
                    ('A' + optIdx).toString(),
                    bx,
                    by + bubbleLabelPaint.textSize * 0.35f,
                    bubbleLabelPaint
                )
            }

            // Subtle 5-question grouping divider rule exactly midway between rows
            if (rowInCol % 5 == 4 && rowInCol + 1 < layout.rowsPerColumn && row.questionNumber < spec.questionCount) {
                val nextCy = layout.questionRows.getOrNull(row.questionNumber)?.bubbles?.firstOrNull()?.cy?.times(PAGE_H)
                if (nextCy != null) {
                    val divY = (cy + nextCy) * 0.5f
                    canvas.drawLine(colStartX + 4f, divY, colStartX + gridColW - 4f, divY, colDivLight)
                }
            }
        }

        // ================= FOOTER (SIGNATURES + EXAMINER SUMMARY FOR COMPACT SHEETS) =================
        val compactSheetSpaceBelow = gridBot < 0.76f * PAGE_H
        if (compactSheetSpaceBelow) {
            // Neat Examiner Verification & Remarks strip right beneath the compact 50Q grid
            val boxTop = gridBot + 14f
            val boxBot = (boxTop + 56f).coerceAtMost(0.875f * PAGE_H)
            if (boxBot - boxTop >= 36f) {
                val summaryRect = RectF(gridLeft, boxTop, gridRight, boxBot)
                canvas.drawRect(summaryRect, fillSoftTint)
                canvas.drawRect(summaryRect, borderPaint)
                val barSummaryH = 12f
                canvas.drawRect(gridLeft, boxTop, gridRight, boxTop + barSummaryH, fillAccent)
                subHeaderPaint.textAlign = Paint.Align.LEFT
                canvas.drawText("EXAMINER SUMMARY & VERIFICATION (${spec.questionCount} QUESTIONS)", gridLeft + 8f, boxTop + barSummaryH - 2.5f, subHeaderPaint)

                val colSplit1 = gridLeft + (gridRight - gridLeft) * 0.34f
                val colSplit2 = gridLeft + (gridRight - gridLeft) * 0.68f
                canvas.drawLine(colSplit1, boxTop + barSummaryH, colSplit1, boxBot, thinGrayPaint)
                canvas.drawLine(colSplit2, boxTop + barSummaryH, colSplit2, boxBot, thinGrayPaint)

                canvas.drawText("TOTAL ATTEMPTED:", gridLeft + 8f, boxTop + 26f, metaLabelPaint)
                canvas.drawText("CORRECT / WRONG:", colSplit1 + 8f, boxTop + 26f, metaLabelPaint)
                canvas.drawText("FINAL SCORE / RANK:", colSplit2 + 8f, boxTop + 26f, metaLabelPaint)
            }
        }

        val sigLineY = if (compactSheetSpaceBelow) {
            (gridBot + 94f).coerceAtMost(0.935f * PAGE_H)
        } else {
            (gridBot + 16f).coerceAtMost(0.942f * PAGE_H)
        }
        val sigTextY = sigLineY + 7.5f
        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.2f
            textAlign = Paint.Align.CENTER
        }
        val sigBorderP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 195, 215)
            strokeWidth = 0.7f
        }
        // Candidate Signature
        canvas.drawLine(0.24f * PAGE_W, sigLineY, 0.43f * PAGE_W, sigLineY, sigBorderP)
        canvas.drawText("SIGNATURE OF CANDIDATE", 0.335f * PAGE_W, sigTextY, sigPaint)
        // Invigilator Signature
        canvas.drawLine(0.46f * PAGE_W, sigLineY, 0.65f * PAGE_W, sigLineY, sigBorderP)
        canvas.drawText("SIGNATURE OF INVIGILATOR", 0.555f * PAGE_W, sigTextY, sigPaint)
        // Brand Badge
        val brandFootP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.5f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("SCANSCORE FREE", 0.75f * PAGE_W, sigLineY - 2f, brandFootP)
        brandFootP.typeface = Typeface.DEFAULT
        brandFootP.textSize = 5.8f
        canvas.drawText("Offline A4 OMR", 0.75f * PAGE_W, sigTextY, brandFootP)

        doc.finishPage(page)

        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = exam.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "omr" }
        val outFile = File(dir, "OMR_${safeName}_${exam.questionCount}Q.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    private fun resolveAccentColor(workspace: WorkspaceEntity?): Int {
        if (workspace == null || !workspace.isOrganisation) return DEFAULT_OMR_ROYAL_BLUE
        val hex = workspace.accentColorHex.toInt()
        // If workspace still holds legacy default emerald without explicit selection, default OMR to Royal Blue
        return if (hex == 0xFF154738.toInt()) DEFAULT_OMR_ROYAL_BLUE else hex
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
                val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                if (bmp != null) {
                    val saveCount = canvas.save()
                    val clipPath = Path().apply { addOval(dst, Path.Direction.CW) }
                    canvas.clipPath(clipPath)
                    // Center-crop square into circular logo slot
                    val side = minOf(bmp.width, bmp.height)
                    val srcX = (bmp.width - side) / 2
                    val srcY = (bmp.height - side) / 2
                    val cropped = Bitmap.createBitmap(bmp, srcX, srcY, side, side)
                    canvas.drawBitmap(cropped, null, dst, null)
                    if (cropped != bmp) cropped.recycle()
                    bmp.recycle()
                    canvas.restoreToCount(saveCount)

                    val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = accentColor; style = Paint.Style.STROKE; strokeWidth = 1.1f
                    }
                    canvas.drawOval(dst, ringP)
                    return
                }
            }
        }

        // Built-in sharp circular emblem when no custom logo uploaded
        val fillCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintColor(accentColor, 0.88f) }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor; style = Paint.Style.STROKE; strokeWidth = 1.2f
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

    private fun drawRegistrationFrame(canvas: Canvas, blackPaint: Paint) {
        // Outer L-brackets set cleanly near page edge (>10pt white quiet zone around each corner square)
        val fL = 0.012f * PAGE_W
        val fT = 0.010f * PAGE_H
        val fR = 0.988f * PAGE_W
        val fB = 0.990f * PAGE_H
        val arm = 0.068f * PAGE_W
        val thick = 3.2f

        // TL L-bracket
        canvas.drawRect(fL, fT, fL + arm, fT + thick, blackPaint)
        canvas.drawRect(fL, fT, fL + thick, fT + arm, blackPaint)
        // TR L-bracket
        canvas.drawRect(fR - arm, fT, fR, fT + thick, blackPaint)
        canvas.drawRect(fR - thick, fT, fR, fT + arm, blackPaint)
        // BR L-bracket
        canvas.drawRect(fR - arm, fB - thick, fR, fB, blackPaint)
        canvas.drawRect(fR - thick, fB - arm, fR, fB, blackPaint)
        // BL L-bracket
        canvas.drawRect(fL, fB - thick, fL + arm, fB, blackPaint)
        canvas.drawRect(fL, fB - arm, fL + thick, fB, blackPaint)

        // Timing rails strictly between [0.14..0.86] horizontally & [0.10..0.90] vertically
        val tickW = 7.5f
        val tickH = 4.0f
        var fx = 0.14f
        while (fx <= 0.85f) {
            val x = fx * PAGE_W
            canvas.drawRect(x, 0.015f * PAGE_H, x + tickW, 0.015f * PAGE_H + tickH, blackPaint)
            canvas.drawRect(x, 0.985f * PAGE_H - tickH, x + tickW, 0.985f * PAGE_H, blackPaint)
            fx += 0.048f
        }
        var fy = 0.10f
        while (fy <= 0.89f) {
            val y = fy * PAGE_H
            canvas.drawRect(0.016f * PAGE_W, y, 0.016f * PAGE_W + tickH, y + tickW, blackPaint)
            canvas.drawRect(0.984f * PAGE_W - tickH, y, 0.984f * PAGE_W, y + tickW, blackPaint)
            fy += 0.036f
        }
    }
}
