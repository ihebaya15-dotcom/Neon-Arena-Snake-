package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.game.model.EyeStyle
import com.example.game.model.SnakeSkin
import com.example.game.model.TrailStyle
import com.example.game.model.Vec2
import com.example.ui.theme.SpaceObsidian
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val QuantizedTrailStrokes: Array<Stroke> = Array(48) { idx ->
    Stroke(
        width = (idx + 2) * 0.5f,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )
}

private fun quantizedStroke(targetWidth: Float): Stroke {
    val idx = ((targetWidth * 2f).roundToInt() - 2).coerceIn(0, QuantizedTrailStrokes.lastIndex)
    return QuantizedTrailStrokes[idx]
}

/**
 * Reusable geometry and [Path] workspace for zero-allocation 60 FPS organic snake rendering.
 */
class SnakeRibbonBuffer(initialCapacity: Int = 128) {
    var xs = FloatArray(initialCapacity)
        private set
    var ys = FloatArray(initialCapacity)
        private set
    var radii = FloatArray(initialCapacity)
        private set
    var normX = FloatArray(initialCapacity)
        private set
    var normY = FloatArray(initialCapacity)
        private set
    var pointCount: Int = 0
    var baseBodyRadius: Float = 12f
        private set

    // Reusable twin-tail branch geometry (zero heap allocations during 60 FPS draw calls)
    var branchUpperXs = FloatArray(32)
        private set
    var branchUpperYs = FloatArray(32)
        private set
    var branchLowerXs = FloatArray(32)
        private set
    var branchLowerYs = FloatArray(32)
        private set
    var branchRadii = FloatArray(32)
        private set
    var branchUpperNormX = FloatArray(32)
        private set
    var branchUpperNormY = FloatArray(32)
        private set
    var branchLowerNormX = FloatArray(32)
        private set
    var branchLowerNormY = FloatArray(32)
        private set
    var branchPointCount: Int = 0

    val glowPath = Path()
    val outerBodyPath = Path()
    val innerBodyPath = Path()
    val secondaryWavePath = Path()
    val scalePath = Path()
    val corePath = Path()
    val headPath = Path()
    val headInnerPath = Path()
    val visorPath = Path()
    val trailBackPath = Path()
    val trailFrontPath = Path()

    fun ensureCapacity(required: Int) {
        if (required <= xs.size) return
        var newCap = xs.size.coerceAtLeast(32)
        while (newCap < required) {
            newCap *= 2
        }
        xs = FloatArray(newCap)
        ys = FloatArray(newCap)
        radii = FloatArray(newCap)
        normX = FloatArray(newCap)
        normY = FloatArray(newCap)
    }

    fun ensureBranchCapacity(required: Int) {
        if (required <= branchUpperXs.size) return
        var newCap = branchUpperXs.size.coerceAtLeast(32)
        while (newCap < required) {
            newCap *= 2
        }
        branchUpperXs = FloatArray(newCap)
        branchUpperYs = FloatArray(newCap)
        branchLowerXs = FloatArray(newCap)
        branchLowerYs = FloatArray(newCap)
        branchRadii = FloatArray(newCap)
        branchUpperNormX = FloatArray(newCap)
        branchUpperNormY = FloatArray(newCap)
        branchLowerNormX = FloatArray(newCap)
        branchLowerNormY = FloatArray(newCap)
    }

    /**
     * Populates [SnakeRibbonBuffer] from an Arena [Vec2] segment slice (`segments[0]` = head).
     */
    fun loadFromArenaSegments(
        segments: List<Vec2>,
        startIndex: Int,
        endIndex: Int,
        bodyRadius: Float,
        headX: Float,
        headY: Float,
    ) {
        baseBodyRadius = bodyRadius
        val spanCount = (endIndex - startIndex + 1).coerceAtLeast(0)
        if (spanCount < 2) {
            pointCount = 0
            branchPointCount = 0
            return
        }
        ensureCapacity(spanCount)
        val lastGlobalIndex = segments.lastIndex
        var outIdx = 0
        for (idx in startIndex..endIndex) {
            val seg = segments[idx]
            if (idx == 0) {
                xs[outIdx] = headX
                ys[outIdx] = headY
            } else {
                xs[outIdx] = seg.x
                ys[outIdx] = seg.y
            }
            val distFromTail = lastGlobalIndex - idx
            radii[outIdx] = bodyRadius * computeBodyRadiusMultiplier(distFromTail)
            outIdx++
        }
        pointCount = outIdx
        branchPointCount = 0
        computeSpineNormals(xs, ys, normX, normY, pointCount)
    }

    internal fun loadFromPreviewWave(
        width: Float,
        height: Float,
        wavePhase: Float,
        bodyRadius: Float,
        segmentCount: Int = 18,
        amplitudeFraction: Float = 0.21f,
        headXFraction: Float = 0.21f,
        tailXFraction: Float = 0.84f,
    ) {
        baseBodyRadius = bodyRadius
        val tailX = width * tailXFraction
        val headX = width * headXFraction
        val centerY = height * 0.5f
        val amplitude = height * amplitudeFraction
        ensureCapacity(segmentCount)
        for (i in 0 until segmentCount) {
            val waveIdx = (segmentCount - 1) - i
            val t = waveIdx.toFloat() / (segmentCount - 1)
            xs[i] = tailX + (headX - tailX) * t
            ys[i] = centerY + sin(wavePhase + t * 4.5f) * amplitude
            val distFromTail = (segmentCount - 1) - i
            radii[i] = bodyRadius * computeBodyRadiusMultiplier(distFromTail)
        }
        pointCount = segmentCount
        branchPointCount = 0
        computeSpineNormals(xs, ys, normX, normY, pointCount)
    }

    /**
     * Populates [SnakeRibbonBuffer] for a Store Trail showcase card: thick trunk enters off the
     * left border (`xs[0]`) and tapers cleanly toward the right tip (`xs[last]`), with gentle
     * S-wave curvature bounded comfortably inside the card height.
     */
    internal fun loadFromTrailCardWave(
        width: Float,
        height: Float,
        bodyRadius: Float,
        isTwinTail: Boolean,
        segmentCount: Int = if (isTwinTail) 22 else 16,
        amplitudeFraction: Float = if (isTwinTail) 0.10f else 0.12f,
    ) {
        baseBodyRadius = bodyRadius
        val leftAnchorX = -bodyRadius * 0.45f
        val rightTipX = width * (if (isTwinTail) 0.88f else 0.86f)
        val centerY = height * 0.5f
        val amplitude = height * amplitudeFraction
        ensureCapacity(segmentCount)
        for (i in 0 until segmentCount) {
            val t = i.toFloat() / (segmentCount - 1)
            xs[i] = leftAnchorX + (rightTipX - leftAnchorX) * t
            ys[i] = if (isTwinTail) {
                val damp = (1f - t * 1.15f).coerceIn(0.12f, 1f)
                centerY + sin(t * 4.4f - 0.65f) * amplitude * damp
            } else {
                centerY + sin(t * 4.2f - 0.72f) * amplitude
            }
            val distFromTail = (segmentCount - 1) - i
            radii[i] = bodyRadius * computeBodyRadiusMultiplier(distFromTail)
        }
        pointCount = segmentCount
        branchPointCount = 0
        computeSpineNormals(xs, ys, normX, normY, pointCount)
    }

    /**
     * Populates [SnakeRibbonBuffer] for a Store Eye showcase card: a short curved neck enters
     * cleanly from the right border (`xs[last]`) into the sculpted 3D oval head (`xs[0]`) facing left.
     */
    internal fun loadFromEyeCardNeck(
        width: Float,
        height: Float,
        bodyRadius: Float,
        segmentCount: Int = 8,
    ) {
        baseBodyRadius = bodyRadius
        val headX = width * 0.44f
        val rightAnchorX = width + bodyRadius * 0.35f
        val centerY = height * 0.5f
        val amplitude = height * 0.08f
        ensureCapacity(segmentCount)
        for (i in 0 until segmentCount) {
            val t = i.toFloat() / (segmentCount - 1)
            xs[i] = headX + (rightAnchorX - headX) * t
            ys[i] = centerY + sin(t * 2.5f - 0.35f) * amplitude
            radii[i] = bodyRadius * (0.98f - 0.06f * t)
        }
        pointCount = segmentCount
        branchPointCount = 0
        computeSpineNormals(xs, ys, normX, normY, pointCount)
    }

