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
import com.freeomr.scanscore.domain.model.StudentRosterParser
import com.freeomr.scanscore.domain.omr.OmrVisionEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BatchScanSummary(
    val sourceLabel: String,
    val totalInputPages: Int,
    val evaluatedSheets: Int,
    val savedCount: Int,
    val failedNotes: List<String>,
    val savedScans: List<ScanResultEntity>,
    val duplicateCount: Int = 0,
    val duplicateNotes: List<String> = emptyList(),
    val rollConflictNotes: List<String> = emptyList()
)

sealed class DuplicateCheckVerdict {
    data object Unique : DuplicateCheckVerdict()
    data class Duplicate(val reason: String) : DuplicateCheckVerdict()
    data class RollConflict(val warning: String) : DuplicateCheckVerdict()
}

/**
 * Pure Kotlin thread-safe batch deduplicator preventing double-counted printer sheets
 * while keeping distinct students safe (never drops blank-roll or different-answer sheets).
 */
class BatchScanDeduplicator {

    private data class SeenEntry(
        val label: String,
        val normalizedRoll: String,
        val setCode: String,
        val markedMap: Map<Int, List<Int>>,
        val answeredCount: Int,
        val warpedDHash: Long?
    )

    private val lock = Any()
    private val rawByteHashes = HashMap<String, String>()
    private val seenEntries = ArrayList<SeenEntry>()

    fun checkAndRecordRawBytes(label: String, bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val hash = sha256Hex(bytes)
        synchronized(lock) {
            val prev = rawByteHashes[hash]
            if (prev != null) return prev
            rawByteHashes[hash] = label
            return null
        }
    }

    fun inspectRead(label: String, read: OmrReadResult): DuplicateCheckVerdict {
        val rawRoll = read.rollNumber.trim()
        val hasValidRoll = rawRoll.any { it in '1'..'9' }
        val normRoll = if (hasValidRoll) StudentRosterParser.stripLeadingZeros(rawRoll) else ""
        val setCode = read.detectedSetCode.trim().uppercase().ifBlank { "A" }
        val markedMap = read.questionReads.associate { it.questionNumber to it.markedOptions.sorted() }
        val answeredCount = markedMap.values.count { it.isNotEmpty() }
        val totalQ = markedMap.size
        val dHash = computeWarpedDHash(read.warpedPixels, read.warpedWidth, read.warpedHeight)

        synchronized(lock) {
            var rollConflictWarning: String? = null
            for (prev in seenEntries) {
                if (prev.setCode != setCode) continue
                val overlapMatch = computeAnswerMatchRatio(prev.markedMap, markedMap, totalQ)
                if (hasValidRoll && prev.normalizedRoll == normRoll) {
                    // Same valid non-zero Roll + same Set + >= 94% identical answers => same physical sheet scanned twice
                    if (overlapMatch >= 0.94 || (answeredCount == 0 && prev.answeredCount == 0)) {
                        return DuplicateCheckVerdict.Duplicate(
                            "$label: Duplicate of ${prev.label} (Roll $rawRoll, Set $setCode)"
                        )
                    } else if (rollConflictWarning == null) {
                        rollConflictWarning =
                            "Roll $rawRoll appeared on ${prev.label} and $label with different answers — verify roll number"
                    }
                } else if (!hasValidRoll && prev.normalizedRoll.isEmpty() && dHash != null && prev.warpedDHash != null) {
                    // Blank/all-zero roll: only treat as duplicate if both the warped sheet image dHash (<= 3 bits)
                    // AND bubble answers (>= 96%) match unmistakably (catches physical ADF re-feeds without dropping different students)
                    val hamming = java.lang.Long.bitCount(dHash xor prev.warpedDHash)
                    if (hamming <= 3 && overlapMatch >= 0.96) {
                        return DuplicateCheckVerdict.Duplicate(
                            "$label: Duplicate blank-roll scan of ${prev.label} (Set $setCode)"
                        )
                    }
                }
            }
            return if (rollConflictWarning != null) {
                DuplicateCheckVerdict.RollConflict(rollConflictWarning)
            } else {
                DuplicateCheckVerdict.Unique
            }
        }
    }

