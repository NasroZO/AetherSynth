package com.antigravity.aether.physics

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Keplerian polyrhythmic orbital sequencer with accelerometer gravity-tilt perturbation.
 */
class OrbitalEngine {

    data class Satellite(
        val id: Int,
        val ringIndex: Int,      // 0..RING_COUNT-1 (innermost = highest pitch, fastest period)
        var angleRad: Float,     // [0, 2*PI)
        val eccentricity: Float = 0.0f,
        val colorSlot: Int = ringIndex
    )

    data class Shockwave(
        val normX: Float,
        val normY: Float,
        val ringIndex: Int,
        var progress: Float = 0f // 0..1
    )

    data class StrikeEvent(
        val ringIndex: Int,
        val degree: Int,
        val pan: Float,
        val velocity: Float,
        val normX: Float,
        val normY: Float
    )

    val satellites = mutableListOf<Satellite>()
    val shockwaves = mutableListOf<Shockwave>()
    val ringGlow = FloatArray(RING_COUNT)
    private var nextId = 1

    fun ringRadiusNorm(ringIndex: Int): Float {
        return 0.22f + (ringIndex.toFloat() / (RING_COUNT - 1).toFloat()) * 0.66f
    }

    /**
     * Inner rings map to higher harmonic scale degrees; outer rings map to deep bass degrees.
     */
    fun scaleDegreeForRing(ringIndex: Int): Int {
        // Ring 0 (inner) -> degree 7, Ring 5 (outer) -> degree 0
        val mapping = intArrayOf(9, 7, 5, 4, 2, 0)
        return mapping[ringIndex.coerceIn(0, RING_COUNT - 1)]
    }

    fun clear() {
        satellites.clear()
        shockwaves.clear()
        for (i in ringGlow.indices) ringGlow[i] = 0f
    }

    fun addSatellite(ringIndex: Int, angleRad: Float, eccentricity: Float = 0.04f): Satellite {
        if (satellites.size >= MAX_SATELLITES) {
            satellites.removeAt(0)
        }
        val wrapped = wrapTwoPi(angleRad)
        val sat = Satellite(
            id = nextId++,
            ringIndex = ringIndex.coerceIn(0, RING_COUNT - 1),
            angleRad = wrapped,
            eccentricity = eccentricity.coerceIn(0f, 0.28f),
            colorSlot = ringIndex % RING_COUNT
        )
        satellites.add(sat)
        return sat
    }

    /**
     * Handles tap at normalized coordinates `(nx, ny)` in `[-1, 1] x [-1, 1]` around center.
     * Removes an existing satellite if tapped close to it; otherwise spawns a satellite on the nearest ring.
     * Returns a [StrikeEvent] if a new satellite was spawned (for immediate auditory feedback).
     */
    fun tapAtNormalized(nx: Float, ny: Float, tiltX: Float = 0f, tiltY: Float = 0f): StrikeEvent? {
        // Check if user tapped an existing satellite to toggle it off
        var nearestIdx = -1
        var nearestDist = 0.13f
        for (i in satellites.indices) {
            val pos = satellitePosition(satellites[i], tiltX, tiltY)
            val d = hypot(nx - pos.first, ny - pos.second)
            if (d < nearestDist) {
                nearestDist = d
                nearestIdx = i
            }
        }
        if (nearestIdx >= 0 && satellites.size > 1) {
            satellites.removeAt(nearestIdx)
            return null
        }

        val r = hypot(nx, ny).coerceIn(0.14f, 0.96f)
        var bestRing = 0
        var bestDiff = Float.MAX_VALUE
        for (ring in 0 until RING_COUNT) {
            val diff = kotlin.math.abs(r - ringRadiusNorm(ring))
            if (diff < bestDiff) {
                bestDiff = diff
                bestRing = ring
            }
        }
        val angle = wrapTwoPi(atan2(ny, nx))
        val sat = addSatellite(bestRing, angle)
        val pos = satellitePosition(sat, tiltX, tiltY)
        ringGlow[bestRing] = 1f
        shockwaves.add(Shockwave(pos.first, pos.second, bestRing, 0f))
        return StrikeEvent(
            ringIndex = bestRing,
            degree = scaleDegreeForRing(bestRing),
            pan = pos.first.coerceIn(-0.85f, 0.85f),
            velocity = 0.78f,
            normX = pos.first,
            normY = pos.second
        )
    }