    internal fun prepareTwinTailBranches(
        startSegmentIndex: Int,
        totalSegments: Int,
        splitGlobalIdx: Int,
        maxSpread: Float,
    ): Int {
        val count = pointCount
        if (count < 2) {
            branchPointCount = 0
            return count
        }
        val splitLocalIdx = splitGlobalIdx - startSegmentIndex
        val trunkCount = when {
            splitLocalIdx >= count - 1 -> {
                branchPointCount = 0
                return count
            }
            splitLocalIdx <= 0 -> 0
            else -> splitLocalIdx + 1
        }

        // Keep trunk full-bodied right into the Y-junction rather than pre-tapering to a point
        val trunkKeepLimit = if (trunkCount > 0) trunkCount else 0
        for (i in 0 until trunkKeepLimit) {
            val approach = if (splitLocalIdx > 0) (i.toFloat() / splitLocalIdx.toFloat()).coerceIn(0f, 1f) else 1f
            val blendAtSplit = if (approach > 0.78f) {
                val k = (approach - 0.78f) / 0.22f
                1f - 0.14f * (k * k * (3f - 2f * k))
            } else {
                1f
            }
            radii[i] = baseBodyRadius * blendAtSplit
        }

        val branchStartLocal = (splitLocalIdx - 1).coerceIn(0, count - 1)
        val bCount = count - branchStartLocal
        if (bCount < 2) {
            branchPointCount = 0
            return count
        }

        ensureBranchCapacity(bCount)
        val forkSpan = ((totalSegments - 1) - splitGlobalIdx).coerceAtLeast(1).toFloat()
        var out = 0
        for (i in branchStartLocal until count) {
            val globalIdx = startSegmentIndex + i
            val u = ((globalIdx - splitGlobalIdx).toFloat() / forkSpan).coerceIn(0f, 1f)
            val spread = computeTwinTailLateralSpread(u, maxSpread)
            val bRadius = baseBodyRadius * computeTwinBranchRadiusMultiplier(u)
            val nx = normX[i]
            val ny = normY[i]
            branchUpperXs[out] = xs[i] + nx * spread
            branchUpperYs[out] = ys[i] + ny * spread
            branchLowerXs[out] = xs[i] - nx * spread
            branchLowerYs[out] = ys[i] - ny * spread
            branchRadii[out] = bRadius
            out++
        }
        branchPointCount = out
        computeSpineNormals(branchUpperXs, branchUpperYs, branchUpperNormX, branchUpperNormY, out)
        computeSpineNormals(branchLowerXs, branchLowerYs, branchLowerNormX, branchLowerNormY, out)
        return trunkCount
    }

    private fun computeSpineNormals(
        px: FloatArray,
        py: FloatArray,
        outNx: FloatArray,
        outNy: FloatArray,
        count: Int,
    ) {
        if (count < 2) return
        var prevNx = 0f
        var prevNy = 1f
        for (i in 0 until count) {
            val prevIdx = (i - 1).coerceAtLeast(0)
            val nextIdx = (i + 1).coerceAtMost(count - 1)
            val tx = px[nextIdx] - px[prevIdx]
            val ty = py[nextIdx] - py[prevIdx]
            val len = hypot(tx, ty)
            if (len > 0.001f) {
                val nx = -ty / len
                val ny = tx / len
                outNx[i] = nx
                outNy[i] = ny
                prevNx = nx
                prevNy = ny
            } else {
                outNx[i] = prevNx
                outNy[i] = prevNy
            }
        }
    }
}

/**
 * Keeps the main snake body uniform and full-bodied, tapering smoothly across only
 * the final [tailTaperSegments] (5-6) segments down to a graceful pointed tail tip.
 */
internal fun computeBodyRadiusMultiplier(
    distFromTailSegments: Int,
    tailTaperSegments: Int = DEFAULT_TAIL_TAPER_SEGMENTS,
): Float {
    if (distFromTailSegments >= tailTaperSegments) return 1.0f
    if (distFromTailSegments <= 0) return 0.14f
    val t = (distFromTailSegments.toFloat() / tailTaperSegments.toFloat()).coerceIn(0f, 1f)
    val smooth = t * t * (3f - 2f * t)
    return 0.14f + 0.86f * smooth
}

internal fun computeTwinTailSplitIndex(
    totalSegments: Int,
    isTrailCardPreview: Boolean = false,
): Int {
    if (totalSegments <= 4) return totalSegments
    if (isTrailCardPreview) {
        return (totalSegments * 0.45f).roundToInt().coerceIn(4, totalSegments - 5)
    }
    val branchSegments = (totalSegments * 0.23f).roundToInt().coerceIn(4, 24)
    return (totalSegments - branchSegments).coerceIn(3, totalSegments - 4)
}

internal fun computeTwinTailLateralSpread(u: Float, maxSpread: Float): Float {
    if (u <= 0f) return 0f
    val clampedU = u.coerceIn(0f, 1f)
    val smoothWindow = (clampedU * 2.8f).coerceIn(0f, 1f)
    val entry = smoothWindow * smoothWindow * (3f - 2f * smoothWindow)
    return maxSpread * sin(clampedU * 2.25f) * (0.18f + 0.82f * entry)
}

internal fun computeTwinBranchRadiusMultiplier(u: Float): Float {
    val clampedU = u.coerceIn(0f, 1f)
    val smooth = clampedU * clampedU * (3f - 2f * clampedU)
    return 0.84f - 0.70f * smooth
}

private const val DEFAULT_TAIL_TAPER_SEGMENTS = 6
private const val RAD_TO_DEG = (180.0 / PI).toFloat()

private fun buildContinuousRibbonPathFromArrays(
    targetPath: Path,
    px: FloatArray,
    py: FloatArray,
    pr: FloatArray,
    pnx: FloatArray,
    pny: FloatArray,
    count: Int,
    widthScale: Float,
    isTailTipIncluded: Boolean,
    tailTipExtendFactor: Float,
    waveModulation: Boolean = false,
    startSegmentIndex: Int = 0,
    worldTime: Float = 0f,
) {
    targetPath.reset()
    if (count < 2) return

    fun halfWidthAt(idx: Int): Float {
        val base = pr[idx] * widthScale
        if (!waveModulation) return base
        val wave = 0.5f + 0.5f * sin((startSegmentIndex + idx) * 0.62f - worldTime * 3.4f)
        return base * (0.20f + 0.68f * wave)
    }

    val r0 = halfWidthAt(0)
    val startLx = px[0] + pnx[0] * r0
    val startLy = py[0] + pny[0] * r0
    targetPath.moveTo(startLx, startLy)

    // Left edge forward from headward anchor toward tail
    for (i in 1 until count - 1) {
        val r = halfWidthAt(i)
        val cx = px[i] + pnx[i] * r
        val cy = py[i] + pny[i] * r
        val nextR = halfWidthAt(i + 1)
        val nextX = px[i + 1] + pnx[i + 1] * nextR
        val nextY = py[i + 1] + pny[i + 1] * nextR
        targetPath.quadraticTo(cx, cy, (cx + nextX) * 0.5f, (cy + nextY) * 0.5f)
    }

    val last = count - 1
    val rLast = halfWidthAt(last)
    val lastLx = px[last] + pnx[last] * rLast
    val lastLy = py[last] + pny[last] * rLast
    val lastRx = px[last] - pnx[last] * rLast
    val lastRy = py[last] - pny[last] * rLast

    if (isTailTipIncluded) {
        val dx = px[last] - px[last - 1]
        val dy = py[last] - py[last - 1]
        val len = hypot(dx, dy).coerceAtLeast(0.001f)
        val tipExtend = (rLast * tailTipExtendFactor).coerceAtLeast(1.5f)
        val tipX = px[last] + (dx / len) * tipExtend
        val tipY = py[last] + (dy / len) * tipExtend
        targetPath.lineTo(lastLx, lastLy)
        targetPath.quadraticTo(tipX, tipY, lastRx, lastRy)
    } else {
        targetPath.lineTo(lastLx, lastLy)
        targetPath.lineTo(lastRx, lastRy)
    }

    // Right edge backward from tail toward headward anchor
    for (i in count - 2 downTo 1) {
        val r = halfWidthAt(i)
        val cx = px[i] - pnx[i] * r
        val cy = py[i] - pny[i] * r
        val prevR = halfWidthAt(i - 1)
        val prevX = px[i - 1] - pnx[i - 1] * prevR
        val prevY = py[i - 1] - pny[i - 1] * prevR
        targetPath.quadraticTo(cx, cy, (cx + prevX) * 0.5f, (cy + prevY) * 0.5f)
    }

    val startRx = px[0] - pnx[0] * r0
    val startRy = py[0] - pny[0] * r0
    targetPath.lineTo(startRx, startRy)
    targetPath.close()
}

private fun buildScaleTexturePathFromArrays(
    targetPath: Path,
    px: FloatArray,
    py: FloatArray,
    pr: FloatArray,
    pnx: FloatArray,
    pny: FloatArray,
    count: Int,
    startSegmentIndex: Int,
    isTailTipIncluded: Boolean,
) {
    targetPath.reset()
    val maxIdx = if (isTailTipIncluded) count - 4 else count - 2
    if (maxIdx < 2) return

    var i = if ((startSegmentIndex and 1) == 0) 2 else 1
    while (i <= maxIdx) {
        val r = pr[i]
        if (r > 3.5f) {
            val cx = px[i]
            val cy = py[i]
            val nx = pnx[i]
            val ny = pny[i]
            val hx = px[i - 1] - cx
            val hy = py[i - 1] - cy
            val hLen = hypot(hx, hy).coerceAtLeast(0.001f)
            val fwdX = hx / hLen
            val fwdY = hy / hLen

            val flankW = r * 0.66f
            val backStep = r * 0.34f
            val peakStep = r * 0.38f

            val lx = cx + nx * flankW - fwdX * backStep
            val ly = cy + ny * flankW - fwdY * backStep
            val rx = cx - nx * flankW - fwdX * backStep
            val ry = cy - ny * flankW - fwdY * backStep
            val pxPeak = cx + fwdX * peakStep
            val pyPeak = cy + fwdY * peakStep

            targetPath.moveTo(lx, ly)
            targetPath.quadraticTo(pxPeak, pyPeak, rx, ry)
        }
        i += 2
    }
}