    fun recordAccepted(label: String, read: OmrReadResult) {
        val rawRoll = read.rollNumber.trim()
        val hasValidRoll = rawRoll.any { it in '1'..'9' }
        val normRoll = if (hasValidRoll) StudentRosterParser.stripLeadingZeros(rawRoll) else ""
        val setCode = read.detectedSetCode.trim().uppercase().ifBlank { "A" }
        val markedMap = read.questionReads.associate { it.questionNumber to it.markedOptions.sorted() }
        val answeredCount = markedMap.values.count { it.isNotEmpty() }
        val dHash = computeWarpedDHash(read.warpedPixels, read.warpedWidth, read.warpedHeight)
        synchronized(lock) {
            seenEntries.add(
                SeenEntry(
                    label = label,
                    normalizedRoll = normRoll,
                    setCode = setCode,
                    markedMap = markedMap,
                    answeredCount = answeredCount,
                    warpedDHash = dHash
                )
            )
        }
    }

    companion object {
        internal fun computeAnswerMatchRatio(
            a: Map<Int, List<Int>>,
            b: Map<Int, List<Int>>,
            totalQuestionsHint: Int
        ): Double {
            val allKeys = HashSet<Int>(a.size + b.size)
            allKeys.addAll(a.keys)
            allKeys.addAll(b.keys)
            val denom = max(totalQuestionsHint, allKeys.size)
            if (denom <= 0) return 1.0
            var same = 0
            for (q in allKeys) {
                val va = a[q] ?: emptyList()
                val vb = b[q] ?: emptyList()
                if (va == vb) same++
            }
            return same.toDouble() / denom.toDouble()
        }

        internal fun computeWarpedDHash(pixels: IntArray?, width: Int, height: Int): Long? {
            if (pixels == null || width < 16 || height < 16 || pixels.size.toLong() < width.toLong() * height) {
                return null
            }
            // 9x8 horizontal gradient difference hash over the full warped sheet
            val grid = IntArray(9 * 8)
            for (gy in 0 until 8) {
                val y0 = (gy * height) / 8
                val y1 = max(y0 + 1, ((gy + 1) * height) / 8)
                for (gx in 0 until 9) {
                    val x0 = (gx * width) / 9
                    val x1 = max(x0 + 1, ((gx + 1) * width) / 9)
                    var sum = 0L
                    var cnt = 0
                    val stepY = max(1, (y1 - y0) / 8)
                    val stepX = max(1, (x1 - x0) / 8)
                    var y = y0
                    while (y < y1) {
                        val rowOff = y * width
                        var x = x0
                        while (x < x1) {
                            val c = pixels[rowOff + x]
                            sum += ((77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8)
                            cnt++
                            x += stepX
                        }
                        y += stepY
                    }
                    grid[gy * 9 + gx] = if (cnt > 0) (sum / cnt).toInt() else 0
                }
            }
            var hash = 0L
            var bit = 0
            for (gy in 0 until 8) {
                val base = gy * 9
                for (gx in 0 until 8) {
                    if (grid[base + gx] > grid[base + gx + 1]) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            return hash
        }

        private fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val hex = CharArray(digest.size * 2)
            val chars = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                hex[i * 2] = chars[v ushr 4]
                hex[i * 2 + 1] = chars[v and 0x0F]
            }
            return String(hex)
        }
    }
}

/**
 * Pure Kotlin helpers for 50Q half-sheet crop center/range mapping and overlap deduplication.
 */
object BatchHalfSheetHelper {
    fun computeMappedCenterY(read: OmrReadResult, cropTopFrac: Float, cropHeightFrac: Float): Float? {
        val corners = read.detectedCornersNormalized
        if (corners.size < 4) return null
        val localAvgY = corners.map { it.y }.average().toFloat()
        return (cropTopFrac + localAvgY * cropHeightFrac).coerceIn(0f, 1f)
    }

    fun computeMappedVerticalRange(read: OmrReadResult, cropTopFrac: Float, cropHeightFrac: Float): Pair<Float, Float>? {
        val corners = read.detectedCornersNormalized
        if (corners.size < 4) return null
        val minY = corners.minOf { it.y }
        val maxY = corners.maxOf { it.y }
        val top = (cropTopFrac + minY * cropHeightFrac).coerceIn(0f, 1f)
        val bot = (cropTopFrac + maxY * cropHeightFrac).coerceIn(top, 1f)
        return top to bot
    }

    fun isDuplicateHalfSheetCenter(existingCentersY: List<Float>, candidateCenterY: Float?): Boolean {
        if (candidateCenterY == null || existingCentersY.isEmpty()) return false
        return existingCentersY.any { abs(it - candidateCenterY) < 0.24f }
    }

