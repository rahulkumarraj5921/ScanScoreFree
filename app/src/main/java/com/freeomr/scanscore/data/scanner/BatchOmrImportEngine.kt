package com.freeomr.scanscore.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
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
 * Full-HD batch OMR processor for Wi-Fi Mopria (eSCL) ADF streams, multi-page scanned PDFs,
 * and multi-photo gallery imports. Delegates 100% of recognition directly to [OmrVisionEngine.analyze]
 * without altering single-sheet grading precision or resolution.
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
                File(context.cacheDir, "escl_scan_${System.currentTimeMillis()}.pdf").apply {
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
            val f = File(context.cacheDir, "batch_import_${System.currentTimeMillis()}.pdf")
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

        val shouldSplit = splitTwoPerA4For50Q &&
            spec.questionCount <= 50 &&
            bitmap.height > bitmap.width * 1.15f

        if (shouldSplit) {
            val w = bitmap.width
            val h = bitmap.height
            val topH = (h * 0.525f).roundToInt().coerceIn(120, h)
            val botStartY = (h * 0.475f).roundToInt().coerceIn(0, max(0, h - 120))
            val botH = (h - botStartY).coerceAtLeast(120)

            listOf(
                Triple("$sourceLabel (Top 1/2)", 0, topH),
                Triple("$sourceLabel (Bottom 2/2)", botStartY, botH)
            ).forEach { (partLabel, startY, cropH) ->
                coroutineContext.ensureActive()
                var cropped: Bitmap? = null
                try {
                    cropped = Bitmap.createBitmap(bitmap, 0, startY, w, cropH)
                    analyzeAndPersistSingle(partLabel, cropped, spec, saveScan, saved, fails)
                } finally {
                    cropped?.let { if (!it.isRecycled) it.recycle() }
                }
            }
            return BatchScanSummary(sourceLabel, 1, 2, saved.size, fails, saved)
        } else {
            analyzeAndPersistSingle(sourceLabel, bitmap, spec, saveScan, saved, fails)
            // Fallback for a pre-cut 50Q half-sheet scanned inside a portrait A4 flatbed/ADF frame with lid margins
            if (saved.isEmpty() && !splitTwoPerA4For50Q && spec.questionCount <= 50 && bitmap.height > bitmap.width * 1.15f) {
                val w = bitmap.width
                val h = bitmap.height
                val topH = (h * 0.55f).roundToInt().coerceIn(120, h)
                val botStartY = (h * 0.45f).roundToInt().coerceIn(0, max(0, h - 120))
                val botH = (h - botStartY).coerceAtLeast(120)
                val probeFails = ArrayList<String>(2)
                for ((tag, startY, cropH) in listOf(
                    Triple("$sourceLabel (Top Half)", 0, topH),
                    Triple("$sourceLabel (Bottom Half)", botStartY, botH)
                )) {
                    coroutineContext.ensureActive()
                    var cropped: Bitmap? = null
                    try {
                        cropped = Bitmap.createBitmap(bitmap, 0, startY, w, cropH)
                        analyzeAndPersistSingle(tag, cropped, spec, saveScan, saved, probeFails)
                        if (saved.isNotEmpty()) break
                    } finally {
                        cropped?.let { if (!it.isRecycled) it.recycle() }
                    }
                }
                if (saved.isNotEmpty()) fails.clear()
            }
            return BatchScanSummary(sourceLabel, 1, 1, saved.size, fails, saved)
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
        val readResult = withContext(Dispatchers.Default) {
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