private fun SnakeRibbonBuffer.sampleGlobalSpinePoint(
    globalPos: Float,
    startSegmentIndex: Int,
): SampledSpinePoint? {
    val count = pointCount
    if (count < 2) return null
    val localF = globalPos - startSegmentIndex.toFloat()
    if (localF < 0f || localF > (count - 1).toFloat()) return null
    val i0 = localF.toInt().coerceIn(0, count - 2)
    val frac = (localF - i0).coerceIn(0f, 1f)
    val x = xs[i0] + (xs[i0 + 1] - xs[i0]) * frac
    val y = ys[i0] + (ys[i0 + 1] - ys[i0]) * frac
    val r = radii[i0] + (radii[i0 + 1] - radii[i0]) * frac
    val dx = xs[i0 + 1] - xs[i0]
    val dy = ys[i0 + 1] - ys[i0]
    val len = hypot(dx, dy).coerceAtLeast(0.001f)
    val tx = dx / len
    val ty = dy / len
    val nx = normX[i0] + (normX[i0 + 1] - normX[i0]) * frac
    val ny = normY[i0] + (normY[i0 + 1] - normY[i0]) * frac
    val nLen = hypot(nx, ny).coerceAtLeast(0.001f)
    return SampledSpinePoint(x, y, tx, ty, nx / nLen, ny / nLen, r)
}

private data class SampledSpinePoint(
    val x: Float,
    val y: Float,
    val tx: Float,
    val ty: Float,
    val nx: Float,
    val ny: Float,
    val radius: Float,
)

/**
 * Renders the continuous organic snake body (outer glow, 3D cylindrical shaded fill,
 * undulating primary/secondary color wave, subtle scale pattern, core highlight, and
 * 3D over/under trail effects or Y-bifurcated twin tails) and optionally the sculpted oval head + eyes.
 */
fun DrawScope.drawOrganicSnake(
    buffer: SnakeRibbonBuffer,
    skin: SnakeSkin,
    trailStyle: TrailStyle,
    eyeStyle: EyeStyle,
    isBoosting: Boolean,
    worldTime: Float,
    shieldAlpha: Float,
    startSegmentIndex: Int,
    totalSegments: Int,
    isTailTipIncluded: Boolean,
    drawHead: Boolean,
    headCenter: Offset,
    headRadius: Float,
    headAngleRadians: Float,
    isTrailCardPreview: Boolean = false,
) {
    if (buffer.pointCount >= 2) {
        val boostGlowScale = if (isBoosting) 1.56f else 1.36f
        val glowAlpha = when (trailStyle) {
            TrailStyle.CLASSIC_GLOW -> if (isBoosting) 0.34f else 0.18f
            TrailStyle.PLASMA_SPARKS -> if (isBoosting) 0.32f else 0.20f
            TrailStyle.PULSE_RINGS -> if (isBoosting) 0.30f else 0.19f
            TrailStyle.STARLIGHT_RIBBON -> if (isBoosting) 0.32f else 0.21f
            TrailStyle.TWIN_TAIL -> if (isBoosting) 0.36f else 0.22f
        } * shieldAlpha

        val twinTrunkCount = if (trailStyle == TrailStyle.TWIN_TAIL) {
            val splitGlobalIdx = computeTwinTailSplitIndex(
                totalSegments = totalSegments,
                isTrailCardPreview = isTrailCardPreview,
            )
            buffer.prepareTwinTailBranches(
                startSegmentIndex = startSegmentIndex,
                totalSegments = totalSegments,
                splitGlobalIdx = splitGlobalIdx,
                maxSpread = buffer.baseBodyRadius * (if (isTrailCardPreview) 2.10f else 2.25f),
            )
        } else {
            buffer.branchPointCount = 0
            buffer.pointCount
        }
        val hasTwinBranches = trailStyle == TrailStyle.TWIN_TAIL && buffer.branchPointCount >= 2

        fun drawRibbonLayerForActiveGeometry(
            targetPath: Path,
            widthScale: Float,
            tailTipExtendFactor: Float,
            color: Color,
            stroke: Stroke? = null,
            waveModulation: Boolean = false,
        ) {
            if (hasTwinBranches) {
                if (twinTrunkCount >= 2) {
                    buildContinuousRibbonPathFromArrays(
                        targetPath = targetPath,
                        px = buffer.xs,
                        py = buffer.ys,
                        pr = buffer.radii,
                        pnx = buffer.normX,
                        pny = buffer.normY,
                        count = twinTrunkCount,
                        widthScale = widthScale,
                        isTailTipIncluded = false,
                        tailTipExtendFactor = tailTipExtendFactor,
                        waveModulation = waveModulation,
                        startSegmentIndex = startSegmentIndex,
                        worldTime = worldTime,
                    )
                    if (stroke != null) {
                        drawPath(path = targetPath, color = color, style = stroke)
                    } else {
                        drawPath(path = targetPath, color = color)
                    }
                }
                val bCount = buffer.branchPointCount
                buildContinuousRibbonPathFromArrays(
                    targetPath = targetPath,
                    px = buffer.branchUpperXs,
                    py = buffer.branchUpperYs,
                    pr = buffer.branchRadii,
                    pnx = buffer.branchUpperNormX,
                    pny = buffer.branchUpperNormY,
                    count = bCount,
                    widthScale = widthScale,
                    isTailTipIncluded = isTailTipIncluded,
                    tailTipExtendFactor = tailTipExtendFactor,
                    waveModulation = waveModulation,
                    startSegmentIndex = startSegmentIndex,
                    worldTime = worldTime,
                )
                if (stroke != null) {
                    drawPath(path = targetPath, color = color, style = stroke)
                } else {
                    drawPath(path = targetPath, color = color)
                }
                buildContinuousRibbonPathFromArrays(
                    targetPath = targetPath,
                    px = buffer.branchLowerXs,
                    py = buffer.branchLowerYs,
                    pr = buffer.branchRadii,
                    pnx = buffer.branchLowerNormX,
                    pny = buffer.branchLowerNormY,
                    count = bCount,
                    widthScale = widthScale,
                    isTailTipIncluded = isTailTipIncluded,
                    tailTipExtendFactor = tailTipExtendFactor,
                    waveModulation = waveModulation,
                    startSegmentIndex = startSegmentIndex,
                    worldTime = worldTime,
                )
                if (stroke != null) {
                    drawPath(path = targetPath, color = color, style = stroke)
                } else {
                    drawPath(path = targetPath, color = color)
                }
            } else {
                buildContinuousRibbonPathFromArrays(
                    targetPath = targetPath,
                    px = buffer.xs,
                    py = buffer.ys,
                    pr = buffer.radii,
                    pnx = buffer.normX,
                    pny = buffer.normY,
                    count = twinTrunkCount,
                    widthScale = widthScale,
                    isTailTipIncluded = isTailTipIncluded && (twinTrunkCount == buffer.pointCount),
                    tailTipExtendFactor = tailTipExtendFactor,
                    waveModulation = waveModulation,
                    startSegmentIndex = startSegmentIndex,
                    worldTime = worldTime,
                )
                if (stroke != null) {
                    drawPath(path = targetPath, color = color, style = stroke)
                } else {
                    drawPath(path = targetPath, color = color)
                }
            }
        }

        // 1. Continuous outer neon glow + Back 3D trail layer (behind snake body)
        drawRibbonLayerForActiveGeometry(
            targetPath = buffer.glowPath,
            widthScale = boostGlowScale,
            tailTipExtendFactor = 1.65f,
            color = skin.glowColor.copy(alpha = glowAlpha),
        )
        drawTrailEffectsBack(
            buffer = buffer,
            skin = skin,
            trailStyle = trailStyle,
            isBoosting = isBoosting,
            worldTime = worldTime,
            shieldAlpha = shieldAlpha,
            startSegmentIndex = startSegmentIndex,
            totalSegments = totalSegments,
            isTrailCardPreview = isTrailCardPreview,
        )

        // 2. Darkened 3D outer rim FIRST, then deep flank silhouette ON TOP so Y-junction has zero seam lines
        val rimStroke = quantizedStroke((buffer.baseBodyRadius * 0.13f).coerceIn(1.4f, 3.2f))
        drawRibbonLayerForActiveGeometry(
            targetPath = buffer.outerBodyPath,
            widthScale = 1.0f,
            tailTipExtendFactor = 2.0f,
            color = Color(0xFF040711).copy(alpha = 0.55f * shieldAlpha),
            stroke = rimStroke,
        )
        val deepFlankColor = lerp(skin.primaryColor, SpaceObsidian, 0.42f)
        drawRibbonLayerForActiveGeometry(
            targetPath = buffer.outerBodyPath,
            widthScale = 1.0f,
            tailTipExtendFactor = 2.0f,
            color = deepFlankColor.copy(alpha = shieldAlpha),
        )

        // 3. Smooth primary body fill inset for cylindrical volume
        drawRibbonLayerForActiveGeometry(
            targetPath = buffer.innerBodyPath,
            widthScale = 0.86f,
            tailTipExtendFactor = 1.75f,
            color = skin.primaryColor.copy(alpha = shieldAlpha),
        )

        // 4. Undulating flowing secondaryColor blend along the spine
        drawRibbonLayerForActiveGeometry(
            targetPath = buffer.secondaryWavePath,
            widthScale = 0.78f,
            tailTipExtendFactor = 1.4f,
            color = skin.secondaryColor.copy(alpha = 0.76f * shieldAlpha),
            waveModulation = true,
        )

        // 5. Cylindrical upper-ridge specular volume tint
        val dorsalSheenColor = lerp(skin.primaryColor, skin.coreColor, 0.34f)
        drawRibbonLayerForActiveGeometry(
            targetPath = buffer.innerBodyPath,
            widthScale = 0.54f,
            tailTipExtendFactor = 1.25f,
            color = dorsalSheenColor.copy(alpha = (if (isBoosting) 0.34f else 0.24f) * shieldAlpha),
        )

        // 6. Subtle organic dorsal scale texture along main trunk
        if (twinTrunkCount >= 4) {
            buildScaleTexturePathFromArrays(
                targetPath = buffer.scalePath,
                px = buffer.xs,
                py = buffer.ys,
                pr = buffer.radii,
                pnx = buffer.normX,
                pny = buffer.normY,
                count = twinTrunkCount,
                startSegmentIndex = startSegmentIndex,
                isTailTipIncluded = isTailTipIncluded && !hasTwinBranches,
            )
            val scaleStrokeWidth = (buffer.baseBodyRadius * 0.11f).coerceIn(1.2f, 2.6f)
            drawPath(
                path = buffer.scalePath,
                color = Color(0xFF050814).copy(alpha = 0.24f * shieldAlpha),
                style = quantizedStroke(scaleStrokeWidth + 0.6f),
            )
            drawPath(
                path = buffer.scalePath,
                color = skin.coreColor.copy(alpha = 0.21f * shieldAlpha),
                style = quantizedStroke(scaleStrokeWidth),
            )
        }

        // 7. Smoothly tapered central dorsal highlight ribbon
        drawRibbonLayerForActiveGeometry(
            targetPath = buffer.corePath,
            widthScale = if (isBoosting) 0.25f else 0.16f,
            tailTipExtendFactor = 0.85f,
            color = skin.coreColor.copy(alpha = (if (isBoosting) 0.76f else 0.46f) * shieldAlpha),
        )

        // 8. Front 3D trail layer (glowing arcs, front rings, starlight ribbon & stars)
        drawTrailEffectsFront(
            buffer = buffer,
            skin = skin,
            trailStyle = trailStyle,
            isBoosting = isBoosting,
            worldTime = worldTime,
            shieldAlpha = shieldAlpha,
            startSegmentIndex = startSegmentIndex,
            totalSegments = totalSegments,
            isTrailCardPreview = isTrailCardPreview,
        )
    }

    if (drawHead) {
        drawSculptedSnakeHead(
            buffer = buffer,
            headCenter = headCenter,
            headRadius = headRadius,
            bodyRadius = if (buffer.pointCount > 0) buffer.radii[0] else headRadius * 0.85f,
            angleRadians = headAngleRadians,
            skin = skin,
            eyeStyle = eyeStyle,
            isBoosting = isBoosting,
            shieldAlpha = shieldAlpha,
        )
    }
}

