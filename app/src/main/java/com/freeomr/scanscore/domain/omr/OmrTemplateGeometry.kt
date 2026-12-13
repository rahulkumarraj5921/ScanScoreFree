package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.domain.model.BubbleSlot
import com.freeomr.scanscore.domain.model.NormalizedPoint
import com.freeomr.scanscore.domain.model.OmrTemplateLayout
import com.freeomr.scanscore.domain.model.OmrTemplateSpec
import com.freeomr.scanscore.domain.model.QuestionRowLayout
import kotlin.math.ceil
import kotlin.math.min

/**
 * Single source of truth for normalized [0..1] OMR sheet coordinates.
 * - <= 50 questions: Half-A4 Landscape slip (595 x 421 pt), printed 2-per-A4 page and scanned half-by-half.
 * - > 50 questions (51..200): Full A4 Portrait sheet (595 x 842 pt) dynamically compressed for 100/150/200 Q.
 */
object OmrTemplateGeometry {

    const val A4_ASPECT_RATIO = 842f / 595f // ~1.4151f
    const val HALF_A4_HEIGHT_OVER_WIDTH = 421f / 595f // ~0.7076f

    // Full A4 corners
    val CORNER_TL = NormalizedPoint(0.048f, 0.038f)
    val CORNER_TR = NormalizedPoint(0.952f, 0.038f)
    val CORNER_BR = NormalizedPoint(0.952f, 0.962f)
    val CORNER_BL = NormalizedPoint(0.048f, 0.962f)
    const val CORNER_SIZE = 0.026f

    val ORIENTATION_DOT_BR = NormalizedPoint(0.905f, 0.962f)
    val ORIENTATION_DOT_CHECK_TL = NormalizedPoint(0.095f, 0.038f)
    const val ORIENTATION_DOT_RADIUS = 0.010f

    // Half-A4 corners (595 x 421 pt landscape slip) with >=10 pt white quiet zones around all 4 squares
    private val HALF_CORNER_TL = NormalizedPoint(0.038f, 0.056f)
    private val HALF_CORNER_TR = NormalizedPoint(0.962f, 0.056f)
    private val HALF_CORNER_BR = NormalizedPoint(0.962f, 0.944f)
    private val HALF_CORNER_BL = NormalizedPoint(0.038f, 0.944f)
    private const val HALF_CORNER_SIZE = 0.024f
    private val HALF_ORIENTATION_DOT_BR = NormalizedPoint(0.916f, 0.944f)
    private val HALF_ORIENTATION_DOT_CHECK_TL = NormalizedPoint(0.084f, 0.056f)

    fun computeLayout(spec: OmrTemplateSpec): OmrTemplateLayout {
        return if (spec.questionCount <= 50) {
            computeHalfSheetLayout(spec)
        } else {
            computeFullSheetLayout(spec)
        }
    }

