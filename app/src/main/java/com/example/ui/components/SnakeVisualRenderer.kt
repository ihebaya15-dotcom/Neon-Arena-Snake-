package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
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
    var workHalfWidths = FloatArray(initialCapacity)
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
    var workBranchHalfWidths = FloatArray(32)
        private set
    var branchPointCount: Int = 0

    internal val sampledPoint = MutableSampledSpinePoint()

    private var cachedCardMode: Int = 0
    private var cachedCardWidth: Float = -1f
    private var cachedCardHeight: Float = -1f
    private var cachedCardRadius: Float = -1f
    private var cachedCardCount: Int = -1
    private var cachedCardIsTwin: Boolean = false
    private var radiiMutatedByTwin: Boolean = false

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
    val branchUpperWorkPath = Path()
    val branchLowerWorkPath = Path()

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
        workHalfWidths = FloatArray(newCap)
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
        workBranchHalfWidths = FloatArray(newCap)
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
        cachedCardMode = 0
        radiiMutatedByTwin = false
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
        cachedCardMode = 0
        radiiMutatedByTwin = false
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
        if (!radiiMutatedByTwin &&
            cachedCardMode == 1 &&
            cachedCardWidth == width &&
            cachedCardHeight == height &&
            cachedCardRadius == bodyRadius &&
            cachedCardCount == segmentCount &&
            cachedCardIsTwin == isTwinTail
        ) {
            return
        }
        cachedCardMode = 1
        cachedCardWidth = width
        cachedCardHeight = height
        cachedCardRadius = bodyRadius
        cachedCardCount = segmentCount
        cachedCardIsTwin = isTwinTail
        radiiMutatedByTwin = false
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
        if (cachedCardMode == 2 &&
            cachedCardWidth == width &&
            cachedCardHeight == height &&
            cachedCardRadius == bodyRadius &&
            cachedCardCount == segmentCount
        ) {
            return
        }
        cachedCardMode = 2
        cachedCardWidth = width
        cachedCardHeight = height
        cachedCardRadius = bodyRadius
        cachedCardCount = segmentCount
        cachedCardIsTwin = false
        radiiMutatedByTwin = false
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
        if (trunkKeepLimit > 0) {
            radiiMutatedByTwin = true
        }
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
 * the final [tailTaperSegments] (5-6) segments down to a soft, rounded tail tip.
 */
internal fun computeBodyRadiusMultiplier(
    distFromTailSegments: Int,
    tailTaperSegments: Int = DEFAULT_TAIL_TAPER_SEGMENTS,
): Float {
    if (distFromTailSegments >= tailTaperSegments) return 1.0f
    if (distFromTailSegments <= 0) return 0.28f
    val t = (distFromTailSegments.toFloat() / tailTaperSegments.toFloat()).coerceIn(0f, 1f)
    val smooth = t * t * (3f - 2f * t)
    return 0.28f + 0.72f * smooth
}

internal fun computeTwinTailSplitIndex(
    totalSegments: Int,
    isTrailCardPreview: Boolean = false,
): Int {
    if (totalSegments <= 4) return totalSegments
    if (isTrailCardPreview) {
        return (totalSegments * 0.45f).roundToInt().coerceIn(4, totalSegments - 5)
    }
    val branchSegments = (totalSegments * 0.18f).roundToInt().coerceIn(5, 9)
    return (totalSegments - branchSegments).coerceIn(3, totalSegments - 4)
}

internal fun computeTwinTailLateralSpread(u: Float, maxSpread: Float): Float {
    if (u <= 0f) return 0f
    val clampedU = u.coerceIn(0f, 1f)
    val smoothWindow = (clampedU * 2.6f).coerceIn(0f, 1f)
    val entry = smoothWindow * smoothWindow * (3f - 2f * smoothWindow)
    return maxSpread * sin(clampedU * 2.05f) * (0.16f + 0.84f * entry)
}

internal fun computeTwinBranchRadiusMultiplier(u: Float): Float {
    val clampedU = u.coerceIn(0f, 1f)
    val smooth = clampedU * clampedU * (3f - 2f * clampedU)
    return 0.84f - 0.56f * smooth
}

private const val DEFAULT_TAIL_TAPER_SEGMENTS = 6
private const val RAD_TO_DEG = (180.0 / PI).toFloat()

private val STARLIGHT_STAR_OFFSETS_U = floatArrayOf(0.24f, 0.48f, 0.62f, 0.86f, 0.97f)
private val STARLIGHT_STAR_LATERAL_MULT = floatArrayOf(-1.55f, 1.38f, -1.75f, 1.15f, -1.35f)
private val STARLIGHT_STAR_SCALE = floatArrayOf(0.55f, 0.38f, 0.48f, 0.34f, 0.62f)

