package com.freeomr.scanscore.domain.omr

import kotlin.math.abs

/**
 * Pure Kotlin 2D projective homography and bilinear perspective warp utilities.
 */
object PerspectiveMath {

    data class Point2D(val x: Float, val y: Float)

    /**
     * Solves 3x3 homography H mapping src[i] -> dst[i] for 4 non-collinear point pairs.
     * Returns 9-element row-major array [h00, h01, h02, h10, h11, h12, h20, h21, 1.0] or null if singular.
     */
    fun solveHomography(src: List<Point2D>, dst: List<Point2D>): DoubleArray? {
        if (src.size != 4 || dst.size != 4) return null
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val sx = src[i].x.toDouble()
            val sy = src[i].y.toDouble()
            val dx = dst[i].x.toDouble()
            val dy = dst[i].y.toDouble()

            a[2 * i][0] = sx
            a[2 * i][1] = sy
            a[2 * i][2] = 1.0
            a[2 * i][3] = 0.0
            a[2 * i][4] = 0.0
            a[2 * i][5] = 0.0
            a[2 * i][6] = -dx * sx
            a[2 * i][7] = -dx * sy
            a[2 * i][8] = dx

            a[2 * i + 1][0] = 0.0
            a[2 * i + 1][1] = 0.0
            a[2 * i + 1][2] = 0.0
            a[2 * i + 1][3] = sx
            a[2 * i + 1][4] = sy
            a[2 * i + 1][5] = 1.0
            a[2 * i + 1][6] = -dy * sx
            a[2 * i + 1][7] = -dy * sy
            a[2 * i + 1][8] = dy
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivotRow = col
            var maxVal = abs(a[col][col])
            for (r in (col + 1) until 8) {
                val v = abs(a[r][col])
                if (v > maxVal) {
                    maxVal = v
                    pivotRow = r
                }
            }
            if (maxVal < 1e-10) return null
            if (pivotRow != col) {
                val tmp = a[col]
                a[col] = a[pivotRow]
                a[pivotRow] = tmp
            }
            val pivot = a[col][col]
            for (c in col until 9) {
                a[col][c] /= pivot
            }
            for (r in 0 until 8) {
                if (r != col) {
                    val factor = a[r][col]
                    if (factor != 0.0) {
                        for (c in col until 9) {
                            a[r][c] -= factor * a[col][c]
                        }
                    }
                }
            }
        }

        return doubleArrayOf(
            a[0][8], a[1][8], a[2][8],
            a[3][8], a[4][8], a[5][8],
            a[6][8], a[7][8], 1.0
        )
    }

    fun project(h: DoubleArray, x: Float, y: Float, out: FloatArray) {
        val xd = x.toDouble()
        val yd = y.toDouble()
        val w = h[6] * xd + h[7] * yd + h[8]
        val invW = if (abs(w) < 1e-9) 1.0 else 1.0 / w
        out[0] = ((h[0] * xd + h[1] * yd + h[2]) * invW).toFloat()
        out[1] = ((h[3] * xd + h[4] * yd + h[5]) * invW).toFloat()
    }

    /**
     * Warps source ARGB pixels into destination canonical sheet dimensions using destination-to-source homography.
     */
    fun warpPerspectiveArgb(
        srcPixels: IntArray,
        srcW: Int,
        srcH: Int,
        dstToSrcH: DoubleArray,
        dstW: Int,
        dstH: Int
    ): IntArray {
        val out = IntArray(dstW * dstH)
        val pt = FloatArray(2)
        val h0 = dstToSrcH[0]; val h1 = dstToSrcH[1]; val h2 = dstToSrcH[2]
        val h3 = dstToSrcH[3]; val h4 = dstToSrcH[4]; val h5 = dstToSrcH[5]
        val h6 = dstToSrcH[6]; val h7 = dstToSrcH[7]; val h8 = dstToSrcH[8]

        for (dy in 0 until dstH) {
            val dyD = dy.toDouble()
            val rowOffset = dy * dstW
            val xBase = h1 * dyD + h2
            val yBase = h4 * dyD + h5
            val wBase = h7 * dyD + h8
            for (dx in 0 until dstW) {
                val dxD = dx.toDouble()
                val w = h6 * dxD + wBase
                val invW = if (abs(w) < 1e-9) 1.0 else 1.0 / w
                val sx = ((h0 * dxD + xBase) * invW).toFloat()
                val sy = ((h3 * dxD + yBase) * invW).toFloat()

                val x0 = sx.toInt()
                val y0 = sy.toInt()
                if (x0 >= 0 && x0 < srcW - 1 && y0 >= 0 && y0 < srcH - 1 && sx >= 0f && sy >= 0f) {
                    val fx = sx - x0
                    val fy = sy - y0
                    val idx00 = y0 * srcW + x0
                    val c00 = srcPixels[idx00]
                    val c10 = srcPixels[idx00 + 1]
                    val c01 = srcPixels[idx00 + srcW]
                    val c11 = srcPixels[idx00 + srcW + 1]

                    val w00 = (1f - fx) * (1f - fy)
                    val w10 = fx * (1f - fy)
                    val w01 = (1f - fx) * fy
                    val w11 = fx * fy

                    val r = (((c00 ushr 16) and 0xFF) * w00 + ((c10 ushr 16) and 0xFF) * w10 +
                            ((c01 ushr 16) and 0xFF) * w01 + ((c11 ushr 16) and 0xFF) * w11).toInt().coerceIn(0, 255)
                    val g = (((c00 ushr 8) and 0xFF) * w00 + ((c10 ushr 8) and 0xFF) * w10 +
                            ((c01 ushr 8) and 0xFF) * w01 + ((c11 ushr 8) and 0xFF) * w11).toInt().coerceIn(0, 255)
                    val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 +
                            (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).toInt().coerceIn(0, 255)
                    out[rowOffset + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    val cx = sx.toInt().coerceIn(0, srcW - 1)
                    val cy = sy.toInt().coerceIn(0, srcH - 1)
                    out[rowOffset + dx] = srcPixels[cy * srcW + cx]
                }
            }
        }
        return out
    }
}
