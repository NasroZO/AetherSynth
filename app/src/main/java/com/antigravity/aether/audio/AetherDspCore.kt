package com.antigravity.aether.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Zero-allocation real-time polyphonic synthesizer core running at 44.1 kHz stereo.
 *
 * Combines:
 * 1. Physical-modeling Karplus-Strong plucked waveguide strings with pick-position comb filtering.
 * 2. 2-Operator FM celestial chimes with decaying modulation index and warm sub-octave sine.
 * 3. Continuous 3-partial Cymatic modal resonator pad with per-sample slew smoothing.
 * 4. Dotted-eighth stereo ping-pong shimmer delay + soft-clip mastering limiter.
 */
class AetherDspCore(val sampleRate: Int = 44100) {

    enum class VoiceTimbre {
        FM_CELESTIAL,
        KARPLUS_STRING
    }

    private class SynthVoice {
        var active: Boolean = false
        var timbre: VoiceTimbre = VoiceTimbre.FM_CELESTIAL
        var freqHz: Float = 220f
        var pan: Float = 0f
        var velocity: Float = 0.7f
        var ageSamples: Int = 0

        // FM Bell state
        var carrierPhase: Double = 0.0
        var modPhase: Double = 0.0
        var subPhase: Double = 0.0
        var envAmp: Float = 0f
        var envDecayMul: Float = 0.99985f
        var modIndex: Float = 2.2f
        var modDecayMul: Float = 0.9995f
        var modRatio: Float = 2.0f

        // Karplus-Strong waveguide delay buffer
        val delayLine = FloatArray(2048)
        var delayLength: Int = 200
        var writeIdx: Int = 0
        var lpPrev: Float = 0f
        var feedback: Float = 0.995f
        var brightnessDamp: Float = 0.35f
    }

    private val voices = Array(MAX_VOICES) { SynthVoice() }
    private val voiceLock = Any()
    private var rngSeed: Int = 0x5A17E31

    // Macro parameters (thread-safe volatile reads on audio thread)
    @Volatile var masterGain: Float = 0.78f
    @Volatile var spaceMix: Float = 0.38f
    @Volatile var resonanceMacro: Float = 0.62f
    @Volatile var muted: Boolean = false

    // Continuous Cymatic Modal Drone parameters
    @Volatile private var targetDroneAmp: Float = 0f
    @Volatile private var targetDroneFreq: Float = 146.83f
    @Volatile private var targetRatioA: Float = 1.5f
    @Volatile private var targetRatioB: Float = 2.0f
    @Volatile private var targetDronePan: Float = 0f

    private var smoothDroneAmp: Float = 0f
    private var smoothDroneFreq: Float = 146.83f
    private var smoothRatioA: Float = 1.5f
    private var smoothRatioB: Float = 2.0f
    private var smoothDronePan: Float = 0f
    private var dronePhase0: Double = 0.0
    private var dronePhaseA: Double = 0.0
    private var dronePhaseB: Double = 0.0

    // Stereo ping-pong delay buffers (~330ms Left, ~495ms Right)
    private val delayLeft = FloatArray((sampleRate * 0.33f).toInt().coerceAtLeast(1024))
    private val delayRight = FloatArray((sampleRate * 0.495f).toInt().coerceAtLeast(1024))
    private var delayIdxL = 0
    private var delayIdxR = 0
    private var delayLpL = 0f
    private var delayLpR = 0f

    // Telemetry for 60fps UI OLED Oscilloscope & status
    private val scopeRing = FloatArray(SCOPE_SAMPLES)
    private var scopeWriteIdx = 0
    @Volatile var rmsLevel: Float = 0f
        private set
    @Volatile var lastTriggeredHz: Float = 0f
        private set
    @Volatile var lastNoteLabel: String = "—"
        private set

    private fun nextWhiteNoise(): Float {
        // Fast xorshift32 PRNG
        var x = rngSeed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngSeed = x
        return ((x and 0x7FFFFFFF).toFloat() / 0x3FFFFFFF.toFloat()) - 1f
    }