private fun buildContinuousRibbonPathFromArrays(
    targetPath: Path,
    px: FloatArray,
    py: FloatArray,
    pr: FloatArray,
    pnx: FloatArray,
    pny: FloatArray,
    workRadii: FloatArray,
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

    if (waveModulation) {
        val timeShift = worldTime * 3.4f
        for (i in 0 until count) {
            val wave = 0.5f + 0.5f * sin((startSegmentIndex + i) * 0.62f - timeShift)
            workRadii[i] = pr[i] * widthScale * (0.20f + 0.68f * wave)
        }
    } else {
        for (i in 0 until count) {
            workRadii[i] = pr[i] * widthScale
        }
    }

    val r0 = workRadii[0]
    val startLx = px[0] + pnx[0] * r0
    val startLy = py[0] + pny[0] * r0
    targetPath.moveTo(startLx, startLy)

    // Left edge forward from headward anchor toward tail
    if (count > 2) {
        var cx = px[1] + pnx[1] * workRadii[1]
        var cy = py[1] + pny[1] * workRadii[1]
        for (i in 1 until count - 1) {
            val nextIdx = i + 1
            val nextR = workRadii[nextIdx]
            val nextX = px[nextIdx] + pnx[nextIdx] * nextR
            val nextY = py[nextIdx] + pny[nextIdx] * nextR
            targetPath.quadraticTo(cx, cy, (cx + nextX) * 0.5f, (cy + nextY) * 0.5f)
            cx = nextX
            cy = nextY
        }
    }

    val last = count - 1
    val rLast = workRadii[last]
    val lastLx = px[last] + pnx[last] * rLast
    val lastLy = py[last] + pny[last] * rLast
    val lastRx = px[last] - pnx[last] * rLast
    val lastRy = py[last] - pny[last] * rLast

    if (isTailTipIncluded) {
        val dx = px[last] - px[last - 1]
        val dy = py[last] - py[last - 1]
        val len = hypot(dx, dy).coerceAtLeast(0.001f)
        val tipExtend = (rLast * tailTipExtendFactor).coerceAtLeast(1.0f)
        val tipX = px[last] + (dx / len) * tipExtend
        val tipY = py[last] + (dy / len) * tipExtend
        targetPath.lineTo(lastLx, lastLy)
        targetPath.quadraticTo(tipX, tipY, lastRx, lastRy)
    } else {
        targetPath.lineTo(lastLx, lastLy)
        targetPath.lineTo(lastRx, lastRy)
    }

    // Right edge backward from tail toward headward anchor
    if (count > 2) {
        var rcx = px[count - 2] - pnx[count - 2] * workRadii[count - 2]
        var rcy = py[count - 2] - pny[count - 2] * workRadii[count - 2]
        for (i in count - 2 downTo 1) {
            val prevIdx = i - 1
            val prevR = workRadii[prevIdx]
            val prevX = px[prevIdx] - pnx[prevIdx] * prevR
            val prevY = py[prevIdx] - pny[prevIdx] * prevR
            targetPath.quadraticTo(rcx, rcy, (rcx + prevX) * 0.5f, (rcy + prevY) * 0.5f)
            rcx = prevX
            rcy = prevY
        }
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

internal class MutableSampledSpinePoint {
    var x: Float = 0f
    var y: Float = 0f
    var tx: Float = 1f
    var ty: Float = 0f
    var nx: Float = 0f
    var ny: Float = 1f
    var radius: Float = 0f
}

private fun SnakeRibbonBuffer.sampleGlobalSpinePointInto(
    globalPos: Float,
    startSegmentIndex: Int,
    out: MutableSampledSpinePoint = sampledPoint,
): Boolean {
    val count = pointCount
    if (count < 2) return false
    val localF = globalPos - startSegmentIndex.toFloat()
    if (localF < 0f || localF > (count - 1).toFloat()) return false
    val i0 = localF.toInt().coerceIn(0, count - 2)
    val frac = (localF - i0).coerceIn(0f, 1f)
    out.x = xs[i0] + (xs[i0 + 1] - xs[i0]) * frac
    out.y = ys[i0] + (ys[i0 + 1] - ys[i0]) * frac
    out.radius = radii[i0] + (radii[i0 + 1] - radii[i0]) * frac
    val dx = xs[i0 + 1] - xs[i0]
    val dy = ys[i0 + 1] - ys[i0]
    val len = hypot(dx, dy).coerceAtLeast(0.001f)
    out.tx = dx / len
    out.ty = dy / len
    val nx = normX[i0] + (normX[i0 + 1] - normX[i0]) * frac
    val ny = normY[i0] + (normY[i0 + 1] - normY[i0]) * frac
    val nLen = hypot(nx, ny).coerceAtLeast(0.001f)
    out.nx = nx / nLen
    out.ny = ny / nLen
    return true
}

private fun DrawScope.drawRibbonGeometryLayer(
    buffer: SnakeRibbonBuffer,
    targetPath: Path,
    hasTwinBranches: Boolean,
    twinTrunkCount: Int,
    startSegmentIndex: Int,
    branchStartSegIdx: Int,
    isTailTipIncluded: Boolean,
    widthScale: Float,
    tailTipExtendFactor: Float,
    color: Color,
    stroke: Stroke? = null,
    secondaryColor: Color? = null,
    waveModulation: Boolean = false,
    worldTime: Float = 0f,
    mergeTwinSilhouette: Boolean = true,
) {
    if (hasTwinBranches) {
        val bCount = buffer.branchPointCount
        if (twinTrunkCount >= 2) {
            buildContinuousRibbonPathFromArrays(
                targetPath = targetPath,
                px = buffer.xs,
                py = buffer.ys,
                pr = buffer.radii,
                pnx = buffer.normX,
                pny = buffer.normY,
                workRadii = buffer.workHalfWidths,
                count = twinTrunkCount,
                widthScale = widthScale,
                isTailTipIncluded = false,
                tailTipExtendFactor = tailTipExtendFactor,
                waveModulation = waveModulation,
                startSegmentIndex = startSegmentIndex,
                worldTime = worldTime,
            )
        } else {
            targetPath.reset()
        }
        buildContinuousRibbonPathFromArrays(
            targetPath = buffer.branchUpperWorkPath,
            px = buffer.branchUpperXs,
            py = buffer.branchUpperYs,
            pr = buffer.branchRadii,
            pnx = buffer.branchUpperNormX,
            pny = buffer.branchUpperNormY,
            workRadii = buffer.workBranchHalfWidths,
            count = bCount,
            widthScale = widthScale,
            isTailTipIncluded = isTailTipIncluded,
            tailTipExtendFactor = tailTipExtendFactor,
            waveModulation = waveModulation,
            startSegmentIndex = branchStartSegIdx,
            worldTime = worldTime,
        )
        buildContinuousRibbonPathFromArrays(
            targetPath = buffer.branchLowerWorkPath,
            px = buffer.branchLowerXs,
            py = buffer.branchLowerYs,
            pr = buffer.branchRadii,
            pnx = buffer.branchLowerNormX,
            pny = buffer.branchLowerNormY,
            workRadii = buffer.workBranchHalfWidths,
            count = bCount,
            widthScale = widthScale,
            isTailTipIncluded = isTailTipIncluded,
            tailTipExtendFactor = tailTipExtendFactor,
            waveModulation = waveModulation,
            startSegmentIndex = branchStartSegIdx,
            worldTime = worldTime,
        )
        if (mergeTwinSilhouette) {
            // Union trunk + upper + lower into one seamless Y silhouette for stroked or semi-transparent layers
            if (twinTrunkCount >= 2) {
                targetPath.op(targetPath, buffer.branchUpperWorkPath, PathOperation.Union)
                targetPath.op(targetPath, buffer.branchLowerWorkPath, PathOperation.Union)
            } else {
                targetPath.op(buffer.branchUpperWorkPath, buffer.branchLowerWorkPath, PathOperation.Union)
            }
            if (stroke != null) {
                drawPath(path = targetPath, color = color, style = stroke)
            } else {
                drawPath(path = targetPath, color = color)
            }
            if (secondaryColor != null) {
                drawPath(path = targetPath, color = secondaryColor)
            }
        } else {
            // Opaque fill shortcut: draw parts directly without CPU PathOperation.Union
            if (twinTrunkCount >= 2) {
                drawPath(path = targetPath, color = color)
            }
            drawPath(path = buffer.branchUpperWorkPath, color = color)
            drawPath(path = buffer.branchLowerWorkPath, color = color)
            if (secondaryColor != null) {
                if (twinTrunkCount >= 2) {
                    drawPath(path = targetPath, color = secondaryColor)
                }
                drawPath(path = buffer.branchUpperWorkPath, color = secondaryColor)
                drawPath(path = buffer.branchLowerWorkPath, color = secondaryColor)
            }
        }
    } else {
        buildContinuousRibbonPathFromArrays(
            targetPath = targetPath,
            px = buffer.xs,
            py = buffer.ys,
            pr = buffer.radii,
            pnx = buffer.normX,
            pny = buffer.normY,
            workRadii = buffer.workHalfWidths,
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
        if (secondaryColor != null) {
            drawPath(path = targetPath, color = secondaryColor)
        }
    }
}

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
                maxSpread = buffer.baseBodyRadius * (if (isTrailCardPreview) 2.05f else 1.85f),
            )
        } else {
            buffer.branchPointCount = 0
            buffer.pointCount
        }
        val hasTwinBranches = trailStyle == TrailStyle.TWIN_TAIL && buffer.branchPointCount >= 2
        val branchStartSegIdx = startSegmentIndex + (buffer.pointCount - buffer.branchPointCount)
        val isOpaqueBody = shieldAlpha >= 0.999f

        // 1. Continuous outer neon glow + Back 3D trail layer (behind snake body)
        drawRibbonGeometryLayer(
            buffer = buffer,
            targetPath = buffer.glowPath,
            hasTwinBranches = hasTwinBranches,
            twinTrunkCount = twinTrunkCount,
            startSegmentIndex = startSegmentIndex,
            branchStartSegIdx = branchStartSegIdx,
            isTailTipIncluded = isTailTipIncluded,
            widthScale = boostGlowScale,
            tailTipExtendFactor = 1.10f,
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

        // 2. Darkened 3D outer rim + deep flank silhouette (single path build reused for both draws)
        val rimStroke = quantizedStroke((buffer.baseBodyRadius * 0.13f).coerceIn(1.4f, 3.2f))
        val deepFlankColor = lerp(skin.primaryColor, SpaceObsidian, 0.42f)
        drawRibbonGeometryLayer(
            buffer = buffer,
            targetPath = buffer.outerBodyPath,
            hasTwinBranches = hasTwinBranches,
            twinTrunkCount = twinTrunkCount,
            startSegmentIndex = startSegmentIndex,
            branchStartSegIdx = branchStartSegIdx,
            isTailTipIncluded = isTailTipIncluded,
            widthScale = 1.0f,
            tailTipExtendFactor = 1.05f,
            color = Color(0xFF040711).copy(alpha = 0.55f * shieldAlpha),
            stroke = rimStroke,
            secondaryColor = deepFlankColor.copy(alpha = shieldAlpha),
        )

        // 3. Smooth primary body fill inset for cylindrical volume (skips Path.op Union when opaque)
        drawRibbonGeometryLayer(
            buffer = buffer,
            targetPath = buffer.innerBodyPath,
            hasTwinBranches = hasTwinBranches,
            twinTrunkCount = twinTrunkCount,
            startSegmentIndex = startSegmentIndex,
            branchStartSegIdx = branchStartSegIdx,
            isTailTipIncluded = isTailTipIncluded,
            widthScale = 0.86f,
            tailTipExtendFactor = 0.96f,
            color = skin.primaryColor.copy(alpha = shieldAlpha),
            mergeTwinSilhouette = !isOpaqueBody,
        )

        // 4. Undulating flowing secondaryColor blend along the spine
        drawRibbonGeometryLayer(
            buffer = buffer,
            targetPath = buffer.secondaryWavePath,
            hasTwinBranches = hasTwinBranches,
            twinTrunkCount = twinTrunkCount,
            startSegmentIndex = startSegmentIndex,
            branchStartSegIdx = branchStartSegIdx,
            isTailTipIncluded = isTailTipIncluded,
            widthScale = 0.78f,
            tailTipExtendFactor = 0.88f,
            color = skin.secondaryColor.copy(alpha = 0.76f * shieldAlpha),
            waveModulation = true,
            worldTime = worldTime,
        )

        // 5. Cylindrical upper-ridge specular volume tint
        val dorsalSheenColor = lerp(skin.primaryColor, skin.coreColor, 0.34f)
        drawRibbonGeometryLayer(
            buffer = buffer,
            targetPath = buffer.innerBodyPath,
            hasTwinBranches = hasTwinBranches,
            twinTrunkCount = twinTrunkCount,
            startSegmentIndex = startSegmentIndex,
            branchStartSegIdx = branchStartSegIdx,
            isTailTipIncluded = isTailTipIncluded,
            widthScale = 0.54f,
            tailTipExtendFactor = 0.82f,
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
        drawRibbonGeometryLayer(
            buffer = buffer,
            targetPath = buffer.corePath,
            hasTwinBranches = hasTwinBranches,
            twinTrunkCount = twinTrunkCount,
            startSegmentIndex = startSegmentIndex,
            branchStartSegIdx = branchStartSegIdx,
            isTailTipIncluded = isTailTipIncluded,
            widthScale = if (isBoosting) 0.25f else 0.16f,
            tailTipExtendFactor = 0.65f,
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
            val steps = 10
            val pt = buffer.sampledPoint
            if (buffer.sampleGlobalSpinePointInto(lastGlobal.toFloat(), startSegmentIndex, pt)) {
                drawCircle(
                    color = skin.glowColor.copy(alpha = (if (isBoosting) 0.34f else 0.18f) * shieldAlpha),
                    radius = buffer.baseBodyRadius * (if (isBoosting) 2.25f else 1.75f),
                    center = Offset(pt.x - pt.tx * buffer.baseBodyRadius * 1.4f, pt.y - pt.ty * buffer.baseBodyRadius * 1.4f),
                )
            }
            buffer.trailBackPath.reset()
            var hasAnyArc = false
            for (side in -1..1 step 2) {
                var started = false
                for (s in 0..steps) {
                    val u = s.toFloat() / steps
                    if (!buffer.sampleGlobalSpinePointInto(tailStartGlobal + span * u, startSegmentIndex, pt)) {
                        continue
                    }
                    val offset = pt.radius * (1.26f + 0.32f * u) * side
                    val wx = pt.x + pt.nx * offset
                    val wy = pt.y + pt.ny * offset
                    if (!started) {
                        buffer.trailBackPath.moveTo(wx, wy)
                        started = true
                        hasAnyArc = true
                    } else {
                        buffer.trailBackPath.lineTo(wx, wy)
                    }
                }
            }
            if (hasAnyArc) {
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

        TrailStyle.PLASMA_SPARKS -> {
            val pt = buffer.sampledPoint
            if (buffer.sampleGlobalSpinePointInto((lastGlobal - 1.5f).coerceAtLeast(0f), startSegmentIndex, pt)) {
                drawCircle(
                    color = skin.glowColor.copy(alpha = 0.26f * boostFactor * shieldAlpha),
                    radius = buffer.baseBodyRadius * 2.1f,
                    center = Offset(pt.x, pt.y),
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
            val pt = buffer.sampledPoint
            if (isBoosting && buffer.sampleGlobalSpinePointInto((lastGlobal - 1.2f).coerceAtLeast(0f), startSegmentIndex, pt)) {
                drawCircle(
                    color = skin.coreColor.copy(alpha = 0.24f * shieldAlpha),
                    radius = buffer.baseBodyRadius * 1.15f,
                    center = Offset(pt.x, pt.y),
                )
            }
        }

        TrailStyle.PLASMA_SPARKS -> {
            val arcStart = (lastGlobal - 6.8f).coerceAtLeast(0f)
            val arcEnd = lastGlobal.toFloat()
            val span = (arcEnd - arcStart).coerceAtLeast(0.5f)
            val timeAnim = if (isTrailCardPreview) 0.85f else worldTime
            val pt = buffer.sampledPoint

            // 1. Primary and secondary jagged electric lightning filaments wrapping the tapered tail
            for (arcIdx in 0..1) {
                buffer.trailFrontPath.reset()
                var started = false
                val segSteps = 10
                var tipAnchorX = 0f
                var tipAnchorY = 0f
                var tipTx = 1f
                var tipTy = 0f
                var tipNx = 0f
                var tipNy = 1f
                for (s in 0..segSteps) {
                    val u = s.toFloat() / segSteps
                    if (!buffer.sampleGlobalSpinePointInto(arcStart + span * u, startSegmentIndex, pt)) continue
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
                if (!buffer.sampleGlobalSpinePointInto(arcStart + span * fracFromStart, startSegmentIndex, pt)) continue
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
    val pt = buffer.sampledPoint
    val targetPath = if (isFrontPass) buffer.trailFrontPath else buffer.trailBackPath
    val startAngle = if (isFrontPass) (PI / 2.0).toFloat() else (-PI / 2.0).toFloat()
    val sweep = PI.toFloat()
    val arcSteps = 8

    for (ringIdx in 0..2) {
        val distBack = when (ringIdx) {
            0 -> distLargest
            1 -> distMedium
            else -> distSmallest
        }
        if (!buffer.sampleGlobalSpinePointInto((lastGlobal - distBack).coerceAtLeast(0f), startSegmentIndex, pt)) {
            continue
        }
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

        targetPath.reset()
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
    val pt = buffer.sampledPoint
    targetPath.reset()

    val steps = 20
    var isDrawingSegment = false
    for (s in 0..steps) {
        val u = s.toFloat() / steps
        if (!buffer.sampleGlobalSpinePointInto(startGlobal + span * u, startSegmentIndex, pt)) continue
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

        // Batch all 5 4-pointed neon stars into a single Path draw sequence
        val starTwinkle = if (isTrailCardPreview) 0f else worldTime * 4.5f
        val starGlowColor = skin.glowColor.copy(alpha = 0.55f * shieldAlpha)
        val starCoreColor = Color.White.copy(alpha = 0.94f * shieldAlpha)
        val starHaloColor = starGlowColor.copy(alpha = starGlowColor.alpha * 0.55f)
        val boostStarScale = if (isBoosting) 1.12f else 1.0f
        targetPath.reset()
        var hasStars = false
        for (idx in STARLIGHT_STAR_OFFSETS_U.indices) {
            if (!buffer.sampleGlobalSpinePointInto(startGlobal + span * STARLIGHT_STAR_OFFSETS_U[idx], startSegmentIndex, pt)) {
                continue
            }
            val forwardExtra = if (idx == 4) buffer.baseBodyRadius * 0.8f else 0f
            val sx = pt.x + pt.nx * (buffer.baseBodyRadius * STARLIGHT_STAR_LATERAL_MULT[idx]) + pt.tx * forwardExtra
            val sy = pt.y + pt.ny * (buffer.baseBodyRadius * STARLIGHT_STAR_LATERAL_MULT[idx]) + pt.ty * forwardExtra
            val pulse = 0.86f + 0.14f * cos(starTwinkle + idx * 1.3f)
            val starR = buffer.baseBodyRadius * STARLIGHT_STAR_SCALE[idx] * pulse * boostStarScale
            drawCircle(
                color = starHaloColor,
                radius = starR * 1.15f,
                center = Offset(sx, sy),
            )
            appendFourPointStar(
                centerX = sx,
                centerY = sy,
                outerRadius = starR,
                targetPath = targetPath,
            )
            hasStars = true
        }
        if (hasStars) {
            drawPath(path = targetPath, color = starGlowColor)
            drawPath(path = targetPath, color = starCoreColor)
        }

        // Pinpoint shimmer dots along the weave & tail tip
        val dotR = (buffer.baseBodyRadius * 0.11f).coerceAtLeast(1.2f)
        val dotGlowColor = skin.glowColor.copy(alpha = 0.45f * shieldAlpha)
        val dotCoreColor = Color.White.copy(alpha = 0.88f * shieldAlpha)
        for (dot in 0..6) {
            val dotU = (0.18f + dot * 0.13f).coerceAtMost(1.0f)
            if (!buffer.sampleGlobalSpinePointInto(startGlobal + span * dotU, startSegmentIndex, pt)) continue
            val sign = if ((dot and 1) == 0) 1f else -1f
            val lat = buffer.baseBodyRadius * (0.95f + (dot % 3) * 0.38f) * sign
            val dx = pt.x + pt.nx * lat + (if (dot == 6) pt.tx * buffer.baseBodyRadius * 1.1f else 0f)
            val dy = pt.y + pt.ny * lat + (if (dot == 6) pt.ty * buffer.baseBodyRadius * 1.1f else 0f)
            drawCircle(
                color = dotGlowColor,
                radius = dotR * 2.1f,
                center = Offset(dx, dy),
            )
            drawCircle(
                color = dotCoreColor,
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

private fun appendFourPointStar(
    centerX: Float,
    centerY: Float,
    outerRadius: Float,
    targetPath: Path,
) {
    val inner = outerRadius * 0.28f
    targetPath.moveTo(centerX, centerY - outerRadius)
    targetPath.lineTo(centerX + inner, centerY - inner)
    targetPath.lineTo(centerX + outerRadius, centerY)
    targetPath.lineTo(centerX + inner, centerY + inner)
    targetPath.lineTo(centerX, centerY + outerRadius)
    targetPath.lineTo(centerX - inner, centerY + inner)
    targetPath.lineTo(centerX - outerRadius, centerY)
    targetPath.lineTo(centerX - inner, centerY - inner)
    targetPath.close()
}

private fun buildSculptedHeadContour(
    path: Path,
    headRadius: Float,
    neckHalf: Float,
    cheekHalf: Float,
    backX: Float,
    snoutTipX: Float,
    scaleX: Float,
    scaleY: Float,
) {
    path.reset()
    val bx = backX * scaleX
    val sx = snoutTipX * scaleX
    val nHalf = neckHalf * scaleY
    val cHalf = cheekHalf * scaleY
    val templeX = headRadius * 0.12f * scaleX
    val jawX = headRadius * 0.96f * scaleX
    val jawHalf = headRadius * 0.73f * scaleY

    path.moveTo(bx, -nHalf)
    path.cubicTo(
        -headRadius * 0.36f * scaleX,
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
        -headRadius * 0.37f * scaleY,
        sx,
        0f,
    )
    path.cubicTo(
        sx,
        headRadius * 0.37f * scaleY,
        jawX,
        jawHalf,
        headRadius * 0.45f * scaleX,
        cHalf * 0.94f,
    )
    path.cubicTo(
        templeX,
        cHalf * 1.06f,
        -headRadius * 0.36f * scaleX,
        cHalf * 1.04f,
        bx,
        nHalf,
    )
    path.quadraticTo(bx - headRadius * 0.24f * scaleX, 0f, bx, -nHalf)
    path.close()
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
    val neckHalf = bodyRadius.coerceIn(headRadius * 0.80f, headRadius * 1.04f)
    val cheekHalf = headRadius * 1.20f
    val backX = -headRadius * 0.88f
    val snoutTipX = headRadius * 1.44f
    val deepHeadColor = lerp(skin.primaryColor, SpaceObsidian, 0.44f)

    withTransform({
        translate(left = headCenter.x, top = headCenter.y)
        rotate(degrees = angleRadians * RAD_TO_DEG, pivot = Offset.Zero)
    }) {
        // Soft directional head halo
        buildSculptedHeadContour(buffer.headPath, headRadius, neckHalf, cheekHalf, backX, snoutTipX, 1.24f, 1.32f)
        drawPath(
            path = buffer.headPath,
            color = skin.glowColor.copy(alpha = (if (isBoosting) 0.40f else 0.24f) * shieldAlpha),
        )

        // Darkened outer jaw / rim shadow for 3D depth
        buildSculptedHeadContour(buffer.headPath, headRadius, neckHalf, cheekHalf, backX, snoutTipX, 1.0f, 1.0f)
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
        buildSculptedHeadContour(buffer.headInnerPath, headRadius, neckHalf, cheekHalf, backX, snoutTipX, 0.91f, 0.87f)
        drawPath(
            path = buffer.headInnerPath,
            color = skin.primaryColor.copy(alpha = shieldAlpha),
        )

        // Secondary brow & snout crest blend
        buffer.headInnerPath.reset()
        buffer.headInnerPath.moveTo(-headRadius * 0.48f, -headRadius * 0.49f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.35f, -headRadius * 0.69f, headRadius * 1.18f, 0f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.35f, headRadius * 0.69f, -headRadius * 0.48f, headRadius * 0.49f)
        buffer.headInnerPath.quadraticTo(-headRadius * 0.12f, 0f, -headRadius * 0.48f, -headRadius * 0.49f)
        buffer.headInnerPath.close()
        drawPath(
            path = buffer.headInnerPath,
            color = skin.secondaryColor.copy(alpha = 0.52f * shieldAlpha),
        )

        // Subtle crown specular sheen
        buffer.headInnerPath.reset()
        buffer.headInnerPath.moveTo(-headRadius * 0.20f, -headRadius * 0.25f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.45f, -headRadius * 0.36f, headRadius * 0.96f, 0f)
        buffer.headInnerPath.quadraticTo(headRadius * 0.45f, headRadius * 0.36f, -headRadius * 0.20f, headRadius * 0.25f)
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

    val eyeAlpha = (0.30f + 0.70f * shieldAlpha).coerceIn(0f, 1f)
    drawSnakeEyes(
        headCenter = headCenter,
        headRadius = headRadius,
        angleRadians = angleRadians,
        eyeStyle = eyeStyle,
        skin = skin,
        reusableVisorPath = buffer.visorPath,
        eyeAlpha = eyeAlpha,
    )
}

fun DrawScope.drawSnakeEyes(
    headCenter: Offset,
    headRadius: Float,
    angleRadians: Float,
    eyeStyle: EyeStyle,
    skin: SnakeSkin,
    reusableVisorPath: Path? = null,
    eyeAlpha: Float = 1f,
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
            drawCircle(color = Color.White.copy(alpha = eyeAlpha), radius = eyeRadius, center = leftEyePos)
            drawCircle(color = Color.White.copy(alpha = eyeAlpha), radius = eyeRadius, center = rightEyePos)
            drawCircle(
                color = Color(0xFF070B18).copy(alpha = eyeAlpha),
                radius = pupilRadius,
                center = Offset(leftEyePos.x + lookDx, leftEyePos.y + lookDy),
            )
            drawCircle(
                color = Color(0xFF070B18).copy(alpha = eyeAlpha),
                radius = pupilRadius,
                center = Offset(rightEyePos.x + lookDx, rightEyePos.y + lookDy),
            )
        }

        EyeStyle.PREDATOR_SLIT -> {
            val sclera = Color(0xFFFFF3C4).copy(alpha = eyeAlpha)
            drawCircle(color = sclera, radius = eyeRadius * 1.05f, center = leftEyePos)
            drawCircle(color = sclera, radius = eyeRadius * 1.05f, center = rightEyePos)
            val perpAngle = angleRadians + (PI.toFloat() / 2f)
            val slitHalf = eyeRadius * 0.68f
            val slitCos = cos(perpAngle) * slitHalf
            val slitSin = sin(perpAngle) * slitHalf
            val slitStroke = (eyeRadius * 0.55f).coerceAtLeast(2.2f)
            drawPredatorSlitPupil(leftEyePos, lookDx, lookDy, slitCos, slitSin, slitStroke, eyeAlpha)
            drawPredatorSlitPupil(rightEyePos, lookDx, lookDy, slitCos, slitSin, slitStroke, eyeAlpha)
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
            drawPath(path = visorPath, color = Color(0xFF060812).copy(alpha = eyeAlpha))
            drawPath(
                path = visorPath,
                color = skin.coreColor.copy(alpha = eyeAlpha),
                style = quantizedStroke((headRadius * 0.14f).coerceAtLeast(2f)),
            )
            val centerGlint = Offset(
                headCenter.x + cos(angleRadians) * (headRadius * 0.54f),
                headCenter.y + sin(angleRadians) * (headRadius * 0.54f),
            )
            drawCircle(color = Color.White.copy(alpha = eyeAlpha), radius = eyeRadius * 0.42f, center = centerGlint)
        }

        EyeStyle.STAR_CORE -> {
            drawCircle(color = Color.White.copy(alpha = eyeAlpha), radius = eyeRadius * 1.05f, center = leftEyePos)
            drawCircle(color = Color.White.copy(alpha = eyeAlpha), radius = eyeRadius * 1.05f, center = rightEyePos)
            val starR = eyeRadius * 0.65f
            val starColor = skin.primaryColor.copy(alpha = eyeAlpha)
            drawStarCorePupil(leftEyePos, lookDx, lookDy, starR, starColor, eyeAlpha)
            drawStarCorePupil(rightEyePos, lookDx, lookDy, starR, starColor, eyeAlpha)
        }
    }
}

private fun DrawScope.drawPredatorSlitPupil(
    eyePos: Offset,
    lookDx: Float,
    lookDy: Float,
    slitCos: Float,
    slitSin: Float,
    strokeWidth: Float,
    eyeAlpha: Float = 1f,
) {
    val cx = eyePos.x + lookDx * 0.8f
    val cy = eyePos.y + lookDy * 0.8f
    drawLine(
        color = Color(0xFF070B18).copy(alpha = eyeAlpha),
        start = Offset(cx - slitCos, cy - slitSin),
        end = Offset(cx + slitCos, cy + slitSin),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawStarCorePupil(
    eyePos: Offset,
    lookDx: Float,
    lookDy: Float,
    starR: Float,
    primaryColor: Color,
    eyeAlpha: Float = 1f,
) {
    val cx = eyePos.x + lookDx * 0.7f
    val cy = eyePos.y + lookDy * 0.7f
    drawLine(
        color = primaryColor,
        start = Offset(cx - starR, cy),
        end = Offset(cx + starR, cy),
        strokeWidth = 2.2f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = primaryColor,
        start = Offset(cx, cy - starR),
        end = Offset(cx, cy + starR),
        strokeWidth = 2.2f,
        cap = StrokeCap.Round,
    )
    drawCircle(color = Color(0xFF070B18).copy(alpha = eyeAlpha), radius = starR * 0.35f, center = Offset(cx, cy))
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

    Canvas(modifier = modifier.graphicsLayer()) {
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

    Canvas(modifier = modifier.graphicsLayer()) {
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