private fun DrawScope.drawTrailEffectsBack(
    buffer: SnakeRibbonBuffer,
    skin: SnakeSkin,
    trailStyle: TrailStyle,
    isBoosting: Boolean,
    worldTime: Float,
    shieldAlpha: Float,
    startSegmentIndex: Int,
    totalSegments: Int,
    isTrailCardPreview: Boolean,
) {
    val boostFactor = if (isBoosting) 1.28f else 1.0f
    val lastGlobal = (totalSegments - 1).coerceAtLeast(1)

    when (trailStyle) {
        TrailStyle.CLASSIC_GLOW -> {
            val tailStartGlobal = (lastGlobal - 6.5f).coerceAtLeast(0f)
            val tailEndGlobal = lastGlobal.toFloat()
            val span = (tailEndGlobal - tailStartGlobal).coerceAtLeast(0.5f)
            val steps = 12
            val tailTipSample = buffer.sampleGlobalSpinePoint(lastGlobal.toFloat(), startSegmentIndex)
            if (tailTipSample != null) {
                drawCircle(
                    color = skin.glowColor.copy(alpha = (if (isBoosting) 0.34f else 0.18f) * shieldAlpha),
                    radius = buffer.baseBodyRadius * (if (isBoosting) 2.25f else 1.75f),
                    center = Offset(tailTipSample.x - tailTipSample.tx * buffer.baseBodyRadius * 1.4f, tailTipSample.y - tailTipSample.ty * buffer.baseBodyRadius * 1.4f),
                )
            }
            for (side in -1..1 step 2) {
                buffer.trailBackPath.reset()
                var started = false
                for (s in 0..steps) {
                    val u = s.toFloat() / steps
                    val gp = tailStartGlobal + span * u
                    val pt = buffer.sampleGlobalSpinePoint(gp, startSegmentIndex) ?: continue
                    val offset = pt.radius * (1.26f + 0.32f * u) * side
                    val wx = pt.x + pt.nx * offset
                    val wy = pt.y + pt.ny * offset
                    if (!started) {
                        buffer.trailBackPath.moveTo(wx, wy)
                        started = true
                    } else {
                        buffer.trailBackPath.lineTo(wx, wy)
                    }
                }
                if (started) {
                    drawPath(
                        path = buffer.trailBackPath,
                        color = skin.glowColor.copy(alpha = (0.34f * boostFactor * shieldAlpha).coerceAtMost(0.55f)),
                        style = quantizedStroke((buffer.baseBodyRadius * 0.42f).coerceAtLeast(2.2f)),
                    )
                    drawPath(
                        path = buffer.trailBackPath,
                        color = skin.coreColor.copy(alpha = (0.24f * boostFactor * shieldAlpha).coerceAtMost(0.45f)),
                        style = quantizedStroke((buffer.baseBodyRadius * 0.16f).coerceAtLeast(1.2f)),
                    )
                }
            }
        }

        TrailStyle.PLASMA_SPARKS -> {
            val tailTip = buffer.sampleGlobalSpinePoint((lastGlobal - 1.5f).coerceAtLeast(0f), startSegmentIndex)
            if (tailTip != null) {
                drawCircle(
                    color = skin.glowColor.copy(alpha = 0.26f * boostFactor * shieldAlpha),
                    radius = buffer.baseBodyRadius * 2.1f,
                    center = Offset(tailTip.x, tailTip.y),
                )
            }
        }

        TrailStyle.PULSE_RINGS -> {
            drawPulseRingHalfLayer(
                buffer = buffer,
                skin = skin,
                isBoosting = isBoosting,
                worldTime = worldTime,
                shieldAlpha = shieldAlpha,
                startSegmentIndex = startSegmentIndex,
                totalSegments = totalSegments,
                isFrontPass = false,
                isTrailCardPreview = isTrailCardPreview,
            )
        }

        TrailStyle.STARLIGHT_RIBBON -> {
            drawStarlightHelixLayer(
                buffer = buffer,
                skin = skin,
                isBoosting = isBoosting,
                worldTime = worldTime,
                shieldAlpha = shieldAlpha,
                startSegmentIndex = startSegmentIndex,
                totalSegments = totalSegments,
                isFrontPass = false,
                isTrailCardPreview = isTrailCardPreview,
            )
        }

        TrailStyle.TWIN_TAIL -> Unit
    }
}