    fun triggerNote(
        freqHz: Float,
        velocity: Float = 0.75f,
        pan: Float = 0f,
        timbre: VoiceTimbre = VoiceTimbre.FM_CELESTIAL,
        pickPosition: Float = 0.35f,
        noteLabel: String = ""
    ) {
        val safeFreq = freqHz.coerceIn(45f, 3600f)
        val safeVel = velocity.coerceIn(0.05f, 1.0f)
        val safePan = pan.coerceIn(-0.9f, 0.9f)

        lastTriggeredHz = safeFreq
        if (noteLabel.isNotEmpty()) {
            lastNoteLabel = noteLabel
        }

        synchronized(voiceLock) {
            val slot = selectVoiceSlot()
            slot.timbre = timbre
            slot.freqHz = safeFreq
            slot.pan = safePan
            slot.velocity = safeVel
            slot.ageSamples = 0

            when (timbre) {
                VoiceTimbre.FM_CELESTIAL -> {
                    slot.carrierPhase = 0.0
                    slot.modPhase = 0.0
                    slot.subPhase = 0.0
                    slot.envAmp = safeVel * 0.55f
                    val decaySeconds = 0.85f + resonanceMacro * 2.1f
                    slot.envDecayMul = expDecayPerSample(decaySeconds)
                    slot.modIndex = 1.1f + safeVel * 2.4f + resonanceMacro * 1.1f
                    slot.modDecayMul = expDecayPerSample(0.22f + resonanceMacro * 0.45f)
                    slot.modRatio = if (safeFreq > 520f) 2.0f else 3.0f
                }

                VoiceTimbre.KARPLUS_STRING -> {
                    val len = (sampleRate / safeFreq).toInt().coerceIn(14, slot.delayLine.size - 2)
                    slot.delayLength = len
                    slot.writeIdx = 0
                    slot.lpPrev = 0f
                    slot.feedback = (0.986f + resonanceMacro * 0.0125f).coerceAtMost(0.9992f)
                    slot.brightnessDamp = (0.52f - safeVel * 0.28f).coerceIn(0.14f, 0.68f)

                    // Excite waveguide with pick-position comb-filtered warm burst
                    val combOffset = (len * pickPosition.coerceIn(0.1f, 0.9f)).toInt().coerceAtLeast(1)
                    var smoothNoise = 0f
                    val raw = FloatArray(len)
                    for (i in 0 until len) {
                        smoothNoise = 0.55f * smoothNoise + 0.45f * nextWhiteNoise()
                        raw[i] = smoothNoise
                    }
                    for (i in 0 until len) {
                        val combIdx = (i - combOffset + len) % len
                        slot.delayLine[i] = (raw[i] - raw[combIdx]) * safeVel * 0.65f
                    }
                    slot.envAmp = safeVel
                }
            }
            slot.active = true
        }
    }

    fun updateCymaticDrone(
        active: Boolean,
        baseFreqHz: Float,
        modeN: Float,
        modeM: Float,
        pan: Float = 0f,
        intensity: Float = 0.6f
    ) {
        if (!active) {
            targetDroneAmp = 0f
            return
        }
        targetDroneFreq = baseFreqHz.coerceIn(65f, 880f)
        val n = modeN.coerceIn(1f, 9f)
        val m = modeM.coerceIn(1f, 9f)
        targetRatioA = 1.0f + (n / (m + 2f)).coerceIn(0.2f, 2.5f)
        targetRatioB = 1.5f + ((n + m) * 0.125f).coerceIn(0.25f, 2.5f)
        targetDronePan = pan.coerceIn(-0.85f, 0.85f)
        targetDroneAmp = (intensity.coerceIn(0.05f, 1.0f)) * 0.24f
        lastTriggeredHz = targetDroneFreq
    }

