package com.antigravity.aether.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/**
 * 2D Chladni standing-wave resonant plate solver driving 1,500 acoustic sand particles into
 * geometric eigenmode nodal lines:
 *   f(x, y; n, m) = cos(n * pi * x) * cos(m * pi * y) - cos(m * pi * x) * cos(n * pi * y)
 */
class CymaticEngine(val particleCount: Int = 1500) {

    val posX = FloatArray(particleCount)
    val posY = FloatArray(particleCount)
    val energy = FloatArray(particleCount)

    var modeN: Float = 3.0f
        private set
    var modeM: Float = 5.0f
        private set
    var excited: Boolean = false

    private var rngSeed: Int = 0x13579BDF

    init {
        scatterParticles()
    }

    fun scatterParticles() {
        for (i in 0 until particleCount) {
            posX[i] = 0.04f + nextUnitFloat() * 0.92f
            posY[i] = 0.04f + nextUnitFloat() * 0.92f
            energy[i] = 0.4f
        }
    }

    fun setEigenmodes(n: Float, m: Float) {
        var safeN = n.coerceIn(1.0f, 8.5f)
        var safeM = m.coerceIn(1.0f, 8.5f)
        // Avoid degenerate n == m where f(x, y) identically vanishes
        if (abs(safeN - safeM) < 0.38f) {
            safeM = if (safeM < 7.5f) safeN + 0.65f else safeN - 0.65f
        }
        modeN = safeN
        modeM = safeM
    }

    /**
     * Evaluates Chladni standing-wave displacement at normalized plate coordinates `(x, y)` in `[0, 1]`.
     */
    fun chladniPotential(x: Float, y: Float, n: Float = modeN, m: Float = modeM): Float {
        // Center symmetry in [-1, 1] so patterns form complete symmetric mandalas
        val sx = (x * 2f - 1f)
        val sy = (y * 2f - 1f)
        val nPi = (n * PI).toFloat()
        val mPi = (m * PI).toFloat()
        return cos(nPi * sx) * cos(mPi * sy) - cos(mPi * sx) * cos(nPi * sy)
    }

    fun step(dtSeconds: Float, agitation: Float = 1.0f, tiltX: Float = 0f, tiltY: Float = 0f) {
        val dt = dtSeconds.coerceIn(0.002f, 0.04f)
        val eps = 0.006f
        val drive = (0.65f + agitation.coerceIn(0f, 1.4f) * 0.75f)
        val driftGain = 0.014f * drive * (dt * 60f)
        val jitterGain = 0.0045f * drive * (if (excited) 1.35f else 0.65f)
        val gravityDriftX = tiltX * 0.0014f
        val gravityDriftY = tiltY * 0.0014f

        for (i in 0 until particleCount) {
            var x = posX[i]
            var y = posY[i]

            val f0 = chladniPotential(x, y)
            val amp = abs(f0)
            energy[i] = amp.coerceIn(0f, 1.5f)

            // Finite-difference gradient of |f(x, y)| so grains migrate toward nodal lines |f| -> 0
            val fx = abs(chladniPotential((x + eps).coerceAtMost(0.995f), y)) - amp
            val fy = abs(chladniPotential(x, (y + eps).coerceAtMost(0.995f))) - amp
            val gradNorm = hypot(fx, fy) + 1e-4f

            // Step downhill toward nodal line + acoustic vibration proportional to local amplitude
            val stepScale = driftGain * amp.coerceAtMost(1.1f)
            x -= (fx / gradNorm) * stepScale
            y -= (fy / gradNorm) * stepScale

            val jitter = jitterGain * amp + 0.0005f
            x += (nextUnitFloat() - 0.5f) * 2f * jitter + gravityDriftX
            y += (nextUnitFloat() - 0.5f) * 2f * jitter + gravityDriftY

            // Soft reflection inside plate bezel
            if (x < 0.025f || x > 0.975f || y < 0.025f || y > 0.975f) {
                x = 0.04f + nextUnitFloat() * 0.92f
                y = 0.04f + nextUnitFloat() * 0.92f
            }

            posX[i] = x
            posY[i] = y
        }
    }

    private fun nextUnitFloat(): Float {
        var x = rngSeed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngSeed = x
        return (x and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
    }
}