    fun satellitePosition(sat: Satellite, tiltX: Float, tiltY: Float): Pair<Float, Float> {
        val baseR = ringRadiusNorm(sat.ringIndex)
        val eccMod = 1f + sat.eccentricity * cos(sat.angleRad)
        val rx = baseR * eccMod
        val ry = baseR * (1f - sat.eccentricity * 0.5f * sin(sat.angleRad))
        // Accelerometer tilt shifts focal gravity center subtly
        val gx = tiltX.coerceIn(-1f, 1f) * 0.12f * (baseR / 0.88f)
        val gy = tiltY.coerceIn(-1f, 1f) * 0.12f * (baseR / 0.88f)
        return Pair(gx + cos(sat.angleRad) * rx, gy + sin(sat.angleRad) * ry)
    }

    /**
     * Advances orbital physics by [dtSeconds] and returns any meridian strike events triggered this frame.
     */
    fun step(
        dtSeconds: Float,
        fluxMacro: Float,
        tiltX: Float,
        tiltY: Float
    ): List<StrikeEvent> {
        val dt = dtSeconds.coerceIn(0.0005f, 0.05f)
        val speedScale = 0.45f + fluxMacro.coerceIn(0.05f, 1f) * 1.95f
        val strikes = mutableListOf<StrikeEvent>()

        for (i in ringGlow.indices) {
            ringGlow[i] = (ringGlow[i] - dt * 2.6f).coerceAtLeast(0f)
        }

        val waveIter = shockwaves.iterator()
        while (waveIter.hasNext()) {
            val w = waveIter.next()
            w.progress += dt * 1.65f
            if (w.progress >= 1f) {
                waveIter.remove()
            }
        }

        // Meridian strike axis is top 12-o'clock: 3*PI/2 in [0, 2*PI) screen coordinates (y points down)
        val meridian = (1.5 * PI).toFloat()

        for (sat in satellites) {
            val r = ringRadiusNorm(sat.ringIndex)
            // Keplerian angular velocity: inner rings complete faster harmonic cycles
            val keplerOmega = (0.82f / r.toDouble().pow(1.12).toFloat()) * speedScale
            // Gravity tilt adds subtle orbital swing acceleration
            val tiltBoost = 1f + 0.24f * (tiltX * cos(sat.angleRad) + tiltY * sin(sat.angleRad))
            val prev = sat.angleRad
            val delta = (keplerOmega * tiltBoost.coerceIn(0.55f, 1.55f)) * dt
            val next = wrapTwoPi(prev + delta)
            sat.angleRad = next

            if (crossedAngleForward(prev, next, delta, meridian)) {
                val pos = satellitePosition(sat, tiltX, tiltY)
                val vel = (0.62f + 0.26f * (1f - sat.ringIndex / 6f) + 0.12f * kotlin.math.abs(tiltY))
                    .coerceIn(0.35f, 0.98f)
                ringGlow[sat.ringIndex] = 1f
                if (shockwaves.size < 20) {
                    shockwaves.add(Shockwave(pos.first, pos.second, sat.ringIndex, 0f))
                }
                strikes.add(
                    StrikeEvent(
                        ringIndex = sat.ringIndex,
                        degree = scaleDegreeForRing(sat.ringIndex),
                        pan = (pos.first + tiltX * 0.35f).coerceIn(-0.85f, 0.85f),
                        velocity = vel,
                        normX = pos.first,
                        normY = pos.second
                    )
                )
            }
        }

        return strikes
    }

    companion object {
        const val RING_COUNT = 6
        const val MAX_SATELLITES = 24
        private const val TWO_PI_F = (2.0 * PI).toFloat()

        fun wrapTwoPi(angle: Float): Float {
            var a = angle % TWO_PI_F
            if (a < 0f) a += TWO_PI_F
            return a
        }

        fun crossedAngleForward(prev: Float, next: Float, delta: Float, target: Float): Boolean {
            if (delta <= 0f) return false
            return if (prev <= next) {
                target > prev && target <= next
            } else {
                // Wrapped across 2*PI -> 0
                target > prev || target <= next
            }
        }
    }
}