    fun activeVoiceCount(): Int {
        var count = 0
        synchronized(voiceLock) {
            for (v in voices) {
                if (v.active) count++
            }
        }
        if (smoothDroneAmp > 0.005f) count++
        return count
    }

    fun copyScopeSnapshot(dest: FloatArray) {
        val n = min(dest.size, SCOPE_SAMPLES)
        val start = scopeWriteIdx
        for (i in 0 until n) {
            dest[i] = scopeRing[(start + i) % SCOPE_SAMPLES]
        }
    }

    /**
     * Renders [frameCount] stereo 16-bit PCM frames into [interleavedPcm] (length >= frameCount * 2).
     */
    fun renderStereoPcm16(interleavedPcm: ShortArray, frameCount: Int) {
        if (muted) {
            for (i in 0 until frameCount * 2) {
                interleavedPcm[i] = 0
            }
            rmsLevel = 0f
            return
        }

        val twoPiOverFs = (2.0 * PI) / sampleRate.toDouble()
        val wetSpace = spaceMix.coerceIn(0f, 0.85f)
        val delayFb = (0.28f + wetSpace * 0.44f).coerceAtMost(0.76f)
        val master = masterGain.coerceIn(0f, 1.2f)
        var energyAcc = 0f

        synchronized(voiceLock) {
            for (frame in 0 until frameCount) {
                var dryL = 0f
                var dryR = 0f

                // 1. Render active polyphonic voices
                for (i in 0 until MAX_VOICES) {
                    val v = voices[i]
                    if (!v.active) continue
                    v.ageSamples++

                    var sample = 0f
                    when (v.timbre) {
                        VoiceTimbre.FM_CELESTIAL -> {
                            val mod = sin(v.modPhase).toFloat() * v.modIndex
                            val carrier = sin(v.carrierPhase + mod).toFloat()
                            val sub = sin(v.subPhase).toFloat() * 0.28f

                            // Soft 3ms linear attack to eliminate click
                            val attack = min(1f, v.ageSamples / (sampleRate * 0.003f))
                            sample = (carrier + sub) * v.envAmp * attack

                            val phaseInc = v.freqHz * twoPiOverFs
                            v.carrierPhase += phaseInc
                            v.modPhase += phaseInc * v.modRatio
                            v.subPhase += phaseInc * 0.5
                            if (v.carrierPhase > TWO_PI) v.carrierPhase -= TWO_PI
                            if (v.modPhase > TWO_PI) v.modPhase -= TWO_PI
                            if (v.subPhase > TWO_PI) v.subPhase -= TWO_PI

                            v.envAmp *= v.envDecayMul
                            v.modIndex *= v.modDecayMul
                            if (v.envAmp < 0.00045f) {
                                v.active = false
                            }
                        }

                        VoiceTimbre.KARPLUS_STRING -> {
                            val idx = v.writeIdx
                            val current = v.delayLine[idx]
                            val nextIdx = if (idx + 1 >= v.delayLength) 0 else idx + 1
                            val next = v.delayLine[nextIdx]

                            // Tunable two-point averaging + brightness damping waveguide filter
                            val avg = 0.5f * (current + next)
                            val filtered = (1f - v.brightnessDamp) * avg + v.brightnessDamp * v.lpPrev
                            v.lpPrev = filtered
                            v.delayLine[idx] = filtered * v.feedback
                            v.writeIdx = nextIdx

                            sample = current * 0.85f
                            if (v.ageSamples > sampleRate * 4 || (v.ageSamples % 256 == 0 && abs(filtered) < 0.00015f)) {
                                v.active = false
                            }
                        }
                    }

                    // Equal-power-inspired fast stereo pan
                    val panNorm = (v.pan + 1f) * 0.5f
                    dryL += sample * (1f - 0.65f * panNorm)
                    dryR += sample * (0.35f + 0.65f * panNorm)
                }

                // 2. Render continuous Cymatic Modal Resonator Drone
                smoothDroneAmp += (targetDroneAmp - smoothDroneAmp) * 0.0018f
                if (smoothDroneAmp > 0.0002f) {
                    smoothDroneFreq += (targetDroneFreq - smoothDroneFreq) * 0.0025f
                    smoothRatioA += (targetRatioA - smoothRatioA) * 0.002f
                    smoothRatioB += (targetRatioB - smoothRatioB) * 0.002f
                    smoothDronePan += (targetDronePan - smoothDronePan) * 0.003f

                    val p0 = sin(dronePhase0).toFloat()
                    val pA = sin(dronePhaseA).toFloat() * 0.42f
                    val pB = sin(dronePhaseB).toFloat() * (0.24f + 0.14f * resonanceMacro)
                    val droneSample = (p0 + pA + pB) * smoothDroneAmp

                    dronePhase0 += smoothDroneFreq * twoPiOverFs
                    dronePhaseA += (smoothDroneFreq * smoothRatioA) * twoPiOverFs
                    dronePhaseB += (smoothDroneFreq * smoothRatioB) * twoPiOverFs
                    if (dronePhase0 > TWO_PI) dronePhase0 -= TWO_PI
                    if (dronePhaseA > TWO_PI) dronePhaseA -= TWO_PI
                    if (dronePhaseB > TWO_PI) dronePhaseB -= TWO_PI

                    val panNorm = (smoothDronePan + 1f) * 0.5f
                    dryL += droneSample * (1f - 0.5f * panNorm)
                    dryR += droneSample * (0.5f + 0.5f * panNorm)
                }

                // 3. Stereo Dotted-Eighth Ping-Pong Shimmer Delay
                val tapL = delayLeft[delayIdxL]
                val tapR = delayRight[delayIdxR]

                delayLpL = 0.68f * tapL + 0.32f * delayLpL
                delayLpR = 0.68f * tapR + 0.32f * delayLpR

                delayLeft[delayIdxL] = (dryL + delayLpR * delayFb).coerceIn(-2f, 2f)
                delayRight[delayIdxR] = (dryR + delayLpL * delayFb).coerceIn(-2f, 2f)

                delayIdxL++
                if (delayIdxL >= delayLeft.size) delayIdxL = 0
                delayIdxR++
                if (delayIdxR >= delayRight.size) delayIdxR = 0

                // 4. Soft-clip mastering limiter
                val outL = tanh(((dryL + delayLpL * wetSpace) * master).toDouble()).toFloat()
                val outR = tanh(((dryR + delayLpR * wetSpace) * master).toDouble()).toFloat()

                val mono = 0.5f * (outL + outR)
                energyAcc += mono * mono

                if ((frame and 1) == 0) {
                    scopeRing[scopeWriteIdx] = mono
                    scopeWriteIdx = (scopeWriteIdx + 1) % SCOPE_SAMPLES
                }

                val outIdx = frame * 2
                interleavedPcm[outIdx] = (outL * 32760f).toInt().coerceIn(-32767, 32767).toShort()
                interleavedPcm[outIdx + 1] = (outR * 32760f).toInt().coerceIn(-32767, 32767).toShort()
            }
        }

        rmsLevel = sqrt(max(0f, energyAcc / max(1, frameCount)))
    }

    private fun selectVoiceSlot(): SynthVoice {
        for (v in voices) {
            if (!v.active) return v
        }
        // Steal oldest / quietest voice
        var candidate = voices[0]
        for (i in 1 until voices.size) {
            if (voices[i].ageSamples > candidate.ageSamples) {
                candidate = voices[i]
            }
        }
        return candidate
    }

    private fun expDecayPerSample(secondsToMinus60dB: Float): Float {
        val totalSamples = max(64f, secondsToMinus60dB * sampleRate)
        return Math.pow(0.001, 1.0 / totalSamples.toDouble()).toFloat()
    }

    companion object {
        const val MAX_VOICES = 16
        const val SCOPE_SAMPLES = 192
        private const val TWO_PI = 2.0 * PI
    }
}
