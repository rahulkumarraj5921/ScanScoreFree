package com.freeomr.scanscore.data.export

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.omr.OmrTemplateGeometry
import java.io.File
import java.io.FileOutputStream

/**
 * Renders print-ready A4 (595 x 842 pt) OMR answer sheets matching OmrTemplateGeometry coordinates.
 */
object OmrPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842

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

        val accentColor = Color.rgb(21, 71, 56) // ScanScore forest emerald, sharp when printed in B&W too
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
        }
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        }
        val fillBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val fillHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 15f
            textAlign = Paint.Align.CENTER
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.2f
        }
        val smallTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 7.4f
        }
        val bubbleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val bubbleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // White background
        canvas.drawColor(Color.WHITE)

        // Outer Frame
        val frameL = 0.022f * PAGE_W
        val frameT = 0.016f * PAGE_H
        val frameR = 0.978f * PAGE_W
        val frameB = 0.984f * PAGE_H
        canvas.drawRect(frameL, frameT, frameR, frameB, borderPaint)

        // Timing rails (between x=[0.12..0.88] and y=[0.08..0.92])
        drawTimingRails(canvas, fillBlack)

        // 4 Solid Corner Fiducial Squares (must have clean white quiet zone!)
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

        // Header Section
        val orgTitle = workspace?.takeIf { it.isOrganisation }?.name ?: "SCANSCORE FREE OMR"
        val compact = spec.questionCount > 150
        val hdrTop = 0.064f * PAGE_H
        val hdrBot = layout.headerBottomY * PAGE_H
        val hdrLeft = 0.055f * PAGE_W
        val hdrRight = 0.945f * PAGE_W

        // Optional school logo inside header left
        var titleCenterX = PAGE_W * 0.5f
        if (!workspace?.logoPath.isNullOrBlank()) {
            val logoFile = File(workspace!!.logoPath)
            if (logoFile.exists()) {
                runCatching {
                    val bmp = BitmapFactory.decodeFile(logoFile.absolutePath)
                    if (bmp != null) {
                        val logoSize = (hdrBot - hdrTop) * 0.72f
                        val dst = RectF(hdrLeft + 4f, hdrTop + 4f, hdrLeft + 4f + logoSize, hdrTop + 4f + logoSize)
                        canvas.drawBitmap(bmp, null, dst, null)
                        bmp.recycle()
                        titleCenterX = PAGE_W * 0.52f
                    }
                }
            }
        }

        titlePaint.textSize = if (compact) 12.5f else 14.5f
        canvas.drawText(orgTitle.uppercase(), titleCenterX, hdrTop + 15f, titlePaint)

        val metaRect = RectF(hdrLeft, hdrTop + 21f, hdrRight - 64f, hdrBot - 2f)
        canvas.drawRect(metaRect, boxPaint)
        canvas.drawText("EXAM: ${exam.title}", metaRect.left + 8f, metaRect.top + 12f, labelPaint)
        canvas.drawText("SUBJECT: ${exam.subject}", metaRect.left + 8f, metaRect.top + 25f, labelPaint)
        canvas.drawText("QUESTIONS: ${exam.questionCount} (${exam.optionCount} Opt)", metaRect.centerX() + 10f, metaRect.top + 12f, labelPaint)
        canvas.drawText("CLASS: ${exam.className.ifBlank { "All" }}", metaRect.centerX() + 10f, metaRect.top + 25f, labelPaint)

        // Marks Box
        val marksRect = RectF(hdrRight - 58f, hdrTop + 21f, hdrRight, hdrBot - 2f)
        canvas.drawRect(marksRect, boxPaint)
        canvas.drawRect(marksRect.left, marksRect.top, marksRect.right, marksRect.top + 12f, fillHeader)
        subHeaderPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("MARKS", marksRect.centerX(), marksRect.top + 9.5f, subHeaderPaint)
        subHeaderPaint.textAlign = Paint.Align.LEFT

        // Candidate Details & Set Selector Box (Left Half)
        val candTop = (layout.headerBottomY + 0.010f) * PAGE_H
        val candBot = layout.candidateSectionBottomY * PAGE_H
        val candLeft = 0.055f * PAGE_W
        val candRight = 0.495f * PAGE_W
        canvas.drawRect(candLeft, candTop, candRight, candBot, boxPaint)
        canvas.drawRect(candLeft, candTop, candRight, candTop + 14f, fillHeader)
        canvas.drawText("CANDIDATE DETAILS", candLeft + 8f, candTop + 10.5f, subHeaderPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.LTGRAY
            strokeWidth = 0.8f
        }
        val fields = listOf("STUDENT NAME:", "CLASS / BATCH:", "SIGNATURE:")
        var fy = candTop + 28f
        val fStep = if (compact) 16f else 20f
        for (f in fields) {
            canvas.drawText(f, candLeft + 8f, fy, smallTextPaint)
            canvas.drawLine(candLeft + 74f, fy + 2f, candRight - 10f, fy + 2f, linePaint)
            fy += fStep
        }
        if (!compact) {
            canvas.drawText("• Use Blue/Black pen • Fill bubble completely", candLeft + 8f, fy + 4f, smallTextPaint)
        }

        // Paper Set Bubbles inside Left Half bottom
        if (layout.setBubbles.isNotEmpty()) {
            val setBoxTop = (layout.candidateSectionBottomY - 0.064f) * PAGE_H
            val setBoxBot = (layout.candidateSectionBottomY - 0.008f) * PAGE_H
            canvas.drawLine(candLeft, setBoxTop, candRight, setBoxTop, boxPaint)
            canvas.drawText("PAPER SET:", candLeft + 8f, setBoxTop + 10f, labelPaint)

            layout.setBubbles.forEachIndexed { idx, slot ->
                val cx = slot.cx * PAGE_W
                val cy = slot.cy * PAGE_H
                val r = slot.radius * PAGE_W
                canvas.drawCircle(cx, cy, r, bubbleStroke)
                bubbleLabelPaint.textSize = (r * 1.15f).coerceIn(5.5f, 9.5f)
                canvas.drawText(('A' + idx).toString(), cx, cy + bubbleLabelPaint.textSize * 0.36f, bubbleLabelPaint)
            }
            // Keep unused variable warning clear
            if (setBoxBot < 0f) Unit
        }

        // Roll Number Box (Right Half)
        val rollLeft = 0.515f * PAGE_W
        val rollRight = 0.945f * PAGE_W
        canvas.drawRect(rollLeft, candTop, rollRight, candBot, boxPaint)
        canvas.drawRect(rollLeft, candTop, rollRight, candTop + 14f, fillHeader)
        subHeaderPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("ROLL NUMBER", (rollLeft + rollRight) * 0.5f, candTop + 10.5f, subHeaderPaint)
        subHeaderPaint.textAlign = Paint.Align.LEFT

        // Roll number write-in boxes
        val firstCol = layout.rollColumns.firstOrNull()
        if (firstCol != null) {
            val boxTop = candTop + 18f
            val boxBottom = (layout.headerBottomY + 0.054f) * PAGE_H
            for (col in layout.rollColumns) {
                val cx = col.first().cx * PAGE_W
                val halfBox = (col.first().radius * PAGE_W) * 1.15f
                canvas.drawRect(cx - halfBox, boxTop, cx + halfBox, boxBottom, boxPaint)
                col.forEachIndexed { digit, slot ->
                    val bx = slot.cx * PAGE_W
                    val by = slot.cy * PAGE_H
                    val r = slot.radius * PAGE_W
                    canvas.drawCircle(bx, by, r, bubbleStroke)
                    bubbleLabelPaint.textSize = (r * 1.15f).coerceIn(5.0f, 8.5f)
                    canvas.drawText(digit.toString(), bx, by + bubbleLabelPaint.textSize * 0.36f, bubbleLabelPaint)
                }
            }
        }

        // Question Grid Outer Box
        val gridTop = (layout.candidateSectionBottomY + 0.014f) * PAGE_H
        val gridBot = 0.935f * PAGE_H
        val gridLeft = 0.050f * PAGE_W
        val gridRight = 0.950f * PAGE_W
        canvas.drawRect(gridLeft, gridTop, gridRight, gridBot, boxPaint)

        // Column dividers
        val gridColW = (0.945f - 0.055f) * PAGE_W / layout.columnCount
        for (c in 1 until layout.columnCount) {
            val divX = 0.055f * PAGE_W + c * gridColW
            canvas.drawLine(divX, gridTop, divX, gridBot, linePaint)
        }

        val qNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        for (row in layout.questionRows) {
            val firstBubble = row.bubbles.first()
            val r = firstBubble.radius * PAGE_W
            val qTextSize = (r * 1.45f).coerceIn(6.0f, 9.2f)
            qNumPaint.textSize = qTextSize

            val colIdx = (row.questionNumber - 1) / layout.rowsPerColumn
            val colStartX = (0.055f * PAGE_W) + colIdx * gridColW
            val numX = colStartX + gridColW * 0.20f
            val cy = firstBubble.cy * PAGE_H

            canvas.drawText("${row.questionNumber}.", numX, cy + qTextSize * 0.35f, qNumPaint)

            bubbleLabelPaint.textSize = (r * 1.15f).coerceIn(5.0f, 8.5f)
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
        }

        // Footer caption inside border
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 7.2f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "ScanScore Free • Print on plain A4 at 100% scale • Keep 4 black corner squares visible",
            PAGE_W * 0.5f,
            0.968f * PAGE_H,
            footerPaint
        )

        doc.finishPage(page)

        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = exam.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "omr" }
        val outFile = File(dir, "OMR_${safeName}_${exam.questionCount}Q.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    private fun drawTimingRails(canvas: Canvas, paint: Paint) {
        // Top & Bottom rails strictly between x in [0.14..0.86] so corner quiet zones remain pristine
        val tickW = 7f
        val tickH = 4f
        var fx = 0.14f
        while (fx <= 0.85f) {
            val x = fx * PAGE_W
            canvas.drawRect(x, 0.022f * PAGE_H, x + tickW, 0.022f * PAGE_H + tickH, paint)
            canvas.drawRect(x, 0.978f * PAGE_H - tickH, x + tickW, 0.978f * PAGE_H, paint)
            fx += 0.048f
        }
        // Left & Right rails between y in [0.10..0.90]
        var fy = 0.10f
        while (fy <= 0.89f) {
            val y = fy * PAGE_H
            canvas.drawRect(0.028f * PAGE_W, y, 0.028f * PAGE_W + tickH, y + tickW, paint)
            canvas.drawRect(0.972f * PAGE_W - tickH, y, 0.972f * PAGE_W, y + tickW, paint)
            fy += 0.036f
        }
    }
}