private fun DrawScope.drawTrailEffectsFront(
    buffer: SnakeRibbonBuffer,
    skin: SnakeSkin,
    trailStyle: TrailStyle,
    isBoosting: Boolean,
    worldTime: Float,
    shieldAlpha: Float,
    startSegmentIndex: Int,
    totalSegments: Int,
    isTrailCardPreview: Boolean,
) {
    val boostFactor = if (isBoosting) 1.28f else 1.0f
    val lastGlobal = (totalSegments - 1).coerceAtLeast(1)

    when (trailStyle) {
        TrailStyle.CLASSIC_GLOW -> {
            val tip = buffer.sampleGlobalSpinePoint((lastGlobal - 1.2f).coerceAtLeast(0f), startSegmentIndex)
            if (tip != null && isBoosting) {
                drawCircle(
                    color = skin.coreColor.copy(alpha = 0.24f * shieldAlpha),
                    radius = buffer.baseBodyRadius * 1.15f,
                    center = Offset(tip.x, tip.y),
                )
            }
        }

        TrailStyle.PLASMA_SPARKS -> {
            val arcStart = (lastGlobal - 6.8f).coerceAtLeast(0f)
            val arcEnd = lastGlobal.toFloat()
            val span = (arcEnd - arcStart).coerceAtLeast(0.5f)
            val timeAnim = if (isTrailCardPreview) 0.85f else worldTime

            // 1. Primary and secondary jagged electric lightning filaments wrapping the tapered tail
            for (arcIdx in 0..1) {
                buffer.trailFrontPath.reset()
                var started = false
                val segSteps = 14
                var tipAnchorX = 0f
                var tipAnchorY = 0f
                var tipTx = 1f
                var tipTy = 0f
                var tipNx = 0f
                var tipNy = 1f
                for (s in 0..segSteps) {
                    val u = s.toFloat() / segSteps
                    val pt = buffer.sampleGlobalSpinePoint(arcStart + span * u, startSegmentIndex) ?: continue
                    val seed = s * 2.13f + arcIdx * 4.7f + timeAnim * 13.5f
                    val kink = sin(seed) * 0.65f + cos(seed * 1.77f) * 0.45f
                    val envelope = sin((u * 0.85f + 0.10f) * PI.toFloat()).coerceAtLeast(0.25f)
                    val lateral = kink * (pt.radius * 0.95f + buffer.baseBodyRadius * 0.38f) * envelope *
                        (if (arcIdx == 0) 1f else -0.78f)
                    val wx = pt.x + pt.nx * lateral
                    val wy = pt.y + pt.ny * lateral
                    if (!started) {
                        buffer.trailFrontPath.moveTo(wx, wy)
                        started = true
                    } else {
                        buffer.trailFrontPath.lineTo(wx, wy)
                    }
                    tipAnchorX = pt.x
                    tipAnchorY = pt.y
                    tipTx = pt.tx
                    tipTy = pt.ty
                    tipNx = pt.nx
                    tipNy = pt.ny
                }
                if (started) {
                    // Add crisp discharge fork right off the tail tip
                    val forkOut = buffer.baseBodyRadius * (0.95f + 0.35f * arcIdx)
                    val forkLat = buffer.baseBodyRadius * (if (arcIdx == 0) -0.45f else 0.55f)
                    buffer.trailFrontPath.lineTo(
                        tipAnchorX + tipTx * forkOut + tipNx * forkLat,
                        tipAnchorY + tipTy * forkOut + tipNy * forkLat,
                    )
                    val arcStroke = (buffer.baseBodyRadius * (if (arcIdx == 0) 0.14f else 0.10f)).coerceAtLeast(1.3f)
                    drawPath(
                        path = buffer.trailFrontPath,
                        color = skin.glowColor.copy(alpha = 0.48f * boostFactor * shieldAlpha),
                        style = quantizedStroke(arcStroke * 2.5f),
                    )
                    drawPath(
                        path = buffer.trailFrontPath,
                        color = lerp(skin.secondaryColor, Color.White, 0.42f).copy(alpha = 0.92f * shieldAlpha),
                        style = quantizedStroke(arcStroke),
                    )
                    drawPath(
                        path = buffer.trailFrontPath,
                        color = Color.White.copy(alpha = 0.90f * shieldAlpha),
                        style = quantizedStroke((arcStroke * 0.42f).coerceAtLeast(1.0f)),
                    )
                }
            }

            // 2. Scattered glowing plasma sparks & energetic dust particles around the tail tip
            for (p in 0..7) {
                val fracFromStart = (0.38f + p * 0.088f).coerceAtMost(0.99f)
                val pt = buffer.sampleGlobalSpinePoint(arcStart + span * fracFromStart, startSegmentIndex) ?: continue
                val seed = p * 3.17f + timeAnim * (if (isTrailCardPreview) 0f else 5.5f)
                val sideSign = if (p % 2 == 0) 1f else -1f
                val dist = buffer.baseBodyRadius * (0.62f + 0.48f * abs(sin(seed * 1.4f))) * sideSign
                val forwardPush = if (p >= 6) buffer.baseBodyRadius * (0.6f + (p - 5) * 0.55f) else 0f
                val sx = pt.x + pt.nx * dist + pt.tx * forwardPush
                val sy = pt.y + pt.ny * dist + pt.ty * forwardPush
                val sparkR = buffer.baseBodyRadius * (0.11f + 0.06f * (p % 3))
                drawCircle(
                    color = skin.glowColor.copy(alpha = 0.52f * boostFactor * shieldAlpha),
                    radius = sparkR * 2.4f,
                    center = Offset(sx, sy),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f * shieldAlpha),
                    radius = sparkR,
                    center = Offset(sx, sy),
                )
            }
        }

        TrailStyle.PULSE_RINGS -> {
            drawPulseRingHalfLayer(
                buffer = buffer,
                skin = skin,
                isBoosting = isBoosting,
                worldTime = worldTime,
                shieldAlpha = shieldAlpha,
                startSegmentIndex = startSegmentIndex,
                totalSegments = totalSegments,
                isFrontPass = true,
                isTrailCardPreview = isTrailCardPreview,
            )
        }

        TrailStyle.STARLIGHT_RIBBON -> {
            drawStarlightHelixLayer(
                buffer = buffer,
                skin = skin,
                isBoosting = isBoosting,
                worldTime = worldTime,
                shieldAlpha = shieldAlpha,
                startSegmentIndex = startSegmentIndex,
                totalSegments = totalSegments,
                isFrontPass = true,
                isTrailCardPreview = isTrailCardPreview,
            )
        }

        TrailStyle.TWIN_TAIL -> Unit
    }
}

private fun DrawScope.drawPulseRingHalfLayer(
    buffer: SnakeRibbonBuffer,
    skin: SnakeSkin,
    isBoosting: Boolean,
    worldTime: Float,
    shieldAlpha: Float,
    startSegmentIndex: Int,
    totalSegments: Int,
    isFrontPass: Boolean,
    isTrailCardPreview: Boolean,
) {
    val lastGlobal = (totalSegments - 1).coerceAtLeast(2)
    val lengthScale = ((totalSegments - 2).toFloat() / 7f).coerceIn(0.45f, 1.0f)
    val distLargest = 5.2f * lengthScale
    val distMedium = 3.3f * lengthScale
    val distSmallest = 1.5f * lengthScale
    val boostFactor = if (isBoosting) 1.18f else 1.0f

    for (ringIdx in 0..2) {
        val distBack = when (ringIdx) {
            0 -> distLargest
            1 -> distMedium
            else -> distSmallest
        }
        val pt = buffer.sampleGlobalSpinePoint((lastGlobal - distBack).coerceAtLeast(0f), startSegmentIndex)
            ?: continue
        val pulseAnim = if (isTrailCardPreview) 1f else (1f + 0.08f * sin(worldTime * 7.5f - ringIdx * 0.9f))
        val sizeRatio = when (ringIdx) {
            0 -> 1.48f
            1 -> 1.12f
            else -> 0.74f
        }
        val ringRy = buffer.baseBodyRadius * sizeRatio * pulseAnim
        val ringRx = ringRy * 0.36f
        val theta = atan2(pt.ty, pt.tx)
        val ringAngle = theta - 0.16f
        val cosA = cos(ringAngle)
        val sinA = sin(ringAngle)

        val targetPath = if (isFrontPass) buffer.trailFrontPath else buffer.trailBackPath
        targetPath.reset()
        val arcSteps = 12
        val startAngle = if (isFrontPass) (PI / 2.0).toFloat() else (-PI / 2.0).toFloat()
        val sweep = PI.toFloat()
        for (s in 0..arcSteps) {
            val a = startAngle + sweep * (s.toFloat() / arcSteps)
            val lx = cos(a) * ringRx
            val ly = sin(a) * ringRy
            val wx = pt.x + cosA * lx - sinA * ly
            val wy = pt.y + sinA * lx + cosA * ly
            if (s == 0) targetPath.moveTo(wx, wy) else targetPath.lineTo(wx, wy)
        }

        val ringStroke = (buffer.baseBodyRadius * (0.20f - ringIdx * 0.03f)).coerceAtLeast(1.5f)
        if (isFrontPass) {
            drawPath(
                path = targetPath,
                color = skin.glowColor.copy(alpha = (0.48f * boostFactor * shieldAlpha).coerceAtMost(0.75f)),
                style = quantizedStroke(ringStroke * 2.5f),
            )
            drawPath(
                path = targetPath,
                color = lerp(skin.secondaryColor, Color.White, 0.42f).copy(alpha = 0.96f * shieldAlpha),
                style = quantizedStroke(ringStroke),
            )
            drawPath(
                path = targetPath,
                color = Color.White.copy(alpha = 0.88f * shieldAlpha),
                style = quantizedStroke((ringStroke * 0.42f).coerceAtLeast(1.0f)),
            )
        } else {
            drawPath(
                path = targetPath,
                color = skin.glowColor.copy(alpha = 0.30f * shieldAlpha),
                style = quantizedStroke(ringStroke * 1.9f),
            )
            drawPath(
                path = targetPath,
                color = lerp(skin.primaryColor, Color.White, 0.30f).copy(alpha = 0.54f * shieldAlpha),
                style = quantizedStroke(ringStroke * 0.85f),
            )
        }
    }
}