    fun isDuplicateHalfSheet(
        existingRanges: List<Pair<Float, Float>>,
        existingCentersY: List<Float>,
        candidateRange: Pair<Float, Float>?,
        candidateCenterY: Float?
    ): Boolean {
        if (isDuplicateHalfSheetCenter(existingCentersY, candidateCenterY)) return true
        if (candidateRange == null || existingRanges.isEmpty()) return false
        val cTop = candidateRange.first
        val cBot = candidateRange.second
        val cH = (cBot - cTop).coerceAtLeast(0.01f)
        return existingRanges.any { (eTop, eBot) ->
            val eH = (eBot - eTop).coerceAtLeast(0.01f)
            val overlap = (min(cBot, eBot) - max(cTop, eTop)).coerceAtLeast(0f)
            overlap / min(cH, eH) >= 0.45f
        }
    }
}

/**
 * Full-HD batch OMR processor for Wi-Fi Mopria (eSCL) ADF streams, multi-page scanned PDFs,
 * and multi-photo gallery imports with cross-page duplicate protection and rotation/trim fallbacks.
 */
object BatchOmrImportEngine {

    private const val MAX_SCAN_DIM = 3200
    private const val SAMPLE_FLOOR = 2400
    private const val PDF_LONG_EDGE_PX = 2800

    private enum class CropOutcome { SAVED, DUPLICATE_SKIPPED, FAILED }

    suspend fun processDocumentBytes(
        context: Context,
        pageLabel: String,
        bytes: ByteArray,
        mimeType: String,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        deduplicator: BatchScanDeduplicator = BatchScanDeduplicator(),
        onStatus: (String) -> Unit = {}
    ): BatchScanSummary {
        val dupRaw = deduplicator.checkAndRecordRawBytes(pageLabel, bytes)
        if (dupRaw != null) {
            return BatchScanSummary(
                sourceLabel = pageLabel,
                totalInputPages = 1,
                evaluatedSheets = 1,
                savedCount = 0,
                failedNotes = emptyList(),
                savedScans = emptyList(),
                duplicateCount = 1,
                duplicateNotes = listOf("$pageLabel: Duplicate scan of $dupRaw skipped")
            )
        }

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
                    deduplicator = deduplicator,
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
                    saveScan = saveScan,
                    deduplicator = deduplicator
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
        deduplicator: BatchScanDeduplicator = BatchScanDeduplicator(),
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
                deduplicator = deduplicator,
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
        deduplicator: BatchScanDeduplicator = BatchScanDeduplicator(),
        onStatus: (String) -> Unit = {}
    ): BatchScanSummary {
        val allSaved = ArrayList<ScanResultEntity>(uris.size)
        val allFails = ArrayList<String>()
        val allDups = ArrayList<String>()
        val allConflicts = ArrayList<String>()
        var dupCount = 0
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
                    val res = evaluateAndSaveBitmap(label, bmp, spec, splitTwoPerA4For50Q, saveScan, deduplicator)
                    evalCount += res.evaluatedSheets
                    allSaved.addAll(res.savedScans)
                    allFails.addAll(res.failedNotes)
                    dupCount += res.duplicateCount
                    allDups.addAll(res.duplicateNotes)
                    allConflicts.addAll(res.rollConflictNotes)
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
            savedScans = allSaved,
            duplicateCount = dupCount,
            duplicateNotes = allDups,
            rollConflictNotes = allConflicts
        )
    }

