package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import com.example.game.engine.ArenaEngine
import com.example.game.engine.ArenaSpatialGrid
import com.example.game.model.ArenaBoosterPickup
import com.example.game.model.ArenaBoosterType
import com.example.game.model.ArenaConfig
import com.example.game.model.DeathBurstParticle
import com.example.game.model.NeonShockwaveRing
import com.example.game.model.NeonSparkParticle
import com.example.game.model.NeonSparkStyle
import com.example.game.model.SnakeEntity
import com.example.ui.theme.ArenaDeepNavy
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.GridLineBlue
import com.example.ui.theme.GridMajorBlue
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarGold
import com.example.ui.theme.SpaceObsidian
import com.example.ui.theme.ToxicLime
import com.example.ui.theme.UltravioletPulse
import java.util.EnumMap
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val OrbPalette = listOf(
    NeonCyan,
    PlasmaMagenta,
    ToxicLime,
    SolarGold,
    UltravioletPulse,
    Color(0xFF38BDF8),
)

private val BackdropGradientColors = listOf(ArenaDeepNavy, SpaceObsidian)
private const val ARENA_MINOR_GRID_ALPHA = 0f
private const val ARENA_MAJOR_GRID_ALPHA = 0f
private val BorderOuterStroke = Stroke(width = 28f)
private val BorderMidStroke = Stroke(width = 10f)
private val BorderInnerStroke = Stroke(width = 3.5f)
private val LootOrbStroke = Stroke(width = 1.6f)
private val BoosterRimStroke = Stroke(width = 3.6f)
private val MagnetArmOuterStroke = Stroke(width = 10.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val MagnetArmInnerStroke = Stroke(width = 5.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val BoltOuterStroke = Stroke(width = 5.5f, join = StrokeJoin.Round)
private val MagnetWaveStroke = Stroke(width = 2.2f)
private val BoosterDashIntervals = floatArrayOf(12f, 10f)
private val MagnetDashIntervals = floatArrayOf(14f, 12f)
private val ShieldDashIntervals = floatArrayOf(10f, 8f)

private val QuantizedEffectStrokes: Array<Stroke> = Array(48) { idx ->
    Stroke(width = (idx + 2) * 0.5f)
}

private fun quantizedEffectStroke(targetWidth: Float): Stroke {
    val idx = ((targetWidth * 2f).roundToInt() - 2).coerceIn(0, QuantizedEffectStrokes.lastIndex)
    return QuantizedEffectStrokes[idx]
}

private val BoosterHaloColorsByType: EnumMap<ArenaBoosterType, List<Color>> =
    EnumMap<ArenaBoosterType, List<Color>>(ArenaBoosterType::class.java).apply {
        ArenaBoosterType.entries.forEach { type ->
            put(
                type,
                listOf(
                    type.glowHighlightColor.copy(alpha = 0.52f),
                    type.accentColor.copy(alpha = 0.28f),
                    Color.Transparent,
                ),
            )
        }
    }

private val BoosterCoreColorsByType: EnumMap<ArenaBoosterType, List<Color>> =
    EnumMap<ArenaBoosterType, List<Color>>(ArenaBoosterType::class.java).apply {
        ArenaBoosterType.entries.forEach { type ->
            put(
                type,
                listOf(
                    type.glowHighlightColor.copy(alpha = 0.96f),
                    type.accentColor.copy(alpha = 0.92f),
                    type.accentColor.copy(alpha = 0.84f),
                ),
            )
        }
    }

private class BackdropBrushCache {
    var width: Float = -1f
    var height: Float = -1f
    var brush: Brush? = null

    fun resolve(size: Size): Brush {
        if (brush == null || width != size.width || height != size.height) {
            width = size.width
            height = size.height
            brush = Brush.radialGradient(
                colors = BackdropGradientColors,
                center = Offset(size.width * 0.5f, size.height * 0.45f),
                radius = size.maxDimension * 0.85f,
            )
        }
        return brush!!
    }
}

internal fun isCircleInView(
    x: Float,
    y: Float,
    pad: Float,
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
): Boolean = x >= viewLeft - pad &&
    x <= viewRight + pad &&
    y >= viewTop - pad &&
    y <= viewBottom + pad

private val CosmicDustColors = arrayOf(
    Color(0xFF4F7CFF).copy(alpha = 0.13f),
    UltravioletPulse.copy(alpha = 0.12f),
    NeonBlue.copy(alpha = 0.14f),
    NeonCyan.copy(alpha = 0.10f),
    Color(0xFFA5B4FC).copy(alpha = 0.16f),
    Color(0xFFC4B5FD).copy(alpha = 0.18f),
)

private class StarDustSpec(
    val normX: Float,
    val normY: Float,
    val parallaxFactor: Float,
    val radiusPx: Float,
    val color: Color,
    val haloColor: Color,
    val hasHalo: Boolean,
)

private val ParallaxStarSpecs: Array<StarDustSpec> = run {
    val rng = Random(0x5EED_57A2)
    Array(64) { idx ->
        val isMidLayer = idx >= 42
        val color = CosmicDustColors[idx % CosmicDustColors.size]
        val radiusPx = if (isMidLayer) {
            1.9f + rng.nextFloat() * 1.3f
        } else {
            1.1f + rng.nextFloat() * 1.1f
        }
        StarDustSpec(
            normX = rng.nextFloat(),
            normY = rng.nextFloat(),
            parallaxFactor = if (isMidLayer) 0.34f else 0.16f,
            radiusPx = radiusPx,
            color = color,
            haloColor = color.copy(alpha = color.alpha * 0.38f),
            hasHalo = isMidLayer && (idx % 3 == 0),
        )
    }
}

internal fun wrapParallaxCoord(
    normCoord: Float,
    cameraWorld: Float,
    parallaxFactor: Float,
    viewSpan: Float,
    margin: Float = 60f,
): Float {
    val tileSpan = (viewSpan + margin * 2f).coerceAtLeast(1f)
    val raw = (normCoord * tileSpan - cameraWorld * parallaxFactor) % tileSpan
    val wrapped = if (raw < 0f) raw + tileSpan else raw
    return wrapped - margin
}

private class EdgeSpeedLineSpec(
    val isRightSide: Boolean,
    val edgeOffsetFrac: Float,
    val yNorm: Float,
    val lengthFrac: Float,
    val strokeWidth: Float,
    val speed: Float,
    val phase: Float,
    val baseAlpha: Float,
    val useGlowTint: Boolean,
)

private val EdgeSpeedLineSpecs: Array<EdgeSpeedLineSpec> = run {
    val rng = Random(0xB005_71E5)
    Array(18) { idx ->
        EdgeSpeedLineSpec(
            isRightSide = idx % 2 == 1,
            edgeOffsetFrac = 0.085f + rng.nextFloat() * 0.060f, // strictly outer 8.5%..14.5% strips
            yNorm = 0.07f + rng.nextFloat() * 0.86f,
            lengthFrac = 0.045f + rng.nextFloat() * 0.045f,
            strokeWidth = 1.6f + rng.nextFloat() * 1.5f,
            speed = 2.7f + rng.nextFloat() * 2.1f,
            phase = rng.nextFloat(),
            baseAlpha = 0.24f + rng.nextFloat() * 0.18f,
            useGlowTint = idx % 3 != 0,
        )
    }
}

internal class BoostSpeedLineState {
    var intensity: Float = 0f
        private set
    private var lastWorldTimeSec: Float = -1f

    fun step(isBoosting: Boolean, worldTimeSec: Float): Float {
        val dt = if (lastWorldTimeSec < 0f || worldTimeSec < lastWorldTimeSec) {
            0.016f
        } else {
            (worldTimeSec - lastWorldTimeSec).coerceIn(0f, 0.05f)
        }
        lastWorldTimeSec = worldTimeSec

        val target = if (isBoosting) 1f else 0f
        val rate = if (isBoosting) 7.5f else 4.5f
        intensity = when {
            intensity < target -> (intensity + rate * dt).coerceAtMost(1f)
            intensity > target -> (intensity - rate * dt).coerceAtLeast(0f)
            else -> intensity
        }
        return intensity
    }
}

internal fun edgeSpeedLineAlpha(
    progress: Float,
    intensity: Float,
    baseAlpha: Float,
): Float {
    val envelope = (progress * 5f).coerceAtMost(1f) * ((1f - progress) * 2.85f).coerceAtMost(1f)
    return (baseAlpha * envelope.coerceAtLeast(0f) * intensity).coerceIn(0f, 0.55f)
}

private val WarmAmberWallGlow = Color(0xFFFFCA62)
private val WallEdgeGlowColors = listOf(
    WarmAmberWallGlow.copy(alpha = 0.24f),
    WarmAmberWallGlow.copy(alpha = 0.10f),
    Color.Transparent,
)
private val WallEdgeGlowColorsReversed = listOf(
    Color.Transparent,
    WarmAmberWallGlow.copy(alpha = 0.10f),
    WarmAmberWallGlow.copy(alpha = 0.24f),
)

internal fun wallProximityIntensity(
    distanceFromWall: Float,
    warningDistance: Float = ArenaConfig.WALL_WARNING_DISTANCE,
): Float {
    if (warningDistance <= 0f || distanceFromWall >= warningDistance) return 0f
    val linear = (1f - (distanceFromWall / warningDistance)).coerceIn(0f, 1f)
    return linear * (0.35f + 0.65f * linear)
}

private class WallGlowBrushCache {
    private var cachedWidth: Float = -1f
    private var cachedHeight: Float = -1f
    var edgeThicknessX: Float = 0f
        private set
    var edgeThicknessY: Float = 0f
        private set
    var leftBrush: Brush? = null
        private set
    var rightBrush: Brush? = null
        private set
    var topBrush: Brush? = null
        private set
    var bottomBrush: Brush? = null
        private set

    fun ensureForSize(width: Float, height: Float) {
        if (leftBrush != null && cachedWidth == width && cachedHeight == height) return
        cachedWidth = width
        cachedHeight = height
        edgeThicknessX = (width * 0.16f).coerceIn(48f, 140f)
        edgeThicknessY = (height * 0.12f).coerceIn(48f, 140f)
        leftBrush = Brush.horizontalGradient(
            colors = WallEdgeGlowColors,
            startX = 0f,
            endX = edgeThicknessX,
        )
        rightBrush = Brush.horizontalGradient(
            colors = WallEdgeGlowColorsReversed,
            startX = width - edgeThicknessX,
            endX = width,
        )
        topBrush = Brush.verticalGradient(
            colors = WallEdgeGlowColors,
            startY = 0f,
            endY = edgeThicknessY,
        )
        bottomBrush = Brush.verticalGradient(
            colors = WallEdgeGlowColorsReversed,
            startY = height - edgeThicknessY,
            endY = height,
        )
    }
}

@Composable
fun ArenaCanvas(
    engine: ArenaEngine,
    frameTick: Long,
    modifier: Modifier = Modifier,
) {
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(220, 244, 247, 255)
            textSize = 26f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(6f, 0f, 0f, android.graphics.Color.argb(200, 6, 8, 18))
        }
    }
    val boosterBadgePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 34f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(8f, 0f, 0f, android.graphics.Color.argb(210, 255, 160, 0))
        }
    }
    val boosterBadgeStrokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(217, 119, 6)
            style = Paint.Style.STROKE
            strokeWidth = 5f
            textSize = 34f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val reusablePath = remember { Path() }
    val snakeRibbonBuffer = remember { SnakeRibbonBuffer(initialCapacity = 128) }
    val backdropCache = remember { BackdropBrushCache() }
    val boostSpeedLineState = remember { BoostSpeedLineState() }
    val wallGlowCache = remember { WallGlowBrushCache() }
    val arenaCorners = remember(engine.arenaWidth, engine.arenaHeight) {
        listOf(
            Offset(0f, 0f),
            Offset(engine.arenaWidth, 0f),
            Offset(0f, engine.arenaHeight),
            Offset(engine.arenaWidth, engine.arenaHeight),
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        @Suppress("UNUSED_VARIABLE")
        val currentTick = frameTick

        // Deep space ambient backdrop
        drawRect(brush = backdropCache.resolve(size))

        val cam = engine.camera
        val zoom = cam.zoom
        val screenCenterX = size.width * 0.5f
        val screenCenterY = size.height * 0.5f

        // Subtle multi-depth parallax cosmic dust behind all world entities
        drawParallaxStarfield(
            cameraX = cam.x,
            cameraY = cam.y,
        )

        val halfWorldW = screenCenterX / zoom
        val halfWorldH = screenCenterY / zoom
        val cullPad = 130f
        val viewLeft = cam.x - halfWorldW - cullPad
        val viewRight = cam.x + halfWorldW + cullPad
        val viewTop = cam.y - halfWorldH - cullPad
        val viewBottom = cam.y + halfWorldH + cullPad

        withTransform({
            translate(left = screenCenterX, top = screenCenterY)
            scale(scaleX = zoom, scaleY = zoom, pivot = Offset.Zero)
            translate(left = -cam.x, top = -cam.y)
        }) {
            drawArenaGrid(
                viewLeft = viewLeft,
                viewRight = viewRight,
                viewTop = viewTop,
                viewBottom = viewBottom,
                arenaW = engine.arenaWidth,
                arenaH = engine.arenaHeight,
            )

            drawArenaBorders(
                arenaW = engine.arenaWidth,
                arenaH = engine.arenaHeight,
                corners = arenaCorners,
                worldTime = engine.worldTimeSeconds,
            )

            drawVisibleFoodOrbs(
                spatialGrid = engine.spatialGrid,
                viewLeft = viewLeft,
                viewRight = viewRight,
                viewTop = viewTop,
                viewBottom = viewBottom,
                worldTime = engine.worldTimeSeconds,
            )

            drawVisibleBoosters(
                boosters = engine.boosters,
                viewLeft = viewLeft,
                viewRight = viewRight,
                viewTop = viewTop,
                viewBottom = viewBottom,
                worldTime = engine.worldTimeSeconds,
                badgePaint = boosterBadgePaint,
                badgeStrokePaint = boosterBadgeStrokePaint,
                reusablePath = reusablePath,
            )

            drawVisibleParticles(
                particles = engine.particles,
                viewLeft = viewLeft,
                viewRight = viewRight,
                viewTop = viewTop,
                viewBottom = viewBottom,
            )

            drawVisibleShockwaves(
                rings = engine.sparkParticleSystem.shockwaveRings,
                viewLeft = viewLeft,
                viewRight = viewRight,
                viewTop = viewTop,
                viewBottom = viewBottom,
            )

            engine.spatialGrid.forEachSnakeInBounds(
                minX = viewLeft,
                minY = viewTop,
                maxX = viewRight,
                maxY = viewBottom,
            ) { snake ->
                if (snake.isAlive) {
                    drawSnake(
                        snake = snake,
                        viewLeft = viewLeft,
                        viewRight = viewRight,
                        viewTop = viewTop,
                        viewBottom = viewBottom,
                        worldTime = engine.worldTimeSeconds,
                        labelPaint = labelPaint,
                        reusablePath = reusablePath,
                        ribbonBuffer = snakeRibbonBuffer,
                    )
                }
            }

            drawVisibleNeonSparks(
                sparks = engine.sparkParticleSystem.sparkParticles,
                viewLeft = viewLeft,
                viewRight = viewRight,
                viewTop = viewTop,
                viewBottom = viewBottom,
            )
        }

        // Player-skin-tinted edge speed lines during boost (smoothly fades out when boost ends)
        val player = engine.playerSnake
        val boostIntensity = boostSpeedLineState.step(
            isBoosting = player?.isAlive == true && player.isBoosting,
            worldTimeSec = engine.worldTimeSeconds,
        )
        if (boostIntensity > 0.005f && player != null) {
            drawBoostSpeedLines(
                primaryColor = player.skin.primaryColor,
                glowColor = player.skin.glowColor,
                worldTimeSec = engine.worldTimeSeconds,
                intensity = boostIntensity,
            )
        }

        // Calm pale-amber glow on the screen edge matching nearby arena wall(s)
        if (player != null && player.isAlive) {
            drawWallProximityEdgeGlow(
                player = player,
                arenaWidth = engine.arenaWidth,
                arenaHeight = engine.arenaHeight,
                cache = wallGlowCache,
            )
        }
    }
}

