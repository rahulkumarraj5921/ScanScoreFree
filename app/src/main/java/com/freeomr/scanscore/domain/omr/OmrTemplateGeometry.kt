package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.domain.model.BubbleSlot
import com.freeomr.scanscore.domain.model.NormalizedPoint
import com.freeomr.scanscore.domain.model.OmrTemplateLayout
import com.freeomr.scanscore.domain.model.OmrTemplateSpec
import com.freeomr.scanscore.domain.model.QuestionRowLayout
import kotlin.math.ceil
import kotlin.math.min

/**
 * Single source of truth for normalized [0..1] A4 OMR sheet coordinates.
 * Automatically compresses header, candidate/roll section, and question grid spacing
 * across 50, 100, 150, and 200 objective question layouts.
 */
object OmrTemplateGeometry {

    const val A4_ASPECT_RATIO = 842f / 595f // ~1.4151f

    val CORNER_TL = NormalizedPoint(0.048f, 0.038f)
    val CORNER_TR = NormalizedPoint(0.952f, 0.038f)
    val CORNER_BR = NormalizedPoint(0.952f, 0.962f)
    val CORNER_BL = NormalizedPoint(0.048f, 0.962f)
    const val CORNER_SIZE = 0.026f

    val ORIENTATION_DOT_BR = NormalizedPoint(0.905f, 0.962f)
    val ORIENTATION_DOT_CHECK_TL = NormalizedPoint(0.095f, 0.038f)
    const val ORIENTATION_DOT_RADIUS = 0.010f

    fun computeLayout(spec: OmrTemplateSpec): OmrTemplateLayout {
        // 4 adaptive density tiers so 50, 100, 150, and 200 questions compress cleanly onto 1 A4 sheet
        val headerBottomY: Float
        val candidateSectionBottomY: Float
        val gridBottom: Float
        val columnCount: Int

        when {
            spec.questionCount <= 50 -> {
                headerBottomY = 0.136f
                candidateSectionBottomY = 0.348f
                val rows50 = ceil(spec.questionCount / 4.0).toInt().coerceAtLeast(1)
                gridBottom = (candidateSectionBottomY + 0.020f + rows50 * 0.0225f)
                    .coerceIn(candidateSectionBottomY + 0.140f, 0.675f)
                columnCount = 4
            }
            spec.questionCount <= 100 -> {
                headerBottomY = 0.136f
                candidateSectionBottomY = 0.348f
                gridBottom = 0.898f
                columnCount = 4
            }
            spec.questionCount <= 150 -> {
                headerBottomY = 0.124f
                candidateSectionBottomY = 0.310f
                gridBottom = 0.906f
                columnCount = 4
            }
            else -> {
                headerBottomY = 0.114f
                candidateSectionBottomY = 0.278f
                gridBottom = 0.914f
                columnCount = 4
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

        // Paper Set bubbles inside bottom of left half: x in [0.065, 0.488]
        val setBoxLeft = 0.068f
        val setBoxRight = 0.488f
        val setHeight = if (spec.questionCount > 150) 0.042f else 0.056f
        val setBoxTop = candidateSectionBottomY - setHeight
        val setBoxBottom = candidateSectionBottomY - 0.006f
        val setBubbles = if (spec.setCount <= 1) {
            emptyList()
        } else if (spec.setCount <= 5) {
            val step = (setBoxRight - setBoxLeft) / spec.setCount
            val r = min(step * 0.26f, (setBoxBottom - setBoxTop) * 0.26f * A4_ASPECT_RATIO).coerceAtMost(0.0105f)
            val cy = (setBoxTop + setBoxBottom) * 0.56f
            (0 until spec.setCount).map { idx ->
                BubbleSlot(
                    cx = setBoxLeft + step * (idx + 0.5f),
                    cy = cy,
                    radius = r
                )
            }
        } else {
            val cols = 5
            val stepX = (setBoxRight - setBoxLeft) / cols
            val stepY = (setBoxBottom - setBoxTop) / 2f
            val r = min(stepX * 0.25f, stepY * 0.30f * A4_ASPECT_RATIO).coerceAtMost(0.0090f)
            (0 until spec.setCount).map { idx ->
                val row = idx / cols
                val col = idx % cols
                BubbleSlot(
                    cx = setBoxLeft + stepX * (col + 0.5f),
                    cy = setBoxTop + stepY * (row + 0.54f),
                    radius = r
                )
            }
        }

        // Question Grid Zone (keeps exact 100/150/200Q coordinates backward-compatible with printed sheets)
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
            rowsPerColumn = rowsPerColumn
        )
    }
}