    private suspend fun processPdfFile(
        sourceLabel: String,
        pdfFile: File,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        deduplicator: BatchScanDeduplicator,
        onStatus: (String) -> Unit
    ): BatchScanSummary {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        val savedScans = ArrayList<ScanResultEntity>()
        val failedNotes = ArrayList<String>()
        val dupNotes = ArrayList<String>()
        val conflictNotes = ArrayList<String>()
        var dupCount = 0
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
                        saveScan = saveScan,
                        deduplicator = deduplicator
                    )
                    evaluatedSheets += pageResult.evaluatedSheets
                    savedScans.addAll(pageResult.savedScans)
                    failedNotes.addAll(pageResult.failedNotes)
                    dupCount += pageResult.duplicateCount
                    dupNotes.addAll(pageResult.duplicateNotes)
                    conflictNotes.addAll(pageResult.rollConflictNotes)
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
            savedScans = savedScans,
            duplicateCount = dupCount,
            duplicateNotes = dupNotes,
            rollConflictNotes = conflictNotes
        )
    }

    internal suspend fun evaluateAndSaveBitmap(
        sourceLabel: String,
        bitmap: Bitmap,
        spec: OmrTemplateSpec,
        splitTwoPerA4For50Q: Boolean,
        saveScan: suspend (OmrReadResult) -> ScanResultEntity?,
        deduplicator: BatchScanDeduplicator = BatchScanDeduplicator()
    ): BatchScanSummary {
        val saved = ArrayList<ScanResultEntity>(2)
        val fails = ArrayList<String>(2)
        val dups = ArrayList<String>(2)
        val conflicts = ArrayList<String>(2)
        var dupCount = 0
        val detectedCentersY = ArrayList<Float>(2)
        val detectedRangesY = ArrayList<Pair<Float, Float>>(2)

        val isTallPortraitHalfCandidate = spec.questionCount <= 50 && bitmap.height > bitmap.width * 1.15f
        val shouldSplitExplicit = splitTwoPerA4For50Q && isTallPortraitHalfCandidate

        suspend fun persistWithDedup(label: String, readResult: OmrReadResult): CropOutcome {
            return when (val verdict = deduplicator.inspectRead(label, readResult)) {
                is DuplicateCheckVerdict.Duplicate -> {
                    dupCount++
                    dups.add(verdict.reason)
                    CropOutcome.DUPLICATE_SKIPPED
                }
                is DuplicateCheckVerdict.RollConflict -> {
                    val savedEntity = saveScan(readResult)
                    if (savedEntity != null) {
                        deduplicator.recordAccepted(label, readResult)
                        saved.add(savedEntity)
                        conflicts.add(verdict.warning)
                        CropOutcome.SAVED
                    } else {
                        fails.add("$label: Graded sheet could not be saved")
                        CropOutcome.FAILED
                    }
                }
                DuplicateCheckVerdict.Unique -> {
                    val savedEntity = saveScan(readResult)
                    if (savedEntity != null) {
                        deduplicator.recordAccepted(label, readResult)
                        saved.add(savedEntity)
                        CropOutcome.SAVED
                    } else {
                        fails.add("$label: Graded sheet could not be saved")
                        CropOutcome.FAILED
                    }
                }
            }
        }

        suspend fun runCropRange(label: String, topFrac: Float, botFrac: Float): CropOutcome {
            val w = bitmap.width
            val h = bitmap.height
            val startY = (h * topFrac).roundToInt().coerceIn(0, max(0, h - 120))
            val cropH = ((h * botFrac).roundToInt() - startY).coerceIn(120, h - startY)
            var cropped: Bitmap? = null
            return try {
                cropped = Bitmap.createBitmap(bitmap, 0, startY, w, cropH)
                val readResult = analyzeWithPrinterFallbacks(label, cropped, spec)
                if (readResult.success) {
                    val cropTopF = startY.toFloat() / h.toFloat()
                    val cropHeightF = cropH.toFloat() / h.toFloat()
                    val mappedY = BatchHalfSheetHelper.computeMappedCenterY(readResult, cropTopF, cropHeightF)
                    val mappedRange = BatchHalfSheetHelper.computeMappedVerticalRange(readResult, cropTopF, cropHeightF)
                    if (BatchHalfSheetHelper.isDuplicateHalfSheet(detectedRangesY, detectedCentersY, mappedRange, mappedY)) {
                        CropOutcome.DUPLICATE_SKIPPED
                    } else {
                        val outcome = persistWithDedup(label, readResult)
                        if (outcome == CropOutcome.SAVED || outcome == CropOutcome.DUPLICATE_SKIPPED) {
                            if (mappedY != null) detectedCentersY.add(mappedY)
                            if (mappedRange != null) detectedRangesY.add(mappedRange)
                        }
                        outcome
                    }
                } else {
                    fails.add("$label: ${readResult.errorMessage ?: "Corners not aligned"}")
                    CropOutcome.FAILED
                }
            } finally {
                cropped?.let { if (!it.isRecycled) it.recycle() }
            }
        }

        if (shouldSplitExplicit) {
            // Primary bands cut squarely inside the 1 cm center gutter so neither half includes the other's corners
            val topRes = runCropRange("$sourceLabel (Top 1/2)", 0f, 0.522f)
            val botRes = runCropRange("$sourceLabel (Bottom 2/2)", 0.478f, 1.0f)
            if (topRes == CropOutcome.FAILED) {
                val retryTop = runCropRange("$sourceLabel (Top 1/2)", 0f, 0.58f)
                if (retryTop == CropOutcome.SAVED || retryTop == CropOutcome.DUPLICATE_SKIPPED) {
                    fails.removeAll { it.startsWith("$sourceLabel (Top 1/2)") }
                }
            }
            if (botRes == CropOutcome.FAILED) {
                val retryBot = runCropRange("$sourceLabel (Bottom 2/2)", 0.42f, 1.0f)
                if (retryBot == CropOutcome.SAVED || retryBot == CropOutcome.DUPLICATE_SKIPPED) {
                    fails.removeAll { it.startsWith("$sourceLabel (Bottom 2/2)") }
                }
            }
            if (saved.size + dupCount >= 2) fails.clear()
            // Rescue a cut single 50Q slip fed off-center/landscape even when Split toggle was left ON
            if (saved.isEmpty() && dupCount == 0) {
                runCropRange("$sourceLabel (Top Wide)", 0f, 0.65f)
                if (saved.isEmpty() && dupCount == 0) runCropRange("$sourceLabel (Bottom Wide)", 0.35f, 1.0f)
                if (saved.isEmpty() && dupCount == 0) runCropRange("$sourceLabel (Middle)", 0.15f, 0.85f)
                if (saved.isEmpty() && dupCount == 0) {
                    val singleRes = analyzeWithPrinterFallbacks(sourceLabel, bitmap, spec)
                    if (singleRes.success) persistWithDedup(sourceLabel, singleRes)
                }
                if (saved.isNotEmpty() || dupCount > 0) fails.clear()
            }
            val expectedEval = maxOf(2, saved.size + dupCount)
            return BatchScanSummary(sourceLabel, 1, expectedEval, saved.size, fails, saved, dupCount, dups, conflicts)
        } else {
            val singleRes = analyzeWithPrinterFallbacks(sourceLabel, bitmap, spec)
            if (singleRes.success) {
                persistWithDedup(sourceLabel, singleRes)
            } else {
                fails.add("$sourceLabel: ${singleRes.errorMessage ?: "Corners not aligned"}")
            }
            // Fallback for 50Q cut or uncut slips scanned inside a portrait A4 ADF/flatbed frame
            if (saved.isEmpty() && dupCount == 0 && isTallPortraitHalfCandidate) {
                runCropRange("$sourceLabel (Top Half)", 0f, 0.65f)
                runCropRange("$sourceLabel (Bottom Half)", 0.35f, 1.0f)
                if (saved.isEmpty() && dupCount == 0) {
                    runCropRange("$sourceLabel (Center Half)", 0.15f, 0.85f)
                }
                if (saved.isNotEmpty() || dupCount > 0) fails.clear()
            }
            return BatchScanSummary(sourceLabel, 1, maxOf(1, saved.size + dupCount), saved.size, fails, saved, dupCount, dups, conflicts)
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

        // Retry 3: Stronger 3.0% trim for thick ADF side shadow bands or skewed copier borders
        var heavyTrimBmp: Bitmap? = null
        try {
            heavyTrimBmp = withContext(Dispatchers.Default) {
                createTrimmedAndPaddedBitmap(bmp, trimFrac = 0.030f, padPx = 44)
            }
            if (heavyTrimBmp != null) {
                val heavyRes = runVisionOnBitmap(label, heavyTrimBmp, spec)
                if (heavyRes.success) return heavyRes
            }
        } finally {
            heavyTrimBmp?.let { if (!it.isRecycled) it.recycle() }
        }

        // Retry 4: 90° rotation + quiet padding covers both 90° and 270° sideways ADF feeds (engine checks 0° & 180°)
        var rotPadBmp: Bitmap? = null
        try {
            rotPadBmp = withContext(Dispatchers.Default) {
                createRotatedAndPaddedBitmap(bmp, degrees = 90f, padPx = 24)
            }
            val rotRes = runVisionOnBitmap(label, rotPadBmp, spec)
            if (rotRes.success) return rotRes
        } finally {
            rotPadBmp?.let { if (!it.isRecycled) it.recycle() }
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

    private fun createRotatedAndPaddedBitmap(src: Bitmap, degrees: Float, padPx: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        var rotated: Bitmap? = null
        return try {
            rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
            createWhitePaddedBitmap(rotated, padPx)
        } finally {
            if (rotated != null && rotated !== src && !rotated.isRecycled) rotated.recycle()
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