private fun DrawScope.drawWallProximityEdgeGlow(
    player: SnakeEntity,
    arenaWidth: Float,
    arenaHeight: Float,
    cache: WallGlowBrushCache,
) {
    val margin = player.headRadius * 0.85f
    val leftIntensity = wallProximityIntensity((player.headX - margin).coerceAtLeast(0f))
    val rightIntensity = wallProximityIntensity((arenaWidth - margin - player.headX).coerceAtLeast(0f))
    val topIntensity = wallProximityIntensity((player.headY - margin).coerceAtLeast(0f))
    val bottomIntensity = wallProximityIntensity((arenaHeight - margin - player.headY).coerceAtLeast(0f))

    if (leftIntensity <= 0.005f &&
        rightIntensity <= 0.005f &&
        topIntensity <= 0.005f &&
        bottomIntensity <= 0.005f
    ) {
        return
    }

    val width = size.width
    val height = size.height
    if (width <= 1f || height <= 1f) return
    cache.ensureForSize(width, height)

    if (leftIntensity > 0.005f) {
        cache.leftBrush?.let { brush ->
            drawRect(
                brush = brush,
                topLeft = Offset.Zero,
                size = Size(cache.edgeThicknessX, height),
                alpha = leftIntensity,
            )
        }
    }
    if (rightIntensity > 0.005f) {
        cache.rightBrush?.let { brush ->
            drawRect(
                brush = brush,
                topLeft = Offset(width - cache.edgeThicknessX, 0f),
                size = Size(cache.edgeThicknessX, height),
                alpha = rightIntensity,
            )
        }
    }
    if (topIntensity > 0.005f) {
        cache.topBrush?.let { brush ->
            drawRect(
                brush = brush,
                topLeft = Offset.Zero,
                size = Size(width, cache.edgeThicknessY),
                alpha = topIntensity,
            )
        }
    }
    if (bottomIntensity > 0.005f) {
        cache.bottomBrush?.let { brush ->
            drawRect(
                brush = brush,
                topLeft = Offset(0f, height - cache.edgeThicknessY),
                size = Size(width, cache.edgeThicknessY),
                alpha = bottomIntensity,
            )
        }
    }
}

