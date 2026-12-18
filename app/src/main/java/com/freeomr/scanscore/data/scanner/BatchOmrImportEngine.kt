package com.freeomr.scanscore.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.model.OmrTemplateSpec
import com.freeomr.scanscore.domain.omr.OmrVisionEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BatchScanSummary(
    val sourceLabel: String,
    val totalInputPages: Int,
    val evaluatedSheets: Int,
    val savedCount: Int,
    val failedNotes: List<String>,
    val savedScans: List<ScanResultEntity>
)

/**
 * Pure Kotlin helpers for 50Q half-sheet crop center mapping and overlap deduplication.
 */
object BatchHalfSheetHelper {
    fun computeMappedCenterY(read: OmrReadResult, cropTopFrac: Float, cropHeightFrac: Float): Float? {
        val corners = read.detectedCornersNormalized
        if (corners.size < 4) return null
        val localAvgY = corners.map { it.y }.average().toFloat()
        return (cropTopFrac + localAvgY * cropHeightFrac).coerceIn(0f, 1f)
    }

    fun isDuplicateHalfSheetCenter(existingCentersY: List<Float>, candidateCenterY: Float?): Boolean {
        if (candidateCenterY == null || existingCentersY.isEmpty()) return false
        return existingCentersY.any { kotlin.math.abs(it - candidateCenterY) < 0.22f }
    }
}

/**
 * Full-HD batch OMR processor for Wi-Fi Mopria (eSCL) ADF streams, multi-page scanned PDFs,
 * and multi-photo gallery imports.
 */
object BatchOmrImportEngine {

    private const val MAX_SCAN_DIM = 3200
    private const val SAMPLE_FLOOR = 2400
    private const val PDF_LONG_EDGE_PX = 2800