private fun DrawScope.drawStarlightHelixLayer(
    buffer: SnakeRibbonBuffer,
    skin: SnakeSkin,
    isBoosting: Boolean,
    worldTime: Float,
    shieldAlpha: Float,
    startSegmentIndex: Int,
    totalSegments: Int,
    isFrontPass: Boolean,
    isTrailCardPreview: Boolean,
) {
    val lastGlobal = (totalSegments - 1).coerceAtLeast(2)
    val startGlobal = (lastGlobal - 7.4f).coerceAtLeast(0f)
    val span = (lastGlobal.toFloat() - startGlobal).coerceAtLeast(0.5f)
    val boostFactor = if (isBoosting) 1.24f else 1.0f
    val phaseDrift = if (isTrailCardPreview) 0f else (worldTime * 2.4f)
    val targetPath = if (isFrontPass) buffer.trailFrontPath else buffer.trailBackPath
    targetPath.reset()

    val steps = 28
    var isDrawingSegment = false
    for (s in 0..steps) {
        val u = s.toFloat() / steps
        val pt = buffer.sampleGlobalSpinePoint(startGlobal + span * u, startSegmentIndex) ?: continue
        val phi = u * 2.6f * PI.toFloat() - 2.1f - phaseDrift
        val zDepth = cos(phi)
        val inCurrentLayer = if (isFrontPass) zDepth >= -0.10f else zDepth <= 0.10f
        if (inCurrentLayer) {
            val env = sin((u * 0.88f + 0.06f) * PI.toFloat()).coerceAtLeast(0.18f)
            val amp = maxOf(pt.radius * 1.48f, buffer.baseBodyRadius * 0.62f) * env
            val lateral = sin(phi) * amp
            val wx = pt.x + pt.nx * lateral
            val wy = pt.y + pt.ny * lateral
            if (!isDrawingSegment) {
                targetPath.moveTo(wx, wy)
                isDrawingSegment = true
            } else {
                targetPath.lineTo(wx, wy)
            }
        } else {
            isDrawingSegment = false
        }
    }

    val threadStroke = (buffer.baseBodyRadius * 0.15f).coerceAtLeast(1.4f)
    if (isFrontPass) {
        drawPath(
            path = targetPath,
            color = skin.glowColor.copy(alpha = 0.48f * boostFactor * shieldAlpha),
            style = quantizedStroke(threadStroke * 2.6f),
        )
        drawPath(
            path = targetPath,
            color = lerp(skin.coreColor, Color.White, 0.35f).copy(alpha = 0.94f * shieldAlpha),
            style = quantizedStroke(threadStroke),
        )
        drawPath(
            path = targetPath,
            color = Color.White.copy(alpha = 0.90f * shieldAlpha),
            style = quantizedStroke((threadStroke * 0.45f).coerceAtLeast(1.0f)),
        )

        // 4-pointed neon stars + pinpoint starlight dust scattered gracefully around the tail weave
        val starOffsetsU = floatArrayOf(0.24f, 0.48f, 0.62f, 0.86f, 0.97f)
        val starLateralMult = floatArrayOf(-1.55f, 1.38f, -1.75f, 1.15f, -1.35f)
        val starScale = floatArrayOf(0.55f, 0.38f, 0.48f, 0.34f, 0.62f)
        val starTwinkle = if (isTrailCardPreview) 0f else worldTime * 4.5f
        for (idx in starOffsetsU.indices) {
            val pt = buffer.sampleGlobalSpinePoint(startGlobal + span * starOffsetsU[idx], startSegmentIndex)
                ?: continue
            val forwardExtra = if (idx == 4) buffer.baseBodyRadius * 0.8f else 0f
            val sx = pt.x + pt.nx * (buffer.baseBodyRadius * starLateralMult[idx]) + pt.tx * forwardExtra
            val sy = pt.y + pt.ny * (buffer.baseBodyRadius * starLateralMult[idx]) + pt.ty * forwardExtra
            val pulse = 0.86f + 0.14f * cos(starTwinkle + idx * 1.3f)
            val starR = buffer.baseBodyRadius * starScale[idx] * pulse * (if (isBoosting) 1.12f else 1.0f)
            drawFourPointStar(
                center = Offset(sx, sy),
                outerRadius = starR,
                glowColor = skin.glowColor.copy(alpha = 0.55f * shieldAlpha),
                coreColor = Color.White.copy(alpha = 0.94f * shieldAlpha),
                reusablePath = buffer.trailFrontPath,
            )
        }

        // Pinpoint shimmer dots along the weave & tail tip
        for (dot in 0..6) {
            val dotU = (0.18f + dot * 0.13f).coerceAtMost(1.0f)
            val pt = buffer.sampleGlobalSpinePoint(startGlobal + span * dotU, startSegmentIndex) ?: continue
            val sign = if ((dot and 1) == 0) 1f else -1f
            val lat = buffer.baseBodyRadius * (0.95f + (dot % 3) * 0.38f) * sign
            val dx = pt.x + pt.nx * lat + (if (dot == 6) pt.tx * buffer.baseBodyRadius * 1.1f else 0f)
            val dy = pt.y + pt.ny * lat + (if (dot == 6) pt.ty * buffer.baseBodyRadius * 1.1f else 0f)
            val dotR = (buffer.baseBodyRadius * 0.11f).coerceAtLeast(1.2f)
            drawCircle(
                color = skin.glowColor.copy(alpha = 0.45f * shieldAlpha),
                radius = dotR * 2.1f,
                center = Offset(dx, dy),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.88f * shieldAlpha),
                radius = dotR,
                center = Offset(dx, dy),
            )
        }
    } else {
        drawPath(
            path = targetPath,
            color = skin.glowColor.copy(alpha = 0.28f * shieldAlpha),
            style = quantizedStroke(threadStroke * 1.8f),
        )
        drawPath(
            path = targetPath,
            color = skin.secondaryColor.copy(alpha = 0.52f * shieldAlpha),
            style = quantizedStroke(threadStroke * 0.82f),
        )
    }
}

private fun DrawScope.drawFourPointStar(
    center: Offset,
    outerRadius: Float,
    glowColor: Color,
    coreColor: Color,
    reusablePath: Path,
) {
    val inner = outerRadius * 0.28f
    reusablePath.reset()
    reusablePath.moveTo(center.x, center.y - outerRadius)
    reusablePath.lineTo(center.x + inner, center.y - inner)
    reusablePath.lineTo(center.x + outerRadius, center.y)
    reusablePath.lineTo(center.x + inner, center.y + inner)
    reusablePath.lineTo(center.x, center.y + outerRadius)
    reusablePath.lineTo(center.x - inner, center.y + inner)
    reusablePath.lineTo(center.x - outerRadius, center.y)
    reusablePath.lineTo(center.x - inner, center.y - inner)
    reusablePath.close()

    drawCircle(
        color = glowColor.copy(alpha = glowColor.alpha * 0.55f),
        radius = outerRadius * 1.15f,
        center = center,
    )
    drawPath(path = reusablePath, color = glowColor)
    drawPath(path = reusablePath, color = coreColor)
}

/**
 * Draws a sculpted elongated oval snake head oriented along [angleRadians] that merges
 * seamlessly into the neck and anchors [drawSnakeEyes] on the forward upper temples.
 */
