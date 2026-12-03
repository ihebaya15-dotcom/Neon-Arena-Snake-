package com.example.game.engine

import androidx.compose.ui.graphics.Color
import com.example.game.model.NeonShockwaveRing
import com.example.game.model.NeonSparkParticle
import com.example.game.model.NeonSparkStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure-JVM particle simulation for high-energy neon booster sparks and shockwave rings,
 * rendered on Jetpack Compose [androidx.compose.foundation.Canvas].
 */
class NeonParticleSystem(
    private val random: Random = Random.Default,
) {
    private val _sparkParticles = ArrayList<NeonSparkParticle>(MAX_SPARKS)
    val sparkParticles: List<NeonSparkParticle> get() = _sparkParticles

    private val _shockwaveRings = ArrayList<NeonShockwaveRing>(MAX_RINGS)
    val shockwaveRings: List<NeonShockwaveRing> get() = _shockwaveRings

    fun clear() {
        _sparkParticles.clear()
        _shockwaveRings.clear()
    }

    fun emitBoosterSparks(
        x: Float,
        y: Float,
        accentColor: Color,
        highlightColor: Color,
        baseRadius: Float,
        collectorAngleRadians: Float = 0f,
    ) {
        // 1. Expanding dual neon shockwave rings for instant pickup punch
        addShockwave(
            NeonShockwaveRing(
                x = x,
                y = y,
                startRadius = baseRadius * 0.65f,
                radius = baseRadius * 0.65f,
                maxRadius = baseRadius * 4.2f,
                lifeSec = 0.36f,
                maxLifeSec = 0.36f,
                strokeWidth = 6.0f,
                color = accentColor,
                highlightColor = highlightColor,
            ),
        )
        addShockwave(
            NeonShockwaveRing(
                x = x,
                y = y,
                startRadius = baseRadius * 0.35f,
                radius = baseRadius * 0.35f,
                maxRadius = baseRadius * 2.65f,
                lifeSec = 0.25f,
                maxLifeSec = 0.25f,
                strokeWidth = 3.4f,
                color = highlightColor,
                highlightColor = Color.White,
            ),
        )

        val twoPi = (2.0 * PI).toFloat()
        val momentumBoostX = cos(collectorAngleRadians) * 85f
        val momentumBoostY = sin(collectorAngleRadians) * 85f

        // 2. Fast directional laser spark streaks bursting radially
        val streakCount = 18
        for (i in 0 until streakCount) {
            val baseAngle = (i.toFloat() / streakCount) * twoPi
            val angle = baseAngle + (random.nextFloat() - 0.5f) * 0.38f
            val speed = 260f + random.nextFloat() * 380f
            val life = 0.32f + random.nextFloat() * 0.24f
            val spawnOffset = baseRadius * (0.2f + random.nextFloat() * 0.35f)

            addSpark(
                NeonSparkParticle(
                    x = x + cos(angle) * spawnOffset,
                    y = y + sin(angle) * spawnOffset,
                    vx = cos(angle) * speed + momentumBoostX * 0.45f,
                    vy = sin(angle) * speed + momentumBoostY * 0.45f,
                    lifeSec = life,
                    maxLifeSec = life,
                    thickness = 2.8f + random.nextFloat() * 2.2f,
                    tailScale = 0.044f + random.nextFloat() * 0.026f,
                    dragPer60FpsFrame = 0.905f,
                    primaryColor = accentColor,
                    highlightColor = highlightColor,
                    style = NeonSparkStyle.STREAK,
                ),
            )
        }

        // 3. Lingering glowing plasma embers drifting slightly outward
        val emberCount = 10
        for (i in 0 until emberCount) {
            val angle = random.nextFloat() * twoPi
            val speed = 110f + random.nextFloat() * 190f
            val life = 0.44f + random.nextFloat() * 0.28f
            val spawnOffset = baseRadius * (0.15f + random.nextFloat() * 0.45f)

            addSpark(
                NeonSparkParticle(
                    x = x + cos(angle) * spawnOffset,
                    y = y + sin(angle) * spawnOffset,
                    vx = cos(angle) * speed + momentumBoostX * 0.25f,
                    vy = sin(angle) * speed + momentumBoostY * 0.25f,
                    lifeSec = life,
                    maxLifeSec = life,
                    thickness = 3.8f + random.nextFloat() * 2.6f,
                    tailScale = 0f,
                    dragPer60FpsFrame = 0.935f,
                    primaryColor = accentColor,
                    highlightColor = highlightColor,
                    style = NeonSparkStyle.EMBER,
                ),
            )
        }
    }

    fun update(dtSeconds: Float) {
        if (dtSeconds <= 0f) return
        val frameScale = dtSeconds * 60f

        var sparkIdx = _sparkParticles.lastIndex
        while (sparkIdx >= 0) {
            val spark = _sparkParticles[sparkIdx]
            spark.lifeSec -= dtSeconds
            if (spark.lifeSec <= 0f) {
                _sparkParticles.removeAt(sparkIdx)
            } else {
                val drag = spark.dragPer60FpsFrame.toDouble().pow(frameScale.toDouble()).toFloat()
                spark.x += spark.vx * dtSeconds
                spark.y += spark.vy * dtSeconds
                spark.vx *= drag
                spark.vy *= drag
            }
            sparkIdx--
        }

        var ringIdx = _shockwaveRings.lastIndex
        while (ringIdx >= 0) {
            val ring = _shockwaveRings[ringIdx]
            ring.lifeSec -= dtSeconds
            if (ring.lifeSec <= 0f) {
                _shockwaveRings.removeAt(ringIdx)
            } else {
                val progress = (1f - (ring.lifeSec / ring.maxLifeSec)).coerceIn(0f, 1f)
                val inv = 1f - progress
                val easedOut = 1f - inv * inv * inv
                ring.radius = ring.startRadius + (ring.maxRadius - ring.startRadius) * easedOut
            }
            ringIdx--
        }
    }

    private fun addSpark(spark: NeonSparkParticle) {
        if (_sparkParticles.size >= MAX_SPARKS) {
            _sparkParticles.removeAt(0)
        }
        _sparkParticles.add(spark)
    }

    private fun addShockwave(ring: NeonShockwaveRing) {
        if (_shockwaveRings.size >= MAX_RINGS) {
            _shockwaveRings.removeAt(0)
        }
        _shockwaveRings.add(ring)
    }

    companion object {
        const val MAX_SPARKS = 240
        const val MAX_RINGS = 16
    }
}