    suspend fun processDocumentBytes(
        context: Context,
        pageLabel: String,
        bytes: ByteArray,
        mimeType: String,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        onStatus: (String) -> Unit = {}
    ): BatchScanSummary {
        return if (mimeType.contains("pdf", ignoreCase = true) || looksLikePdf(bytes)) {
            val tempFile = withContext(Dispatchers.IO) {
                File.createTempFile("escl_scan_", ".pdf", context.cacheDir).apply {
                    FileOutputStream(this).use { it.write(bytes) }
                }
            }
            try {
                processPdfFile(
                    sourceLabel = pageLabel,
                    pdfFile = tempFile,
                    spec = spec,
                    splitTwoPerA4For50Q = splitTwoPerA4For50Q,
                    saveScan = saveScan,
                    onStatus = onStatus
                )
            } finally {
                runCatching { tempFile.delete() }
            }
        } else {
            val bmp = withContext(Dispatchers.IO) {
                decodeOrientedBytes(bytes, maxDim = MAX_SCAN_DIM)
            }
            if (bmp == null) {
                return BatchScanSummary(
                    sourceLabel = pageLabel,
                    totalInputPages = 1,
                    evaluatedSheets = 1,
                    savedCount = 0,
                    failedNotes = listOf("$pageLabel: Could not decode scanned image ($mimeType)"),
                    savedScans = emptyList()
                )
            }
            try {
                onStatus("Checking $pageLabel...")
                evaluateAndSaveBitmap(
                    sourceLabel = pageLabel,
                    bitmap = bmp,
                    spec = spec,
                    splitTwoPerA4For50Q = splitTwoPerA4For50Q,
                    saveScan = saveScan
                )
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    suspend fun processPdfUri(
        context: Context,
        uri: Uri,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        onStatus: (String) -> Unit = {}
    ): BatchScanSummary {
        val tempFile = withContext(Dispatchers.IO) {
            val f = File.createTempFile("batch_import_", ".pdf", context.cacheDir)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(f).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Cannot read selected PDF file")
            f
        }
        return try {
            processPdfFile(
                sourceLabel = "Scanned PDF",
                pdfFile = tempFile,
                spec = spec,
                splitTwoPerA4For50Q = splitTwoPerA4For50Q,
                saveScan = saveScan,
                onStatus = onStatus
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun processImageUris(
        context: Context,
        uris: List<Uri>,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        onStatus: (String) -> Unit = {}
    ): BatchScanSummary {
        val allSaved = ArrayList<ScanResultEntity>(uris.size)
        val allFails = ArrayList<String>()
        var evalCount = 0

        uris.forEachIndexed { idx, uri ->
            coroutineContext.ensureActive()
            val label = "Photo ${idx + 1}/${uris.size}"
            onStatus("Scanning $label...")
            val bmp = withContext(Dispatchers.IO) { decodeOrientedUri(context, uri, MAX_SCAN_DIM) }
            if (bmp == null) {
                allFails.add("$label: Invalid or unreadable image")
            } else {
                try {
                    val res = evaluateAndSaveBitmap(label, bmp, spec, splitTwoPerA4For50Q, saveScan)
                    evalCount += res.evaluatedSheets
                    allSaved.addAll(res.savedScans)
                    allFails.addAll(res.failedNotes)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }

        return BatchScanSummary(
            sourceLabel = "${uris.size} Photos",
            totalInputPages = uris.size,
            evaluatedSheets = evalCount,
            savedCount = allSaved.size,
            failedNotes = allFails,
            savedScans = allSaved
        )
    }

    private suspend fun processPdfFile(
        sourceLabel: String,
        pdfFile: File,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        onStatus: (String) -> Unit
    ): BatchScanSummary {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        val savedScans = ArrayList<ScanResultEntity>()
        val failedNotes = ArrayList<String>()
        var totalPages = 0
        var evaluatedSheets = 0

        try {
            pfd = withContext(Dispatchers.IO) {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            renderer = PdfRenderer(pfd)
            totalPages = renderer.pageCount
            if (totalPages == 0) {
                return BatchScanSummary(sourceLabel, 0, 0, 0, listOf("Selected PDF has 0 pages."), emptyList())
            }

            for (i in 0 until totalPages) {
                coroutineContext.ensureActive()
                onStatus("Scanning PDF page ${i + 1}/$totalPages...")
                var pageBmp: Bitmap? = null
                try {
                    pageBmp = withContext(Dispatchers.Default) {
                        renderer.openPage(i).use { page ->
                            val scale = PDF_LONG_EDGE_PX.toFloat() / max(page.width, page.height).coerceAtLeast(1)
                            val w = max(400, (page.width * scale).roundToInt())
                            val h = max(400, (page.height * scale).roundToInt())
                            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                    val pageResult = evaluateAndSaveBitmap(
                        sourceLabel = "Page ${i + 1}",
                        bitmap = pageBmp,
                        spec = spec,
                        splitTwoPerA4For50Q = splitTwoPerA4For50Q,
                        saveScan = saveScan
                    )
                    evaluatedSheets += pageResult.evaluatedSheets
                    savedScans.addAll(pageResult.savedScans)
                    failedNotes.addAll(pageResult.failedNotes)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    failedNotes.add("Page ${i + 1}: Out of memory while rendering PDF page")
                } catch (t: Throwable) {
                    failedNotes.add("Page ${i + 1}: ${t.localizedMessage ?: "Failed to read PDF page"}")
                } finally {
                    pageBmp?.let { if (!it.isRecycled) it.recycle() }
                }
            }
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }

        return BatchScanSummary(
            sourceLabel = sourceLabel,
            totalInputPages = totalPages,
            evaluatedSheets = evaluatedSheets,
            savedCount = savedScans.size,
            failedNotes = failedNotes,
            savedScans = savedScans
        )
    }

    internal suspend fun evaluateAndSaveBitmap(
        sourceLabel: String,
        bitmap: Bitmap,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?
    ): BatchScanSummary {
        val saved = ArrayList<ScanResultEntity>(2)
        val fails = ArrayList<String>(2)
        val detectedCentersY = ArrayList<Float>(2)

        val isTallPortraitHalfCandidate = spec.questionCount <= 50 && bitmap.height > bitmap.width * 1.15f
        val shouldSplitExplicit = splitTwoPerA4For50Q && isTallPortraitHalfCandidate

        suspend fun runCropRange(label: String, topFrac: Float, botFrac: Float): Boolean {
            val w = bitmap.width
            val h = bitmap.height
            val startY = (h * topFrac).roundToInt().coerceIn(0, max(0, h - 120))
            val cropH = ((h * botFrac).roundToInt() - startY).coerceIn(120, h - startY)
            var cropped: Bitmap? = null
            return try {
                cropped = Bitmap.createBitmap(bitmap, 0, startY, w, cropH)
                val readResult = analyzeWithPrinterFallbacks(label, cropped, spec)
                if (readResult.success) {
                    val mappedY = BatchHalfSheetHelper.computeMappedCenterY(
                        read = readResult,
                        cropTopFrac = startY.toFloat() / h.toFloat(),
                        cropHeightFrac = cropH.toFloat() / h.toFloat()
                    )
                    if (!BatchHalfSheetHelper.isDuplicateHalfSheetCenter(detectedCentersY, mappedY)) {
                        val savedEntity = saveScan(readResult)
                        if (savedEntity != null) {
                            saved.add(savedEntity)
                            if (mappedY != null) detectedCentersY.add(mappedY)
                            true
                        } else {
                            fails.add("$label: Graded sheet could not be saved")
                            false
                        }
                    } else {
                        false
                    }
                } else {
                    fails.add("$label: ${readResult.errorMessage ?: "Corners not aligned"}")
                    false
                }
            } finally {
                cropped?.let { if (!it.isRecycled) it.recycle() }
            }
        }

        if (shouldSplitExplicit) {
            // Primary bands cut squarely inside the 1 cm center gutter so neither half includes the other's corners
            val topOk = runCropRange("$sourceLabel (Top 1/2)", 0f, 0.522f)
            val botOk = runCropRange("$sourceLabel (Bottom 2/2)", 0.478f, 1.0f)
            if (!topOk) {
                if (runCropRange("$sourceLabel (Top 1/2)", 0f, 0.58f)) {
                    fails.removeAll { it.startsWith("$sourceLabel (Top 1/2)") }
                }
            }
            if (!botOk) {
                if (runCropRange("$sourceLabel (Bottom 2/2)", 0.42f, 1.0f)) {
                    fails.removeAll { it.startsWith("$sourceLabel (Bottom 2/2)") }
                }
            }
            // Keep clean single-note deduplication when a cut single slip sits in one half/center
            if (saved.size >= 2) fails.clear()
            // Rescue a cut single 50Q slip fed off-center/landscape even when Split toggle was left ON
            if (saved.isEmpty()) {
                val probeFails = ArrayList<String>(2)
                runCropRange("$sourceLabel (Top Wide)", 0f, 0.65f)
                if (saved.isEmpty()) runCropRange("$sourceLabel (Bottom Wide)", 0.35f, 1.0f)
                if (saved.isEmpty()) runCropRange("$sourceLabel (Middle)", 0.15f, 0.85f)
                if (saved.isEmpty()) {
                    analyzeAndPersistSingle(sourceLabel, bitmap, spec, saveScan, saved, probeFails)
                }
                if (saved.isNotEmpty()) fails.clear()
            }
            val expectedEval = maxOf(2, saved.size)
            return BatchScanSummary(sourceLabel, 1, expectedEval, saved.size, fails, saved)
        } else {
            analyzeAndPersistSingle(sourceLabel, bitmap, spec, saveScan, saved, fails)
            // Fallback for 50Q cut or uncut slips scanned inside a portrait A4 ADF/flatbed frame
            if (saved.isEmpty() && isTallPortraitHalfCandidate) {
                runCropRange("$sourceLabel (Top Half)", 0f, 0.65f)
                runCropRange("$sourceLabel (Bottom Half)", 0.35f, 1.0f)
                if (saved.isEmpty()) {
                    runCropRange("$sourceLabel (Center Half)", 0.15f, 0.85f)
                }
                if (saved.isNotEmpty()) fails.clear()
            }
            return BatchScanSummary(sourceLabel, 1, maxOf(1, saved.size), saved.size, fails, saved)
        }
    }

    private suspend fun analyzeAndPersistSingle(
        label: String,
        bmp: Bitmap,
        spec: OmrTemplateSpec,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        savedOut: MutableList<ScanResultEntity>,
        failsOut: MutableList<String>
    ) {
        val readResult = analyzeWithPrinterFallbacks(label, bmp, spec)
        if (readResult.success) {
            val savedEntity = saveScan(readResult)
            if (savedEntity != null) {
                savedOut.add(savedEntity)
            } else {
                failsOut.add("$label: Graded sheet could not be saved")
            }
        } else {
            failsOut.add("$label: ${readResult.errorMessage ?: "Corners not aligned"}")
        }
    }

    private suspend fun analyzeWithPrinterFallbacks(
        label: String,
        bmp: Bitmap,
        spec: OmrTemplateSpec
    ): OmrReadResult {
        val primary = runVisionOnBitmap(label, bmp, spec)
        if (primary.success) return primary

        // Retry 1: Add crisp white quiet-zone padding around clipped/tight printer ADF margins
        var paddedBmp: Bitmap? = null
        try {
            paddedBmp = withContext(Dispatchers.Default) { createWhitePaddedBitmap(bmp, padPx = 40) }
            val padRes = runVisionOnBitmap(label, paddedBmp, spec)
            if (padRes.success) return padRes
        } finally {
            paddedBmp?.let { if (!it.isRecycled) it.recycle() }
        }

        // Retry 2: Trim dark 1.8% ADF feeder edge stripes bridging outer L-brackets, then pad cleanly
        var trimmedPadBmp: Bitmap? = null
        try {
            trimmedPadBmp = withContext(Dispatchers.Default) {
                createTrimmedAndPaddedBitmap(bmp, trimFrac = 0.018f, padPx = 40)
            }
            if (trimmedPadBmp != null) {
                val trimRes = runVisionOnBitmap(label, trimmedPadBmp, spec)
                if (trimRes.success) return trimRes
            }
        } finally {
            trimmedPadBmp?.let { if (!it.isRecycled) it.recycle() }
        }

        return primary
    }

    private suspend fun runVisionOnBitmap(
        label: String,
        bmp: Bitmap,
        spec: OmrTemplateSpec
    ): OmrReadResult = withContext(Dispatchers.Default) {
        try {
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = true)
        } catch (oom: OutOfMemoryError) {
            System.gc()
            OmrReadResult(success = false, errorMessage = "Low memory while analyzing $label")
        } catch (t: Throwable) {
            OmrReadResult(success = false, errorMessage = t.localizedMessage ?: "Scan analysis error")
        }
    }

    private fun createWhitePaddedBitmap(src: Bitmap, padPx: Int): Bitmap {
        val out = Bitmap.createBitmap(src.width + padPx * 2, src.height + padPx * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, padPx.toFloat(), padPx.toFloat(), null)
        return out
    }

    private fun createTrimmedAndPaddedBitmap(src: Bitmap, trimFrac: Float, padPx: Int): Bitmap? {
        val dx = (src.width * trimFrac).roundToInt()
        val dy = (src.height * trimFrac).roundToInt()
        val cropW = src.width - dx * 2
        val cropH = src.height - dy * 2
        if (cropW < 180 || cropH < 180) return null
        val out = Bitmap.createBitmap(cropW + padPx * 2, cropH + padPx * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val srcRect = Rect(dx, dy, dx + cropW, dy + cropH)
        val dstRect = Rect(padPx, padPx, padPx + cropW, padPx + cropH)
        c.drawBitmap(src, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun looksLikePdf(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
    }

    private fun decodeOrientedBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        return try {
            val orientation = runCatching {
                ByteArrayInputStream(bytes).use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            val rawMax = max(boundsOpts.outWidth, boundsOpts.outHeight)
            val floor = min(SAMPLE_FLOOR, maxDim)
            while (rawMax / (sampleSize * 2) >= floor) {
                sampleSize *= 2
            }

            var raw: Bitmap? = null
            var attempt = 0
            while (raw == null && attempt < 3) {
                try {
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    sampleSize *= 2
                }
                attempt++
            }
            val decoded = raw ?: return null
            rotateAndCapBitmap(decoded, orientation, maxDim)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeOrientedUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val orientation = context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            val rawMax = max(boundsOpts.outWidth, boundsOpts.outHeight)
            val floor = min(SAMPLE_FLOOR, maxDim)
            while (rawMax / (sampleSize * 2) >= floor) {
                sampleSize *= 2
            }

            var raw: Bitmap? = null
            var attempt = 0
            while (raw == null && attempt < 3) {
                try {
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    raw = context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    sampleSize *= 2
                }
                attempt++
            }
            val decoded = raw ?: return null
            rotateAndCapBitmap(decoded, orientation, maxDim)
        } catch (_: Throwable) {
            null
        }
    }

    private fun rotateAndCapBitmap(raw: Bitmap, exifOrientation: Int, maxDim: Int): Bitmap {
        val angle = when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val curMax = max(raw.width, raw.height).coerceAtLeast(1)
        val scale = if (curMax > maxDim) maxDim.toFloat() / curMax.toFloat() else 1f
        if (angle == 0f && scale >= 0.999f) return raw

        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (angle != 0f) postRotate(angle)
        }
        val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (out != raw && !raw.isRecycled) raw.recycle()
        return out
    }
}