fun DrawScope.drawSculptedSnakeHead(
    buffer: SnakeRibbonBuffer,
    headCenter: Offset,
    headRadius: Float,
    bodyRadius: Float,
    angleRadians: Float,
    skin: SnakeSkin,
    eyeStyle: EyeStyle,
    isBoosting: Boolean,
    shieldAlpha: Float,
) {
    val neckHalf = bodyRadius.coerceIn(headRadius * 0.72f, headRadius * 0.96f)
    val cheekHalf = headRadius * 1.08f
    val backX = -headRadius * 0.82f
    val snoutTipX = headRadius * 1.44f

    fun buildOvalContour(path: Path, scaleX: Float, scaleY: Float) {
        path.reset()
        val bx = backX * scaleX
        val sx = snoutTipX * scaleX
        val nHalf = neckHalf * scaleY
        val cHalf = cheekHalf * scaleY
        val templeX = headRadius * 0.12f * scaleX
        val jawX = headRadius * 0.96f * scaleX
        val jawHalf = headRadius * 0.66f * scaleY

        path.moveTo(bx, -nHalf)
        path.cubicTo(
            -headRadius * 0.35f * scaleX,
            -cHalf * 1.04f,
            templeX,
            -cHalf * 1.06f,
            headRadius * 0.45f * scaleX,
            -cHalf * 0.94f,
        )
        path.cubicTo(
            jawX,
            -jawHalf,
            sx,
            -headRadius * 0.34f * scaleY,
            sx,
            0f,
        )
        path.cubicTo(
            sx,
            headRadius * 0.34f * scaleY,
            jawX,
            jawHalf,
            headRadius * 0.45f * scaleX,
            cHalf * 0.94f,
        )
        path.cubicTo(
            templeX,
            cHalf * 1.06f,
            -headRadius * 0.35f * scaleX,
            cHalf * 1.04f,
            bx,
            nHalf,
        )
        path.quadraticTo(bx - headRadius * 0.22f * scaleX, 0f, bx, -nHalf)
        path.close()
    }

    val deepHeadColor = lerp(skin.primaryColor, SpaceObsidian, 0.44f)

    withTransform({
        translate(left = headCenter.x, top = headCenter.y)
        rotate(degrees = angleRadians * RAD_TO_DEG, pivot = Offset.Zero)
    }) {
        // Soft directional head halo
        buildOvalContour(buffer.headPath, scaleX = 1.24f, scaleY = 1.32f)
        drawPath(
            path = buffer.headPath,
            color = skin.glowColor.copy(alpha = (if (isBoosting) 0.40f else 0.24f) * shieldAlpha),
        )

        // Darkened outer jaw / rim shadow for 3D depth
        buildOvalContour(buffer.headPath, scaleX = 1.0f, scaleY = 1.0f)
        drawPath(
            path = buffer.headPath,
            color = deepHeadColor.copy(alpha = shieldAlpha),
        )
        drawPath(
            path = buffer.headPath,
            color = Color(0xFF040711).copy(alpha = 0.60f * shieldAlpha),
            style = quantizedStroke((headRadius * 0.12f).coerceIn(1.5f, 3.0f)),
        )

        // Sculpted main crown fill
        buildOvalContour(buffer.headInnerPath, scaleX = 0.91f, scaleY = 0.87f)
        drawPath(
            path = buffer.headInnerPath,
            color = skin.primaryColor.copy(alpha = shieldAlpha),
        )

        // Secondary brow & snout crest blend
        buffer.headInnerPath.reset()
        buffer.headInnerPath.moveTo(-headRadius * 0.48f, -headRadius * 0.44f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.35f, -headRadius * 0.62f, headRadius * 1.18f, 0f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.35f, headRadius * 0.62f, -headRadius * 0.48f, headRadius * 0.44f)
        buffer.headInnerPath.quadraticTo(-headRadius * 0.12f, 0f, -headRadius * 0.48f, -headRadius * 0.44f)
        buffer.headInnerPath.close()
        drawPath(
            path = buffer.headInnerPath,
            color = skin.secondaryColor.copy(alpha = 0.52f * shieldAlpha),
        )

        // Subtle crown specular sheen
        buffer.headInnerPath.reset()
        buffer.headInnerPath.moveTo(-headRadius * 0.20f, -headRadius * 0.22f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.45f, -headRadius * 0.32f, headRadius * 0.96f, 0f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.45f, headRadius * 0.32f, -headRadius * 0.20f, headRadius * 0.22f)
        buffer.headInnerPath.close()
        drawPath(
            path = buffer.headInnerPath,
            color = skin.coreColor.copy(alpha = (if (isBoosting) 0.68f else 0.46f) * shieldAlpha),
        )

        // Subtle forward nostrils for organic reptile character
        val nostrilR = (headRadius * 0.085f).coerceAtLeast(1.3f)
        val nostrilX = headRadius * 1.14f
        val nostrilY = headRadius * 0.19f
        val nostrilColor = Color(0xFF040711).copy(alpha = 0.65f * shieldAlpha)
        drawCircle(color = nostrilColor, radius = nostrilR, center = Offset(nostrilX, -nostrilY))
        drawCircle(color = nostrilColor, radius = nostrilR, center = Offset(nostrilX, nostrilY))
    }

    drawSnakeEyes(
        headCenter = headCenter,
        headRadius = headRadius,
        angleRadians = angleRadians,
        eyeStyle = eyeStyle,
        skin = skin,
        reusableVisorPath = buffer.visorPath,
    )
}

fun DrawScope.drawSnakeTrailSegment(
    center: Offset,
    radius: Float,
    segmentIndex: Int,
    totalSegments: Int,
    skin: SnakeSkin,
    trailStyle: TrailStyle,
    isBoosting: Boolean,
    worldTime: Float,
    shieldAlpha: Float,
) {
    val boostFactor = if (isBoosting) 1.35f else 1.0f
    when (trailStyle) {
        TrailStyle.CLASSIC_GLOW -> {
            drawCircle(
                color = skin.glowColor.copy(
                    alpha = (if (isBoosting) 0.28f else 0.14f) * shieldAlpha,
                ),
                radius = radius * (if (isBoosting) 1.78f else 1.48f),
                center = center,
            )
        }

        TrailStyle.PLASMA_SPARKS -> {
            drawCircle(
                color = skin.glowColor.copy(alpha = 0.22f * boostFactor * shieldAlpha),
                radius = radius * 1.65f,
                center = center,
            )
            if (segmentIndex % 2 == 0) {
                val wobble = sin(worldTime * 11f + segmentIndex * 0.9f) * radius * 0.72f
                val sparkAlpha = (0.45f + 0.35f * cos(worldTime * 8f + segmentIndex)) * shieldAlpha
                drawCircle(
                    color = skin.secondaryColor.copy(alpha = sparkAlpha.coerceIn(0f, 1f)),
                    radius = radius * 0.32f * boostFactor,
                    center = Offset(center.x + wobble, center.y - wobble * 0.55f),
                )
                drawCircle(
                    color = Color.White.copy(alpha = (sparkAlpha * 0.7f).coerceIn(0f, 1f)),
                    radius = radius * 0.16f * boostFactor,
                    center = Offset(center.x - wobble * 0.65f, center.y + wobble * 0.45f),
                )
            }
        }

        TrailStyle.PULSE_RINGS -> {
            drawCircle(
                color = skin.glowColor.copy(alpha = 0.18f * shieldAlpha),
                radius = radius * 1.55f,
                center = center,
            )
            if (segmentIndex % 3 == 0 || segmentIndex == totalSegments - 1) {
                val pulse = 0.85f + 0.28f * sin(worldTime * 9f - segmentIndex * 0.65f)
                drawCircle(
                    color = skin.secondaryColor.copy(alpha = (0.55f * boostFactor * shieldAlpha).coerceAtMost(0.9f)),
                    radius = radius * 1.48f * pulse,
                    center = center,
                    style = quantizedStroke((radius * 0.20f).coerceAtLeast(1.8f)),
                )
            }
        }

        TrailStyle.STARLIGHT_RIBBON -> {
            drawCircle(
                color = skin.glowColor.copy(alpha = 0.22f * boostFactor * shieldAlpha),
                radius = radius * 1.70f,
                center = center,
            )
            if (segmentIndex % 3 == 1) {
                val starR = radius * (if (isBoosting) 1.05f else 0.82f)
                val phaseOffset = worldTime * 3.5f + segmentIndex * 0.5f
                val starColor = Color.White.copy(alpha = 0.75f * shieldAlpha)
                val dx1 = cos(phaseOffset) * starR
                val dy1 = sin(phaseOffset) * starR
                val dx2 = cos(phaseOffset + PI.toFloat() / 2f) * starR
                val dy2 = sin(phaseOffset + PI.toFloat() / 2f) * starR
                drawLine(
                    color = starColor,
                    start = Offset(center.x - dx1, center.y - dy1),
                    end = Offset(center.x + dx1, center.y + dy1),
                    strokeWidth = 1.8f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = starColor,
                    start = Offset(center.x - dx2, center.y - dy2),
                    end = Offset(center.x + dx2, center.y + dy2),
                    strokeWidth = 1.8f,
                    cap = StrokeCap.Round,
                )
            }
        }

        TrailStyle.TWIN_TAIL -> {
            val forkOffset = radius * 0.55f
            drawCircle(
                color = skin.glowColor.copy(alpha = 0.24f * boostFactor * shieldAlpha),
                radius = radius * 1.42f,
                center = Offset(center.x, center.y - forkOffset),
            )
            drawCircle(
                color = skin.glowColor.copy(alpha = 0.24f * boostFactor * shieldAlpha),
                radius = radius * 1.42f,
                center = Offset(center.x, center.y + forkOffset),
            )
        }
    }
}