    /**
     * Half-A4 (595 x 421 pt) side-by-side layout:
     * Content stays inside x in [0.068..0.932], y in [0.054..0.892] so corner fiducials remain completely isolated.
     * Left panel (x: 0.068..0.348) = Student Info + Roll (0..9) + Paper Set.
     * Right panel (x: 0.360..0.932) = 3 crisp columns of Questions (1-17 | 18-34 | 35-50).
     */
    private fun computeHalfSheetLayout(spec: OmrTemplateSpec): OmrTemplateLayout {
        val headerBottomY = 0.172f
        val bodyBottomY = 0.892f

        // Roll digits inside bottom half of Left Panel
        val rollBoxLeft = 0.074f
        val rollBoxRight = 0.342f
        val rollGridTop = 0.388f
        val rollGridBottom = if (spec.setCount > 1) 0.782f else 0.870f
        val rollColStep = (rollBoxRight - rollBoxLeft) / spec.rollDigits
        val rollRowStep = (rollGridBottom - rollGridTop) / 10f
        val rollRadius = min(
            rollColStep * 0.33f,
            rollRowStep * 0.36f * HALF_A4_HEIGHT_OVER_WIDTH
        ).coerceAtMost(0.0092f)

        val rollColumns = (0 until spec.rollDigits).map { digitCol ->
            val cx = rollBoxLeft + rollColStep * (digitCol + 0.5f)
            (0..9).map { digit ->
                val cy = rollGridTop + rollRowStep * (digit + 0.5f)
                BubbleSlot(cx = cx, cy = cy, radius = rollRadius)
            }
        }

        // Paper Set bubbles at very bottom of Left Panel when setCount > 1
        val setBoxLeft = 0.112f
        val setBoxRight = 0.342f
        val setBoxTop = 0.794f
        val setBoxBottom = 0.884f
        val setBubbles = computeSetBubbles(
            setCount = spec.setCount,
            left = setBoxLeft,
            right = setBoxRight,
            top = setBoxTop,
            bottom = setBoxBottom,
            hOverW = HALF_A4_HEIGHT_OVER_WIDTH,
            maxRadiusSingleRow = 0.0090f,
            maxRadiusTwoRow = 0.0074f
        )

        // Question Grid on Right Panel: 3 balanced columns (up to 17 rows x 3 = 51 slots)
        val columnCount = 3
        val rowsPerColumn = ceil(spec.questionCount.toFloat() / columnCount).toInt().coerceAtLeast(1)
        val gridLeft = 0.363f
        val gridRight = 0.930f
        val gridTop = 0.228f
        val gridBottom = (gridTop + rowsPerColumn * 0.0385f).coerceIn(0.45f, 0.882f)

        val gridColWidth = (gridRight - gridLeft) / columnCount
        val qRowStep = (gridBottom - gridTop) / rowsPerColumn
        val numberFrac = 0.23f
        val optionAreaFraction = 0.72f
        val bubbleStepX = (gridColWidth * optionAreaFraction) / spec.optionCount
        val qBubbleRadius = min(
            bubbleStepX * 0.34f,
            qRowStep * 0.35f * HALF_A4_HEIGHT_OVER_WIDTH
        ).coerceAtMost(0.0110f)

        val questionRows = (1..spec.questionCount).map { qNum ->
            val zeroIdx = qNum - 1
            val colIdx = zeroIdx / rowsPerColumn
            val rowIdx = zeroIdx % rowsPerColumn
            val colStart = gridLeft + colIdx * gridColWidth
            val optionsStart = colStart + gridColWidth * numberFrac
            val cy = gridTop + qRowStep * (rowIdx + 0.5f)
            val slots = (0 until spec.optionCount).map { opt ->
                val cx = optionsStart + bubbleStepX * (opt + 0.5f)
                BubbleSlot(cx = cx, cy = cy, radius = qBubbleRadius)
            }
            QuestionRowLayout(questionNumber = qNum, bubbles = slots)
        }

        return OmrTemplateLayout(
            spec = spec,
            cornerTL = HALF_CORNER_TL,
            cornerTR = HALF_CORNER_TR,
            cornerBR = HALF_CORNER_BR,
            cornerBL = HALF_CORNER_BL,
            cornerSize = HALF_CORNER_SIZE,
            orientationDotBR = HALF_ORIENTATION_DOT_BR,
            orientationDotCheckTL = HALF_ORIENTATION_DOT_CHECK_TL,
            orientationDotRadius = ORIENTATION_DOT_RADIUS,
            headerBottomY = headerBottomY,
            candidateSectionBottomY = bodyBottomY,
            rollColumns = rollColumns,
            setBubbles = setBubbles,
            questionRows = questionRows,
            columnCount = columnCount,
            rowsPerColumn = rowsPerColumn,
            isHalfSheet = true,
            sheetAspectWOverH = 595f / 421f
        )
    }

