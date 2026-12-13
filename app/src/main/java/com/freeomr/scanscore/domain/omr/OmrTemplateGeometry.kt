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
 * Shared across PDF generation, Computer Vision bubble reading, and UI tap-to-correct overlays.
 * Note: Radii are expressed as fractions of page width (to maintain circular geometry in A4 595x842 aspect).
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
        val compact = spec.questionCount > 150
        val headerBottomY = if (compact) 0.118f else 0.132f
        val candidateSectionBottomY = if (compact) 0.295f else 0.335f

        // Roll number grid on right half: x in [0.515, 0.940]
        val rollBoxLeft = 0.525f
        val rollBoxRight = 0.935f
        val rollHeaderBottom = headerBottomY + 0.052f
        val rollGridTop = rollHeaderBottom + 0.010f
        val rollGridBottom = candidateSectionBottomY - 0.010f

        val colStep = (rollBoxRight - rollBoxLeft) / spec.rollDigits
        val rowStep = (rollGridBottom - rollGridTop) / 10f
        val rollRadius = min(
            colStep * 0.34f,
            rowStep * 0.36f * A4_ASPECT_RATIO
        ).coerceAtMost(0.0105f)

        val rollColumns = (0 until spec.rollDigits).map { digitCol ->
            val cx = rollBoxLeft + colStep * (digitCol + 0.5f)
            (0..9).map { digit ->
                val cy = rollGridTop + rowStep * (digit + 0.5f)
                BubbleSlot(cx = cx, cy = cy, radius = rollRadius)
            }
        }

        // Paper Set bubbles inside bottom of left half: x in [0.065, 0.485]
        val setBoxLeft = 0.068f
        val setBoxRight = 0.485f
        val setBoxTop = candidateSectionBottomY - 0.064f
        val setBoxBottom = candidateSectionBottomY - 0.010f
        val setBubbles = if (spec.setCount <= 1) {
            emptyList()
        } else if (spec.setCount <= 5) {
            val step = (setBoxRight - setBoxLeft) / spec.setCount
            val r = min(step * 0.28f, (setBoxBottom - setBoxTop) * 0.28f * A4_ASPECT_RATIO).coerceAtMost(0.0115f)
            val cy = (setBoxTop + setBoxBottom) * 0.55f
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
            val r = min(stepX * 0.26f, stepY * 0.32f * A4_ASPECT_RATIO).coerceAtMost(0.0095f)
            (0 until spec.setCount).map { idx ->
                val row = idx / cols
                val col = idx % cols
                BubbleSlot(
                    cx = setBoxLeft + stepX * (col + 0.5f),
                    cy = setBoxTop + stepY * (row + 0.52f),
                    radius = r
                )
            }
        }

        // Question Grid Zone
        val gridTop = candidateSectionBottomY + 0.022f
        val gridBottom = 0.928f
        val gridLeft = 0.055f
        val gridRight = 0.945f

        val columnCount = when {
            spec.questionCount <= 25 -> 2
            spec.questionCount <= 75 -> 3
            else -> 4
        }
        val rowsPerColumn = ceil(spec.questionCount.toFloat() / columnCount).toInt().coerceAtLeast(1)

        val gridColWidth = (gridRight - gridLeft) / columnCount
        val qRowStep = (gridBottom - gridTop) / rowsPerColumn

        // Within a question column: [0..0.24] is question number, [0.25..0.95] are option bubbles
        val optionAreaFraction = 0.70f
        val bubbleStepX = (gridColWidth * optionAreaFraction) / spec.optionCount
        val qBubbleRadius = min(
            bubbleStepX * 0.36f,
            qRowStep * 0.36f * A4_ASPECT_RATIO
        ).coerceAtMost(0.0135f)

        val questionRows = (1..spec.questionCount).map { qNum ->
            val zeroIdx = qNum - 1
            val colIdx = zeroIdx / rowsPerColumn
            val rowIdx = zeroIdx % rowsPerColumn
            val colStart = gridLeft + colIdx * gridColWidth
            val optionsStart = colStart + gridColWidth * 0.25f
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
