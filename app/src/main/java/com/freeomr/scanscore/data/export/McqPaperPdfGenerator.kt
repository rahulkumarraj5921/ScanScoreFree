package com.freeomr.scanscore.data.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.freeomr.scanscore.domain.model.MultiSetPaperBundle
import java.io.File
import java.io.FileOutputStream

/**
 * Generates printable A4 Question Paper PDFs for all shuffled Sets (A..D) plus a Master Answer Key PDF.
 */
object McqPaperPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842

    fun generatePaperBundlePdf(context: Context, bundle: MultiSetPaperBundle): File {
        val doc = PdfDocument()
        var pageNum = 1

        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(21, 71, 56)
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 10f
            textAlign = Paint.Align.CENTER
        }
        val qPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val optPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 10f
        }
        val linePaint = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }

        for (paperSet in bundle.sets) {
            var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
            var canvas = page.canvas

            canvas.drawText(bundle.title.uppercase(), PAGE_W * 0.5f, 44f, titleP)
            canvas.drawText(
                "${bundle.subject} • ${bundle.className.ifBlank { "All" }} • SET ${paperSet.setCode}",
                PAGE_W * 0.5f,
                62f,
                subP
            )
            canvas.drawLine(36f, 72f, PAGE_W - 36f, 72f, linePaint)

            var y = 94f
            for (item in paperSet.items) {
                val stemLines = wrapText("Q${item.setQuestionNumber}. ${item.stem}", qPaint, PAGE_W - 72f)
                val neededH = stemLines.size * 15f + item.options.size * 14f + 16f
                if (y + neededH > PAGE_H - 44f) {
                    doc.finishPage(page)
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
                    canvas = page.canvas
                    y = 48f
                }
                for (line in stemLines) {
                    canvas.drawText(line, 36f, y, qPaint)
                    y += 14f
                }
                item.options.forEachIndexed { optIdx, optText ->
                    val letter = ('A' + optIdx)
                    val optLines = wrapText("($letter) $optText", optPaint, PAGE_W - 92f)
                    for (ol in optLines) {
                        canvas.drawText(ol, 52f, y, optPaint)
                        y += 13f
                    }
                }
                y += 10f
            }
            doc.finishPage(page)
        }

        // Master Key Page
        val keyPage = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        val kc = keyPage.canvas
        kc.drawText("${bundle.title.uppercase()} — MASTER ANSWER KEY", PAGE_W * 0.5f, 44f, titleP)
        kc.drawLine(36f, 60f, PAGE_W - 36f, 60f, linePaint)

        var ky = 84f
        val maxQ = bundle.sets.firstOrNull()?.items?.size ?: 0
        val colStep = (PAGE_W - 72f) / (bundle.sets.size + 1)
        kc.drawText("Q#", 36f, ky, qPaint)
        bundle.sets.forEachIndexed { sIdx, s ->
            kc.drawText("Set ${s.setCode}", 36f + (sIdx + 1) * colStep, ky, qPaint)
        }
        ky += 18f

        for (qNum in 1..maxQ) {
            if (ky > PAGE_H - 40f) break
            kc.drawText("$qNum", 36f, ky, optPaint)
            bundle.sets.forEachIndexed { sIdx, s ->
                val ans = s.answerKey[qNum]?.let { ('A' + it).toString() } ?: "-"
                kc.drawText(ans, 36f + (sIdx + 1) * colStep, ky, optPaint)
            }
            ky += 15f
        }
        doc.finishPage(keyPage)

        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeTitle = bundle.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28).ifBlank { "paper" }
        val outFile = File(dir, "QuestionPaper_${safeTitle}_Sets.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (w in words) {
            val test = if (current.isEmpty()) w else "$current $w"
            if (paint.measureText(test) <= maxWidth) {
                current = StringBuilder(test)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(w)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }
}