    /**
     * Full A4 (595 x 842 pt) adaptive density layout for 100, 150, and 200 questions.
     * Exact coordinates preserved for full backward compatibility with printed sheets.
     */
    private fun computeFullSheetLayout(spec: OmrTemplateSpec): OmrTemplateLayout {
        val headerBottomY: Float
        val candidateSectionBottomY: Float
        val gridBottom: Float
        val columnCount = 4

        when {
            spec.questionCount <= 100 -> {
                headerBottomY = 0.136f
                candidateSectionBottomY = 0.348f
                gridBottom = 0.898f
            }
            spec.questionCount <= 150 -> {
                headerBottomY = 0.124f
                candidateSectionBottomY = 0.310f
                gridBottom = 0.906f
            }
            else -> {
                headerBottomY = 0.114f
                candidateSectionBottomY = 0.278f
                gridBottom = 0.914f
            }
        }

        val candTop = headerBottomY + 0.008f
        val candHeight = candidateSectionBottomY - candTop

        // Roll number grid on right half: x in [0.522, 0.938]
        val rollBoxLeft = 0.522f
        val rollBoxRight = 0.938f
        val rollHeaderSpan = (candHeight * 0.23f).coerceIn(0.034f, 0.050f)
        val rollGridTop = candTop + rollHeaderSpan
        val rollGridBottom = candidateSectionBottomY - 0.008f

        val colStep = (rollBoxRight - rollBoxLeft) / spec.rollDigits
        val rowStep = (rollGridBottom - rollGridTop) / 10f
        val rollRadius = min(
            colStep * 0.33f,
            rowStep * 0.36f * A4_ASPECT_RATIO
        ).coerceAtMost(0.0105f)

        val rollColumns = (0 until spec.rollDigits).map { digitCol ->
            val cx = rollBoxLeft + colStep * (digitCol + 0.5f)
            (0..9).map { digit ->
                val cy = rollGridTop + rowStep * (digit + 0.5f)
                BubbleSlot(cx = cx, cy = cy, radius = rollRadius)
            }
        }

        // Paper Set bubbles inside bottom of left half: x in [0.068, 0.488]
        val setHeight = if (spec.questionCount > 150) 0.042f else 0.056f
        val setBubbles = computeSetBubbles(
            setCount = spec.setCount,
            left = 0.068f,
            right = 0.488f,
            top = candidateSectionBottomY - setHeight,
            bottom = candidateSectionBottomY - 0.006f,
            hOverW = A4_ASPECT_RATIO,
            maxRadiusSingleRow = 0.0105f,
            maxRadiusTwoRow = 0.0090f
        )

        // Question Grid Zone
        val gridTop = candidateSectionBottomY + if (spec.questionCount > 150) 0.014f else 0.020f
        val gridLeft = 0.055f
        val gridRight = 0.945f

        val rowsPerColumn = ceil(spec.questionCount.toFloat() / columnCount).toInt().coerceAtLeast(1)
        val gridColWidth = (gridRight - gridLeft) / columnCount
        val qRowStep = (gridBottom - gridTop) / rowsPerColumn

        val numberFrac = 0.24f
        val optionAreaFraction = 0.71f
        val bubbleStepX = (gridColWidth * optionAreaFraction) / spec.optionCount
        val qBubbleRadius = min(
            bubbleStepX * 0.35f,
            qRowStep * 0.36f * A4_ASPECT_RATIO
        ).coerceAtMost(0.0135f)

        val questionRows = (1..spec.questionCount).map { qNum ->
            val zeroIdx = qNum - 1
            val colIdx = zeroIdx / rowsPerColumn
            val rowIdx = zeroIdx % rowsPerColumn
            val colStart = gridLeft + colIdx * gridColWidth
            val optionsStart = colStart + gridColWidth * numberFrac
            val cy = gridTop + qRowStep * (rowIdx + 0.5f)
            val slots = (0 until spec.optionCount).map { opt ->
                val cx = optionsStart + bubbleStepX * (opt + 0.5f)
                BubbleSlot(cx = cx, cy = cy, radius = qBubbleRadius)
            }
            QuestionRowLayout(questionNumber = qNum, bubbles = slots)
        }

        return OmrTemplateLayout(
            spec = spec,
            cornerTL = CORNER_TL,
            cornerTR = CORNER_TR,
            cornerBR = CORNER_BR,
            cornerBL = CORNER_BL,
            cornerSize = CORNER_SIZE,
            orientationDotBR = ORIENTATION_DOT_BR,
            orientationDotCheckTL = ORIENTATION_DOT_CHECK_TL,
            orientationDotRadius = ORIENTATION_DOT_RADIUS,
            headerBottomY = headerBottomY,
            candidateSectionBottomY = candidateSectionBottomY,
            rollColumns = rollColumns,
            setBubbles = setBubbles,
            questionRows = questionRows,
            columnCount = columnCount,
            rowsPerColumn = rowsPerColumn,
            isHalfSheet = false,
            sheetAspectWOverH = 595f / 842f
        )
    }

    private fun computeSetBubbles(
        setCount: Int,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        hOverW: Float,
        maxRadiusSingleRow: Float,
        maxRadiusTwoRow: Float
    ): List<BubbleSlot> {
        if (setCount <= 1) return emptyList()
        return if (setCount <= 5) {
            val step = (right - left) / setCount
            val r = min(step * 0.26f, (bottom - top) * 0.26f * hOverW).coerceAtMost(maxRadiusSingleRow)
            val cy = (top + bottom) * 0.56f
            (0 until setCount).map { idx ->
                BubbleSlot(cx = left + step * (idx + 0.5f), cy = cy, radius = r)
            }
        } else {
            val cols = 5
            val stepX = (right - left) / cols
            val stepY = (bottom - top) / 2f
            val r = min(stepX * 0.25f, stepY * 0.30f * hOverW).coerceAtMost(maxRadiusTwoRow)
            (0 until setCount).map { idx ->
                val row = idx / cols
                val col = idx % cols
                BubbleSlot(cx = left + stepX * (col + 0.5f), cy = top + stepY * (row + 0.54f), radius = r)
            }
        }
    }
}