private fun DrawScope.drawParallaxStarfield(
    cameraX: Float,
    cameraY: Float,
) {
    val width = size.width
    val height = size.height
    for (i in ParallaxStarSpecs.indices) {
        val star = ParallaxStarSpecs[i]
        val x = wrapParallaxCoord(star.normX, cameraX, star.parallaxFactor, width)
        val y = wrapParallaxCoord(star.normY, cameraY, star.parallaxFactor, height)
        val center = Offset(x, y)
        if (star.hasHalo) {
            drawCircle(
                color = star.haloColor,
                radius = star.radiusPx * 2.4f,
                center = center,
            )
        }
        drawCircle(
            color = star.color,
            radius = star.radiusPx,
            center = center,
        )
    }
}

private fun DrawScope.drawBoostSpeedLines(
    primaryColor: Color,
    glowColor: Color,
    worldTimeSec: Float,
    intensity: Float,
) {
    val width = size.width
    val height = size.height
    if (width <= 1f || height <= 1f) return
    val centerX = width * 0.5f
    val centerY = height * 0.5f
    val travelSpan = width * 0.075f
    val maxDim = size.maxDimension

    for (i in EdgeSpeedLineSpecs.indices) {
        val spec = EdgeSpeedLineSpecs[i]
        val rawProgress = (worldTimeSec * spec.speed + spec.phase) % 1f
        val progress = if (rawProgress < 0f) rawProgress + 1f else rawProgress
        val lineAlpha = edgeSpeedLineAlpha(progress, intensity, spec.baseAlpha)
        if (lineAlpha <= 0.004f) continue

        val anchorX = if (spec.isRightSide) {
            width * (1f - spec.edgeOffsetFrac)
        } else {
            width * spec.edgeOffsetFrac
        }
        val anchorY = height * spec.yNorm
        val dx = anchorX - centerX
        val dy = anchorY - centerY
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        val ux = dx / dist
        val uy = dy / dist

        val travel = progress * travelSpan
        val streakLen = maxDim * spec.lengthFrac * (0.55f + 0.45f * progress)
        val start = Offset(anchorX + ux * travel, anchorY + uy * travel)
        val end = Offset(anchorX + ux * (travel + streakLen), anchorY + uy * (travel + streakLen))
        val tintColor = if (spec.useGlowTint) glowColor else primaryColor

        drawLine(
            color = primaryColor.copy(alpha = lineAlpha * 0.42f),
            start = start,
            end = end,
            strokeWidth = spec.strokeWidth * 2.2f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tintColor.copy(alpha = lineAlpha),
            start = start,
            end = end,
            strokeWidth = spec.strokeWidth,
            cap = StrokeCap.Round,
        )
        if (spec.speed > 3.6f) {
            drawLine(
                color = Color.White.copy(alpha = lineAlpha * 0.62f),
                start = start,
                end = end,
                strokeWidth = spec.strokeWidth * 0.45f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawArenaGrid(
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
    arenaW: Float,
    arenaH: Float,
) {
    if (ARENA_MINOR_GRID_ALPHA <= 0f && ARENA_MAJOR_GRID_ALPHA <= 0f) return

    val cell = ArenaConfig.GRID_CELL_SIZE
    val startX = (floor(viewLeft.coerceAtLeast(0f) / cell) * cell).coerceAtLeast(0f)
    val endX = (ceil(viewRight.coerceAtMost(arenaW) / cell) * cell).coerceAtMost(arenaW)
    val startY = (floor(viewTop.coerceAtLeast(0f) / cell) * cell).coerceAtLeast(0f)
    val endY = (ceil(viewBottom.coerceAtMost(arenaH) / cell) * cell).coerceAtMost(arenaH)

    val lineTop = viewTop.coerceAtLeast(0f)
    val lineBottom = viewBottom.coerceAtMost(arenaH)
    val lineLeft = viewLeft.coerceAtLeast(0f)
    val lineRight = viewRight.coerceAtMost(arenaW)

    val minorGridColor = GridLineBlue.copy(alpha = ARENA_MINOR_GRID_ALPHA)
    val majorGridColor = GridMajorBlue.copy(alpha = ARENA_MAJOR_GRID_ALPHA)

    if (lineBottom > lineTop) {
        var x = startX
        while (x <= endX) {
            val isMajor = ((x / cell).toInt() % 5) == 0
            drawLine(
                color = if (isMajor) majorGridColor else minorGridColor,
                start = Offset(x, lineTop),
                end = Offset(x, lineBottom),
                strokeWidth = if (isMajor) 1.4f else 0.9f,
            )
            x += cell
        }
    }

    if (lineRight > lineLeft) {
        var y = startY
        while (y <= endY) {
            val isMajor = ((y / cell).toInt() % 5) == 0
            drawLine(
                color = if (isMajor) majorGridColor else minorGridColor,
                start = Offset(lineLeft, y),
                end = Offset(lineRight, y),
                strokeWidth = if (isMajor) 1.4f else 0.9f,
            )
            y += cell
        }
    }
}

private fun DrawScope.drawArenaBorders(
    arenaW: Float,
    arenaH: Float,
    corners: List<Offset>,
    worldTime: Float,
) {
    val pulse = 0.65f + 0.35f * sin(worldTime * 3.0f)

    val band = 900f
    val dangerFill = DangerCrimson.copy(alpha = 0.08f)
    drawRect(color = dangerFill, topLeft = Offset(-band, -band), size = Size(arenaW + band * 2f, band))
    drawRect(color = dangerFill, topLeft = Offset(-band, arenaH), size = Size(arenaW + band * 2f, band))
    drawRect(color = dangerFill, topLeft = Offset(-band, 0f), size = Size(band, arenaH))
    drawRect(color = dangerFill, topLeft = Offset(arenaW, 0f), size = Size(band, arenaH))

    val arenaSize = Size(arenaW, arenaH)
    drawRect(
        color = DangerCrimson.copy(alpha = 0.22f * pulse),
        topLeft = Offset.Zero,
        size = arenaSize,
        style = BorderOuterStroke,
    )
    drawRect(
        color = PlasmaMagenta.copy(alpha = 0.55f * pulse),
        topLeft = Offset.Zero,
        size = arenaSize,
        style = BorderMidStroke,
    )
    drawRect(
        color = Color(0xFFFFB3CE),
        topLeft = Offset.Zero,
        size = arenaSize,
        style = BorderInnerStroke,
    )

    for (i in corners.indices) {
        val c = corners[i]
        drawCircle(color = DangerCrimson.copy(alpha = 0.35f * pulse), radius = 34f, center = c)
        drawCircle(color = Color.White, radius = 8f, center = c)
    }
}

private fun DrawScope.drawVisibleFoodOrbs(
    spatialGrid: ArenaSpatialGrid,
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
    worldTime: Float,
) {
    spatialGrid.forEachFoodInBounds(
        minX = viewLeft,
        minY = viewTop,
        maxX = viewRight,
        maxY = viewBottom,
    ) { orb ->
        if (!orb.isConsumed &&
            orb.x >= viewLeft && orb.x <= viewRight &&
            orb.y >= viewTop && orb.y <= viewBottom
        ) {
            val color = OrbPalette[orb.colorIndex % OrbPalette.size]
            val speed = if (orb.isLootDrop) 6.5f else 4.0f
            val pulse = 1f + (if (orb.isLootDrop) 0.20f else 0.14f) * sin(worldTime * speed + orb.pulsePhase)
            val r = orb.radius * pulse
            val center = Offset(orb.x, orb.y)

            drawCircle(
                color = color.copy(alpha = if (orb.isLootDrop) 0.32f else if (orb.isBoostDrop) 0.18f else 0.24f),
                radius = r * (if (orb.isLootDrop) 2.55f else 2.25f),
                center = center,
            )
            if (orb.isLootDrop) {
                drawCircle(
                    color = SolarGold.copy(alpha = 0.50f),
                    radius = r * 1.45f,
                    center = center,
                    style = LootOrbStroke,
                )
            }
            drawCircle(
                color = color.copy(alpha = 0.92f),
                radius = r,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.88f),
                radius = r * 0.44f,
                center = center,
            )
        }
    }
}

private fun DrawScope.drawVisibleBoosters(
    boosters: List<ArenaBoosterPickup>,
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
    worldTime: Float,
    badgePaint: Paint,
    badgeStrokePaint: Paint,
    reusablePath: Path,
) {
    for (i in boosters.indices) {
        val booster = boosters[i]
        if (booster.isCollected) continue
        if (booster.x < viewLeft || booster.x > viewRight || booster.y < viewTop || booster.y > viewBottom) {
            continue
        }
        val color = booster.type.accentColor
        val highlight = booster.type.glowHighlightColor
        val pulse = 1f + 0.10f * sin(worldTime * 4.5f + booster.pulsePhase)
        val r = booster.radius * pulse
        val center = Offset(booster.x, booster.y)

        // Bright multi-stop neon bloom (non-dark radial halo)
        drawCircle(
            brush = Brush.radialGradient(
                colors = BoosterHaloColorsByType.getValue(booster.type),
                center = center,
                radius = r * 2.15f,
            ),
            radius = r * 2.15f,
            center = center,
        )

        // Luminous neon orb core (vibrant bright neon gradient, no dark fill)
        drawCircle(
            brush = Brush.radialGradient(
                colors = BoosterCoreColorsByType.getValue(booster.type),
                center = center,
                radius = r,
            ),
            radius = r,
            center = center,
        )

        // Crisp glowing neon rim
        drawCircle(
            color = Color.White.copy(alpha = 0.92f),
            radius = r,
            center = center,
            style = BoosterRimStroke,
        )

        // Rotating dashed outer neon halo ring
        drawCircle(
            color = highlight.copy(alpha = 0.88f),
            radius = r * 1.34f,
            center = center,
            style = Stroke(
                width = 2.4f,
                pathEffect = PathEffect.dashPathEffect(BoosterDashIntervals, worldTime * 38f),
            ),
        )

        when (booster.type) {
            ArenaBoosterType.MAGNET -> {
                // Enlarged luminous horseshoe U-magnet icon (reusing single Path)
                val arcR = r * 0.46f
                reusablePath.reset()
                reusablePath.moveTo(center.x - arcR, center.y - arcR * 0.46f)
                reusablePath.lineTo(center.x - arcR, center.y + arcR * 0.16f)
                reusablePath.quadraticTo(center.x - arcR, center.y + arcR, center.x, center.y + arcR)
                reusablePath.quadraticTo(center.x + arcR, center.y + arcR, center.x + arcR, center.y + arcR * 0.16f)
                reusablePath.lineTo(center.x + arcR, center.y - arcR * 0.46f)
                drawPath(
                    path = reusablePath,
                    color = color.copy(alpha = 0.95f),
                    style = MagnetArmOuterStroke,
                )
                drawPath(
                    path = reusablePath,
                    color = Color.White,
                    style = MagnetArmInnerStroke,
                )
                drawCircle(color = SolarGold, radius = 4.5f, center = Offset(center.x - arcR, center.y - arcR * 0.68f))
                drawCircle(color = SolarGold, radius = 4.5f, center = Offset(center.x + arcR, center.y - arcR * 0.68f))
            }

            ArenaBoosterType.SCORE_2X -> {
                val textY = center.y + 12f
                drawContext.canvas.nativeCanvas.drawText(
                    "2X",
                    center.x,
                    textY,
                    badgeStrokePaint,
                )
                drawContext.canvas.nativeCanvas.drawText(
                    "2X",
                    center.x,
                    textY,
                    badgePaint,
                )
            }

            ArenaBoosterType.FREE_TURBO -> {
                // Enlarged glowing lightning bolt glyph (reusing single Path)
                val s = r * 0.62f
                reusablePath.reset()
                reusablePath.moveTo(center.x + s * 0.18f, center.y - s)
                reusablePath.lineTo(center.x - s * 0.54f, center.y + s * 0.08f)
                reusablePath.lineTo(center.x - s * 0.04f, center.y + s * 0.08f)
                reusablePath.lineTo(center.x - s * 0.22f, center.y + s)
                reusablePath.lineTo(center.x + s * 0.54f, center.y - s * 0.12f)
                reusablePath.lineTo(center.x + s * 0.04f, center.y - s * 0.12f)
                reusablePath.close()
                drawPath(
                    path = reusablePath,
                    color = color.copy(alpha = 0.85f),
                    style = BoltOuterStroke,
                )
                drawPath(path = reusablePath, color = Color.White)
            }

            ArenaBoosterType.PHASE_SHIFT -> {
                // Twin spectral phase wave glyph (reusing single Path, zero allocations)
                val w = r * 0.56f
                val h = r * 0.42f
                reusablePath.reset()
                reusablePath.moveTo(center.x - w, center.y - h * 0.28f)
                reusablePath.cubicTo(
                    center.x - w * 0.35f, center.y - h * 1.10f,
                    center.x + w * 0.35f, center.y + h * 0.44f,
                    center.x + w, center.y - h * 0.34f,
                )
                reusablePath.moveTo(center.x - w, center.y + h * 0.52f)
                reusablePath.cubicTo(
                    center.x - w * 0.35f, center.y - h * 0.30f,
                    center.x + w * 0.35f, center.y + h * 1.24f,
                    center.x + w, center.y + h * 0.46f,
                )
                drawPath(
                    path = reusablePath,
                    color = color.copy(alpha = 0.92f),
                    style = MagnetArmOuterStroke,
                )
                drawPath(
                    path = reusablePath,
                    color = Color.White,
                    style = MagnetArmInnerStroke,
                )
                drawCircle(color = highlight, radius = 3.2f, center = Offset(center.x - w, center.y - h * 0.28f))
                drawCircle(color = highlight, radius = 3.2f, center = Offset(center.x + w, center.y + h * 0.46f))
            }
        }
    }
}

private fun DrawScope.drawVisibleParticles(
    particles: List<DeathBurstParticle>,
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
) {
    for (i in particles.indices) {
        val p = particles[i]
        if (p.x < viewLeft || p.x > viewRight || p.y < viewTop || p.y > viewBottom) continue
        val alpha = (p.lifeSec / p.maxLifeSec).coerceIn(0f, 1f)
        val center = Offset(p.x, p.y)
        drawCircle(
            color = p.color.copy(alpha = alpha * 0.45f),
            radius = p.radius * 2.1f,
            center = center,
        )
        drawCircle(
            color = Color.White.copy(alpha = alpha * 0.85f),
            radius = p.radius * alpha,
            center = center,
        )
    }
}

private fun DrawScope.drawVisibleShockwaves(
    rings: List<NeonShockwaveRing>,
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
) {
    for (i in rings.indices) {
        val ring = rings[i]
        val pad = ring.maxRadius + ring.strokeWidth
        if (ring.x + pad < viewLeft || ring.x - pad > viewRight ||
            ring.y + pad < viewTop || ring.y - pad > viewBottom
        ) {
            continue
        }
        val lifeRatio = (ring.lifeSec / ring.maxLifeSec).coerceIn(0f, 1f)
        val center = Offset(ring.x, ring.y)
        val dynamicStroke = (ring.strokeWidth * (0.4f + 0.6f * lifeRatio)).coerceAtLeast(1.2f)

        // Outer diffuse neon shockwave bloom
        drawCircle(
            color = ring.color.copy(alpha = lifeRatio * 0.36f),
            radius = ring.radius,
            center = center,
            style = quantizedEffectStroke(dynamicStroke * 2.8f),
        )
        // Bright neon shockwave ring
        drawCircle(
            color = ring.highlightColor.copy(alpha = lifeRatio * 0.88f),
            radius = ring.radius,
            center = center,
            style = quantizedEffectStroke(dynamicStroke),
        )
        // Crisp white inner glint
        drawCircle(
            color = Color.White.copy(alpha = lifeRatio * 0.72f),
            radius = ring.radius,
            center = center,
            style = quantizedEffectStroke((dynamicStroke * 0.38f).coerceAtLeast(1f)),
        )
    }
}

private fun DrawScope.drawVisibleNeonSparks(
    sparks: List<NeonSparkParticle>,
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
) {
    for (i in sparks.indices) {
        val spark = sparks[i]
        if (spark.x < viewLeft || spark.x > viewRight || spark.y < viewTop || spark.y > viewBottom) {
            continue
        }
        val lifeRatio = (spark.lifeSec / spark.maxLifeSec).coerceIn(0f, 1f)
        val head = Offset(spark.x, spark.y)

        when (spark.style) {
            NeonSparkStyle.STREAK -> {
                val tailFactor = spark.tailScale * (0.35f + 0.65f * lifeRatio)
                val tail = Offset(
                    x = spark.x - spark.vx * tailFactor,
                    y = spark.y - spark.vy * tailFactor,
                )
                val w = spark.thickness * (0.45f + 0.55f * lifeRatio)

                // Outer neon bloom streak
                drawLine(
                    color = spark.primaryColor.copy(alpha = lifeRatio * 0.36f),
                    start = tail,
                    end = head,
                    strokeWidth = w * 3.1f,
                    cap = StrokeCap.Round,
                )
                // Main glowing neon spark body
                drawLine(
                    color = spark.highlightColor.copy(alpha = lifeRatio * 0.90f),
                    start = tail,
                    end = head,
                    strokeWidth = w * 1.45f,
                    cap = StrokeCap.Round,
                )
                // White-hot plasma core
                drawLine(
                    color = Color.White.copy(alpha = lifeRatio * 0.96f),
                    start = tail,
                    end = head,
                    strokeWidth = (w * 0.62f).coerceAtLeast(1f),
                    cap = StrokeCap.Round,
                )
                // Intense leading spark head flare
                drawCircle(
                    color = Color.White.copy(alpha = lifeRatio * 0.95f),
                    radius = w * 0.68f,
                    center = head,
                )
            }

            NeonSparkStyle.EMBER -> {
                val r = spark.thickness * (0.50f + 0.50f * lifeRatio)
                drawCircle(
                    color = spark.primaryColor.copy(alpha = lifeRatio * 0.38f),
                    radius = r * 2.4f,
                    center = head,
                )
                drawCircle(
                    color = spark.highlightColor.copy(alpha = lifeRatio * 0.90f),
                    radius = r,
                    center = head,
                )
                drawCircle(
                    color = Color.White.copy(alpha = lifeRatio * 0.94f),
                    radius = r * 0.44f,
                    center = head,
                )
            }
        }
    }
}

private fun DrawScope.drawSnake(
    snake: SnakeEntity,
    viewLeft: Float,
    viewRight: Float,
    viewTop: Float,
    viewBottom: Float,
    worldTime: Float,
    labelPaint: Paint,
    reusablePath: Path,
    ribbonBuffer: SnakeRibbonBuffer,
) {
    val segments = snake.segments
    if (segments.isEmpty()) return

    val skin = snake.skin
    val isShielded = snake.spawnProtectionSec > 0f
    val shieldAlpha = if (isShielded) 0.55f + 0.25f * sin(worldTime * 14f) else 1f
    val isPhasing = snake.isPhaseIntangible
    val isPhaseExpiring = isPhasing && (
        snake.phaseExitGraceSec > 0f ||
            (snake.isPhaseShiftActive && snake.phaseShiftRemainingSec in 0.001f..0.75f)
        )
    val phaseAlpha = when {
        !isPhasing -> 1f
        isPhaseExpiring -> if (((worldTime * 18f).toInt() and 1) == 0) 0.24f else 0.76f
        else -> 0.42f
    }
    val effectiveAlpha = (shieldAlpha * phaseAlpha).coerceIn(0.18f, 1f)
    val segCullPad = snake.bodyRadius * 2.5f

    // Determine contiguous visible segment span (+2 anchor segments) so off-screen edges never cut the ribbon
    var minVisIdx = segments.size
    var maxVisIdx = -1
    for (i in segments.indices) {
        val seg = segments[i]
        if (isCircleInView(seg.x, seg.y, segCullPad, viewLeft, viewRight, viewTop, viewBottom)) {
            if (i < minVisIdx) minVisIdx = i
            if (i > maxVisIdx) maxVisIdx = i
        }
    }

    val headR = snake.headRadius
    val extraPad = when {
        snake.isMagnetBoosterActive && snake.isPlayer -> ArenaConfig.MAGNET_BOOSTER_RADIUS
        snake.isMagnetBoosterActive || isPhasing -> headR * 1.4f
        else -> 0f
    }
    val headCullPad = headR * 2.8f + extraPad
    val drawHead = isCircleInView(snake.headX, snake.headY, headCullPad, viewLeft, viewRight, viewTop, viewBottom)

    val startIdx = if (maxVisIdx >= minVisIdx) (minVisIdx - 2).coerceAtLeast(0) else 0
    val endIdx = when {
        maxVisIdx >= minVisIdx -> (maxVisIdx + 2).coerceAtMost(segments.lastIndex)
        drawHead && segments.size >= 2 -> segments.lastIndex.coerceAtMost(4)
        else -> -1
    }
    if (endIdx > startIdx) {
        ribbonBuffer.loadFromArenaSegments(
            segments = segments,
            startIndex = startIdx,
            endIndex = endIdx,
            bodyRadius = snake.bodyRadius,
            headX = snake.headX,
            headY = snake.headY,
        )
    } else {
        ribbonBuffer.pointCount = 0
    }

    if (ribbonBuffer.pointCount < 2 && !drawHead) {
        return
    }

    val headCenter = Offset(snake.headX, snake.headY)
    val angle = snake.angleRadians

    drawOrganicSnake(
        buffer = ribbonBuffer,
        skin = skin,
        trailStyle = snake.trailStyle,
        eyeStyle = snake.eyeStyle,
        isBoosting = snake.isBoosting,
        worldTime = worldTime,
        shieldAlpha = effectiveAlpha,
        startSegmentIndex = startIdx,
        totalSegments = segments.size,
        isTailTipIncluded = (endIdx == segments.lastIndex),
        drawHead = drawHead,
        headCenter = headCenter,
        headRadius = headR,
        headAngleRadians = angle,
    )

    if (!drawHead) return

    // Active Magnet booster field aura
    if (snake.isMagnetBoosterActive) {
        if (snake.isPlayer) {
            val wave = (worldTime * 1.4f) % 1f
            drawCircle(
                color = NeonCyan.copy(alpha = 0.22f * (1f - wave)),
                radius = headR * 2.1f + (ArenaConfig.MAGNET_BOOSTER_RADIUS - headR * 2.1f) * wave,
                center = headCenter,
                style = MagnetWaveStroke,
            )
            drawCircle(
                color = NeonCyan.copy(alpha = 0.14f),
                radius = ArenaConfig.MAGNET_BOOSTER_RADIUS * 0.5f,
                center = headCenter,
                style = Stroke(
                    width = 1.6f,
                    pathEffect = PathEffect.dashPathEffect(MagnetDashIntervals, -worldTime * 48f),
                ),
            )
        } else {
            // Lightweight pulsing cyan halo for bot MAGNET indicator
            val pulse = 0.5f + 0.5f * sin(worldTime * 5.2f)
            drawCircle(
                color = ArenaBoosterType.MAGNET.accentColor.copy(alpha = 0.42f + 0.26f * pulse),
                radius = headR * (1.85f + 0.35f * pulse),
                center = headCenter,
                style = MagnetWaveStroke,
            )
            drawCircle(
                color = ArenaBoosterType.MAGNET.glowHighlightColor.copy(alpha = 0.14f),
                radius = headR * 2.35f,
                center = headCenter,
                style = quantizedEffectStroke(1.5f),
            )
        }
    }

    // Lightweight pulsing turbo ring on bots with FREE_TURBO active
    if (!snake.isPlayer && snake.isFreeTurboActive) {
        val turboPulse = 0.5f + 0.5f * sin(worldTime * 11f)
        drawCircle(
            color = ArenaBoosterType.FREE_TURBO.accentColor.copy(alpha = 0.48f + 0.30f * turboPulse),
            radius = headR * (1.58f + 0.28f * turboPulse),
            center = headCenter,
            style = quantizedEffectStroke(3.0f),
        )
        drawCircle(
            color = ArenaBoosterType.FREE_TURBO.glowHighlightColor.copy(alpha = 0.22f + 0.18f * turboPulse),
            radius = headR * 1.98f,
            center = headCenter,
            style = quantizedEffectStroke(1.5f),
        )
    }

    // Spectral electric aura around head during PHASE_SHIFT (with rapid warning flicker before solidifying)
    if (isPhasing) {
        val phasePulse = 0.5f + 0.5f * sin(worldTime * if (isPhaseExpiring) 24f else 9f)
        val auraAlpha = if (isPhaseExpiring) 0.32f + 0.48f * phasePulse else 0.42f + 0.22f * phasePulse
        drawCircle(
            color = ArenaBoosterType.PHASE_SHIFT.accentColor.copy(alpha = auraAlpha),
            radius = headR * (1.52f + 0.24f * phasePulse),
            center = headCenter,
            style = quantizedEffectStroke(2.6f),
        )
        drawCircle(
            color = ArenaBoosterType.PHASE_SHIFT.glowHighlightColor.copy(alpha = auraAlpha * 0.62f),
            radius = headR * 1.92f,
            center = headCenter,
            style = quantizedEffectStroke(1.5f),
        )
    }

    // Spawn protection dashed neon ring
    if (isShielded) {
        drawCircle(
            color = Color.White.copy(alpha = 0.78f),
            radius = headR * 1.68f,
            center = headCenter,
            style = Stroke(
                width = 2.6f,
                pathEffect = PathEffect.dashPathEffect(ShieldDashIntervals, worldTime * 50f),
            ),
        )
    }

    // #1 Leader Crown above head (reusing Path)
    if (snake.isLeader) {
        val crownBaseY = headCenter.y - headR - 14f
        reusablePath.reset()
        reusablePath.moveTo(headCenter.x - 11f, crownBaseY)
        reusablePath.lineTo(headCenter.x - 13f, crownBaseY - 12f)
        reusablePath.lineTo(headCenter.x - 5f, crownBaseY - 5f)
        reusablePath.lineTo(headCenter.x, crownBaseY - 15f)
        reusablePath.lineTo(headCenter.x + 5f, crownBaseY - 5f)
        reusablePath.lineTo(headCenter.x + 13f, crownBaseY - 12f)
        reusablePath.lineTo(headCenter.x + 11f, crownBaseY)
        reusablePath.close()
        drawPath(path = reusablePath, color = SolarGold)
    }

    // Floating Bot Nameplate
    if (!snake.isPlayer) {
        val labelY = headCenter.y - headR - (if (snake.isLeader) 34f else 14f)
        drawContext.canvas.nativeCanvas.drawText(
            snake.displayName,
            headCenter.x,
            labelY,
            labelPaint,
        )
    }
}