fun DrawScope.drawSnakeEyes(
    headCenter: Offset,
    headRadius: Float,
    angleRadians: Float,
    eyeStyle: EyeStyle,
    skin: SnakeSkin,
    reusableVisorPath: Path? = null,
) {
    val eyeForwardDist = headRadius * 0.50f
    val eyeSpreadRad = 0.48f
    val eyeRadius = headRadius * 0.29f
    val pupilRadius = eyeRadius * 0.54f
    val pupilLookDist = eyeRadius * 0.34f

    val lookDx = cos(angleRadians) * pupilLookDist
    val lookDy = sin(angleRadians) * pupilLookDist

    val leftEyePos = Offset(
        x = headCenter.x + cos(angleRadians - eyeSpreadRad) * eyeForwardDist,
        y = headCenter.y + sin(angleRadians - eyeSpreadRad) * eyeForwardDist,
    )
    val rightEyePos = Offset(
        x = headCenter.x + cos(angleRadians + eyeSpreadRad) * eyeForwardDist,
        y = headCenter.y + sin(angleRadians + eyeSpreadRad) * eyeForwardDist,
    )

    when (eyeStyle) {
        EyeStyle.CYBER_ROUND -> {
            drawCircle(color = Color.White, radius = eyeRadius, center = leftEyePos)
            drawCircle(color = Color.White, radius = eyeRadius, center = rightEyePos)
            drawCircle(
                color = Color(0xFF070B18),
                radius = pupilRadius,
                center = Offset(leftEyePos.x + lookDx, leftEyePos.y + lookDy),
            )
            drawCircle(
                color = Color(0xFF070B18),
                radius = pupilRadius,
                center = Offset(rightEyePos.x + lookDx, rightEyePos.y + lookDy),
            )
        }

        EyeStyle.PREDATOR_SLIT -> {
            drawCircle(color = Color(0xFFFFF3C4), radius = eyeRadius * 1.05f, center = leftEyePos)
            drawCircle(color = Color(0xFFFFF3C4), radius = eyeRadius * 1.05f, center = rightEyePos)
            val perpAngle = angleRadians + (PI.toFloat() / 2f)
            val slitHalf = eyeRadius * 0.68f
            listOf(leftEyePos, rightEyePos).forEach { eyePos ->
                val cx = eyePos.x + lookDx * 0.8f
                val cy = eyePos.y + lookDy * 0.8f
                drawLine(
                    color = Color(0xFF070B18),
                    start = Offset(cx - cos(perpAngle) * slitHalf, cy - sin(perpAngle) * slitHalf),
                    end = Offset(cx + cos(perpAngle) * slitHalf, cy + sin(perpAngle) * slitHalf),
                    strokeWidth = (eyeRadius * 0.55f).coerceAtLeast(2.2f),
                    cap = StrokeCap.Round,
                )
            }
        }

        EyeStyle.NEON_VISOR -> {
            val visorPath = (reusableVisorPath ?: Path()).apply {
                reset()
                val frontLeft = Offset(
                    headCenter.x + cos(angleRadians - 0.54f) * (headRadius * 0.78f),
                    headCenter.y + sin(angleRadians - 0.54f) * (headRadius * 0.78f),
                )
                val frontRight = Offset(
                    headCenter.x + cos(angleRadians + 0.54f) * (headRadius * 0.78f),
                    headCenter.y + sin(angleRadians + 0.54f) * (headRadius * 0.78f),
                )
                val backRight = Offset(
                    headCenter.x + cos(angleRadians + 0.66f) * (headRadius * 0.30f),
                    headCenter.y + sin(angleRadians + 0.66f) * (headRadius * 0.30f),
                )
                val backLeft = Offset(
                    headCenter.x + cos(angleRadians - 0.66f) * (headRadius * 0.30f),
                    headCenter.y + sin(angleRadians - 0.66f) * (headRadius * 0.30f),
                )
                moveTo(frontLeft.x, frontLeft.y)
                lineTo(frontRight.x, frontRight.y)
                lineTo(backRight.x, backRight.y)
                lineTo(backLeft.x, backLeft.y)
                close()
            }
            drawPath(path = visorPath, color = Color(0xFF060812))
            drawPath(
                path = visorPath,
                color = skin.coreColor,
                style = quantizedStroke((headRadius * 0.14f).coerceAtLeast(2f)),
            )
            val centerGlint = Offset(
                headCenter.x + cos(angleRadians) * (headRadius * 0.54f),
                headCenter.y + sin(angleRadians) * (headRadius * 0.54f),
            )
            drawCircle(color = Color.White, radius = eyeRadius * 0.42f, center = centerGlint)
        }

        EyeStyle.STAR_CORE -> {
            drawCircle(color = Color.White, radius = eyeRadius * 1.05f, center = leftEyePos)
            drawCircle(color = Color.White, radius = eyeRadius * 1.05f, center = rightEyePos)
            val starR = eyeRadius * 0.65f
            listOf(leftEyePos, rightEyePos).forEach { eyePos ->
                val cx = eyePos.x + lookDx * 0.7f
                val cy = eyePos.y + lookDy * 0.7f
                drawLine(
                    color = skin.primaryColor,
                    start = Offset(cx - starR, cy),
                    end = Offset(cx + starR, cy),
                    strokeWidth = 2.2f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = skin.primaryColor,
                    start = Offset(cx, cy - starR),
                    end = Offset(cx, cy + starR),
                    strokeWidth = 2.2f,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = Color(0xFF070B18), radius = starR * 0.35f, center = Offset(cx, cy))
            }
        }
    }
}

internal fun computePreviewSnakePositions(
    width: Float,
    height: Float,
    wavePhase: Float,
    segmentCount: Int = 18,
): List<Offset> {
    val tailX = width * 0.82f
    val headX = width * 0.20f
    val centerY = height * 0.5f
    val amplitude = height * 0.21f

    return List(segmentCount) { idx ->
        val t = idx.toFloat() / (segmentCount - 1)
        val x = tailX + (headX - tailX) * t
        val y = centerY + sin(wavePhase + t * 4.5f) * amplitude
        Offset(x, y)
    }
}

@Composable
fun CoordinatedSnakePreviewCanvas(
    skin: SnakeSkin,
    trailStyle: TrailStyle,
    eyeStyle: EyeStyle,
    wavePhase: Float,
    isBoostPreview: Boolean = false,
    bodyRadiusDp: Dp = 13.5.dp,
    headRadiusDp: Dp = 16.5.dp,
    segmentCount: Int = 18,
    amplitudeFraction: Float = 0.21f,
    headXFraction: Float = 0.21f,
    tailXFraction: Float = 0.84f,
    modifier: Modifier = Modifier,
) {
    val ribbonBuffer = remember { SnakeRibbonBuffer(initialCapacity = 32) }
    Canvas(modifier = modifier) {
        val bodyRadius = bodyRadiusDp.toPx()
        val headRadius = headRadiusDp.toPx()

        ribbonBuffer.loadFromPreviewWave(
            width = size.width,
            height = size.height,
            wavePhase = wavePhase,
            bodyRadius = bodyRadius,
            segmentCount = segmentCount,
            amplitudeFraction = amplitudeFraction,
            headXFraction = headXFraction,
            tailXFraction = tailXFraction,
        )

        val headPos = Offset(ribbonBuffer.xs[0], ribbonBuffer.ys[0])
        val headAngle = atan2(
            ribbonBuffer.ys[0] - ribbonBuffer.ys[1],
            ribbonBuffer.xs[0] - ribbonBuffer.xs[1],
        )

        drawOrganicSnake(
            buffer = ribbonBuffer,
            skin = skin,
            trailStyle = trailStyle,
            eyeStyle = eyeStyle,
            isBoosting = isBoostPreview,
            worldTime = wavePhase,
            shieldAlpha = 1f,
            startSegmentIndex = 0,
            totalSegments = segmentCount,
            isTailTipIncluded = true,
            drawHead = true,
            headCenter = headPos,
            headRadius = headRadius,
            headAngleRadians = headAngle,
        )
    }
}

@Composable
fun CoordinatedTrailPreviewCanvas(
    skin: SnakeSkin,
    trailStyle: TrailStyle,
    isFullWidth: Boolean = false,
    bodyRadiusDp: Dp = if (isFullWidth) 10.dp else 9.5.dp,
    modifier: Modifier = Modifier,
) {
    val isTwin = trailStyle == TrailStyle.TWIN_TAIL
    val segmentCount = if (isTwin) 22 else 16
    val ribbonBuffer = remember { SnakeRibbonBuffer(initialCapacity = 32) }

    Canvas(modifier = modifier) {
        val bodyRadius = bodyRadiusDp.toPx()
        ribbonBuffer.loadFromTrailCardWave(
            width = size.width,
            height = size.height,
            bodyRadius = bodyRadius,
            isTwinTail = isTwin,
            segmentCount = segmentCount,
        )

        drawOrganicSnake(
            buffer = ribbonBuffer,
            skin = skin,
            trailStyle = trailStyle,
            eyeStyle = EyeStyle.CYBER_ROUND,
            isBoosting = true,
            worldTime = 0.85f,
            shieldAlpha = 1f,
            startSegmentIndex = 0,
            totalSegments = segmentCount,
            isTailTipIncluded = true,
            drawHead = false,
            headCenter = Offset.Zero,
            headRadius = 0f,
            headAngleRadians = 0f,
            isTrailCardPreview = true,
        )
    }
}

@Composable
fun CoordinatedEyePreviewCanvas(
    skin: SnakeSkin,
    eyeStyle: EyeStyle,
    bodyRadiusDp: Dp = 14.5.dp,
    headRadiusDp: Dp = 17.dp,
    modifier: Modifier = Modifier,
) {
    val segmentCount = 8
    val ribbonBuffer = remember { SnakeRibbonBuffer(initialCapacity = 16) }

    Canvas(modifier = modifier) {
        val bodyRadius = bodyRadiusDp.toPx()
        val headRadius = headRadiusDp.toPx()
        ribbonBuffer.loadFromEyeCardNeck(
            width = size.width,
            height = size.height,
            bodyRadius = bodyRadius,
            segmentCount = segmentCount,
        )

        val headPos = Offset(ribbonBuffer.xs[0], ribbonBuffer.ys[0])
        val headAngle = atan2(
            ribbonBuffer.ys[0] - ribbonBuffer.ys[1],
            ribbonBuffer.xs[0] - ribbonBuffer.xs[1],
        )

        drawOrganicSnake(
            buffer = ribbonBuffer,
            skin = skin,
            trailStyle = TrailStyle.CLASSIC_GLOW,
            eyeStyle = eyeStyle,
            isBoosting = false,
            worldTime = 0.85f,
            shieldAlpha = 1f,
            startSegmentIndex = 0,
            totalSegments = segmentCount,
            isTailTipIncluded = false,
            drawHead = true,
            headCenter = headPos,
            headRadius = headRadius,
            headAngleRadians = headAngle,
        )
    }
}

