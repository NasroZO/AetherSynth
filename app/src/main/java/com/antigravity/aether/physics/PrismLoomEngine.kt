package com.antigravity.aether.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 8-string physical harmonic loom with true 2D segment-crossing glissando detection
 * and multi-mode standing-wave displacement visualization.
 */
class PrismLoomEngine(val stringCount: Int = 8) {

    data class StringState(
        val index: Int,
        val normY: Float,
        var energy: Float = 0f,
        var phase: Float = 0f,
        var pickX: Float = 0.5f,
        var mode1Amp: Float = 0f,
        var mode2Amp: Float = 0f,
        var mode3Amp: Float = 0f
    )

    data class PluckEvent(
        val stringIndex: Int,
        val degree: Int,
        val pickX: Float,
        val velocity: Float
    )

    val strings = Array(stringCount) { idx ->
        val y = 0.11f + (idx.toFloat() / (stringCount - 1).toFloat()) * 0.78f
        StringState(index = idx, normY = y)
    }

    /**
     * Top strings play shimmering upper voicings; bottom strings play rich bass anchors.
     */
    fun scaleDegreeForString(index: Int): Int {
        return (stringCount - 1 - index).coerceAtLeast(0)
    }

    /**
     * Tests a pointer swipe segment `(x0, y0) -> (x1, y1)` in normalized `[0, 1]` coordinates
     * against all 8 strings and plucks every string crossed during the frame.
     */
    fun swipeSegment(x0: Float, y0: Float, x1: Float, y1: Float): List<PluckEvent> {
        val dy = y1 - y0
        if (abs(dy) < 1e-5f) return emptyList()

        val minY = minOf(y0, y1)
        val maxY = maxOf(y0, y1)
        val dist = hypot(x1 - x0, dy)
        val estVelocity = (0.38f + dist * 4.2f).coerceIn(0.32f, 1.0f)
        val events = mutableListOf<PluckEvent>()

        for (s in strings) {
            if (s.normY in minY..maxY) {
                val t = ((s.normY - y0) / dy).coerceIn(0f, 1f)
                val ix = (x0 + (x1 - x0) * t).coerceIn(0.08f, 0.92f)
                events.add(pluckString(s.index, ix, estVelocity))
            }
        }
        return events
    }

    fun pluckNearest(normX: Float, normY: Float, velocity: Float = 0.76f): PluckEvent? {
        var best: StringState? = null
        var bestDist = 0.085f
        for (s in strings) {
            val d = abs(normY - s.normY)
            if (d < bestDist) {
                bestDist = d
                best = s
            }
        }
        return best?.let { pluckString(it.index, normX.coerceIn(0.1f, 0.9f), velocity) }
    }

    fun pluckString(stringIndex: Int, pickX: Float, velocity: Float): PluckEvent {
        val s = strings[stringIndex.coerceIn(0, stringCount - 1)]
        val safePick = pickX.coerceIn(0.08f, 0.92f)
        val safeVel = velocity.coerceIn(0.2f, 1.0f)

        s.pickX = safePick
        s.energy = 1.0f
        s.phase = 0f
        // Fourier modal weights for plucked string at coordinate pickX
        s.mode1Amp = sin((PI * safePick).toFloat()) * safeVel
        s.mode2Amp = sin((2.0 * PI * safePick).toFloat()) * safeVel * 0.45f
        s.mode3Amp = sin((3.0 * PI * safePick).toFloat()) * safeVel * 0.24f

        return PluckEvent(
            stringIndex = s.index,
            degree = scaleDegreeForString(s.index),
            pickX = safePick,
            velocity = safeVel
        )
    }

    /**
     * Evaluates instantaneous transverse displacement (normalized) at position `u in [0, 1]` along string [index].
     */
    fun displacementAt(index: Int, u: Float): Float {
        val s = strings[index]
        if (s.energy < 0.004f) return 0f
        val p = s.phase
        val m1 = s.mode1Amp * sin((PI * u).toFloat()) * sin(p)
        val m2 = s.mode2Amp * sin((2.0 * PI * u).toFloat()) * sin(p * 2.02f)
        val m3 = s.mode3Amp * sin((3.0 * PI * u).toFloat()) * sin(p * 3.05f)
        return (m1 + m2 + m3) * s.energy * 0.042f
    }

    fun step(dtSeconds: Float, resonanceMacro: Float) {
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        val decayRate = 2.4f - resonanceMacro.coerceIn(0f, 1f) * 1.45f
        for (s in strings) {
            if (s.energy > 0.001f) {
                val freqVisual = 26f + (stringCount - s.index) * 5.5f
                s.phase += dt * freqVisual
                s.energy = (s.energy - dt * decayRate * s.energy).coerceAtLeast(0f)
            }
        }
    }
}
