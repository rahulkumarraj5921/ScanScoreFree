package com.freeomr.scanscore.data.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * Pure vector Android Canvas renderer for the official ScanScoreFree brand mark.
 * Used as the crisp default logo on every OMR sheet PDF and Report PDF whenever
 * a coaching/school workspace has not uploaded a custom logo image.
 *
 * Matches ic_launcher_foreground.xml and ScanScoreBrandLogo visually while requiring
 * zero Context/resource lookups or intermediate bitmap allocations.
 */
object AppLogoCanvasRenderer {

    fun drawCircularAppLogo(
        canvas: Canvas,
        dst: RectF,
        ringColor: Int = Color.argb(215, 255, 255, 255),
        ringWidth: Float = 1.5f
    ) {
        val w = dst.width()
        val h = dst.height()
        if (w <= 1f || h <= 1f) return

        val saveCount = canvas.save()
        try {
            val clipPath = Path().apply { addOval(dst, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            drawLogoArt(canvas, dst.left, dst.top, w, h)
        } finally {
            canvas.restoreToCount(saveCount)
        }

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ringColor
            style = Paint.Style.STROKE
            strokeWidth = ringWidth
        }
        canvas.drawOval(dst, ringPaint)
    }

    private fun drawLogoArt(canvas: Canvas, ox: Float, oy: Float, w: Float, h: Float) {
        // Deep Emerald -> Royal Blue diagonal background badge
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                ox, oy, ox + w, oy + h,
                intArrayOf(0xFF0A2E23.toInt(), 0xFF13483A.toInt(), 0xFF1557A0.toInt()),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(ox, oy, ox + w, oy + h, bgPaint)

        // Soft center radial glow
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                ox + w * 0.5f, oy + h * 0.48f, w * 0.44f,
                intArrayOf(Color.argb(46, 255, 255, 255), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(ox + w * 0.5f, oy + h * 0.48f, w * 0.44f, glowPaint)

        // 4 Camera Scanner Viewfinder Corner Brackets
        val bkStroke = (w * 0.038f).coerceAtLeast(0.8f)
        val bkL = w * 0.16f
        val bkR = w * 0.84f
        val bkLen = w * 0.12f
        val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = bkStroke
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        fun bracket(path: Path, col: Int) {
            bracketPaint.color = col
            canvas.drawPath(path, bracketPaint)
        }
        bracket(Path().apply {
            moveTo(ox + bkL, oy + bkL + bkLen); lineTo(ox + bkL, oy + bkL); lineTo(ox + bkL + bkLen, oy + bkL)
        }, 0xFF6EE7B7.toInt())
        bracket(Path().apply {
            moveTo(ox + bkR - bkLen, oy + bkL); lineTo(ox + bkR, oy + bkL); lineTo(ox + bkR, oy + bkL + bkLen)
        }, 0xFF7DD3FC.toInt())
        bracket(Path().apply {
            moveTo(ox + bkL, oy + bkR - bkLen); lineTo(ox + bkL, oy + bkR); lineTo(ox + bkL + bkLen, oy + bkR)
        }, 0xFF7DD3FC.toInt())
        bracket(Path().apply {
            moveTo(ox + bkR - bkLen, oy + bkR); lineTo(ox + bkR, oy + bkR); lineTo(ox + bkR, oy + bkR - bkLen)
        }, 0xFF6EE7B7.toInt())

        // Shadow + Crisp White OMR Card
        val sheetL = ox + w * 0.27f
        val sheetT = oy + h * 0.20f
        val sheetW = w * 0.46f
        val sheetH = h * 0.59f
        val cr = w * 0.055f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(95, 4, 21, 16) }
        canvas.drawRoundRect(
            RectF(sheetL + w * 0.02f, sheetT + h * 0.024f, sheetL + sheetW + w * 0.02f, sheetT + sheetH + h * 0.024f),
            cr, cr, shadowPaint
        )
        val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRoundRect(RectF(sheetL, sheetT, sheetL + sheetW, sheetT + sheetH), cr, cr, whiteFill)

        // Royal Blue header bar inside sheet
        val blueFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1557A0.toInt() }
        canvas.drawRoundRect(
            RectF(sheetL + sheetW * 0.12f, sheetT + sheetH * 0.10f, sheetL + sheetW * 0.88f, sheetT + sheetH * 0.21f),
            w * 0.02f, h * 0.02f, blueFill
        )

        // 3x3 OMR Bubble Grid
        val dotR = (w * 0.038f).coerceAtLeast(0.75f)
        val emptyRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF94A3B8.toInt()
            style = Paint.Style.STROKE
            strokeWidth = (w * 0.020f).coerceAtLeast(0.55f)
        }
        val greenFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF16A34A.toInt() }
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                val cx = sheetL + sheetW * (0.24f + c * 0.26f)
                val cy = sheetT + sheetH * (0.37f + r * 0.20f)
                val isMarked = (r == 0 && c == 2) || (r == 1 && c == 1) || (r == 2 && c == 0)
                if (isMarked) {
                    canvas.drawCircle(cx, cy, dotR * 1.12f, if (r == 1) greenFill else blueFill)
                } else {
                    canvas.drawCircle(cx, cy, dotR, emptyRing)
                }
            }
        }

        // Laser Scan Halo + Crisp Beam
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(72, 74, 222, 128) }
        canvas.drawRect(ox + w * 0.16f, oy + h * 0.458f, ox + w * 0.84f, oy + h * 0.532f, haloPaint)
        val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF22C55E.toInt()
            strokeWidth = (w * 0.030f).coerceAtLeast(0.75f)
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(ox + w * 0.15f, oy + h * 0.495f, ox + w * 0.85f, oy + h * 0.495f, beamPaint)

        // Verified Checkmark Badge (bottom-right)
        val bcx = ox + w * 0.70f
        val bcy = oy + h * 0.72f
        canvas.drawCircle(bcx, bcy, w * 0.115f, whiteFill)
        canvas.drawCircle(bcx, bcy, w * 0.092f, greenFill)
        val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (w * 0.028f).coerceAtLeast(0.65f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val checkPath = Path().apply {
            moveTo(bcx - w * 0.043f, bcy + h * 0.002f)
            lineTo(bcx - w * 0.011f, bcy + h * 0.034f)
            lineTo(bcx + w * 0.047f, bcy - h * 0.030f)
        }
        canvas.drawPath(checkPath, checkPaint)
    }
}
