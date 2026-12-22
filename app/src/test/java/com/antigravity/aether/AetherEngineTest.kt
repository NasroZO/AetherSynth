package com.antigravity.aether

import com.antigravity.aether.audio.AetherDspCore
import com.antigravity.aether.audio.MusicalScale
import com.antigravity.aether.physics.CymaticEngine
import com.antigravity.aether.physics.OrbitalEngine
import com.antigravity.aether.physics.PrismLoomEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class AetherEngineTest {

    @Test
    fun musicalScale_tuningAndModalIntervalsAreAccurate() {
        assertEquals(440.0f, MusicalScale.midiToHz(69), 0.02f)
        assertEquals("A4", MusicalScale.midiToNoteName(69))

        val dorian = MusicalScale.DORIAN_D
        assertEquals("D4", dorian.noteLabelForDegree(0))
        assertEquals("F4", dorian.noteLabelForDegree(2))
        assertEquals("A4", dorian.noteLabelForDegree(4))
        assertEquals(440.0f, dorian.frequencyForDegree(4), 0.05f)
    }

    @Test
    fun dspCore_karplusStrongAndFmRenderCleanStereoAudio() {
        val dsp = AetherDspCore(sampleRate = 44100)
        dsp.triggerNote(
            freqHz = 349.23f,
            velocity = 0.85f,
            pan = -0.4f,
            timbre = AetherDspCore.VoiceTimbre.FM_CELESTIAL,
            noteLabel = "F4"
        )
        dsp.triggerNote(
            freqHz = 220.0f,
            velocity = 0.9f,
            pan = 0.4f,
            timbre = AetherDspCore.VoiceTimbre.KARPLUS_STRING,
            pickPosition = 0.35f,
            noteLabel = "A3"
        )

        assertEquals(2, dsp.activeVoiceCount())

        val frames = 1024
        val pcm = ShortArray(frames * 2)
        dsp.renderStereoPcm16(pcm, frames)

        var maxAbs = 0
        for (sample in pcm) {
            val a = abs(sample.toInt())
            if (a > maxAbs) maxAbs = a
        }

        assertTrue("Expected audible non-zero PCM output", maxAbs > 1500)
        assertTrue("RMS telemetry should be positive", dsp.rmsLevel > 0.01f)

        val scope = FloatArray(AetherDspCore.SCOPE_SAMPLES)
        dsp.copyScopeSnapshot(scope)
        assertTrue("Oscilloscope buffer should capture live waveform", scope.any { abs(it) > 0.01f })

        dsp.muted = true
        dsp.renderStereoPcm16(pcm, 256)
        assertTrue("Muted render should zero output", pcm.take(512).all { it.toInt() == 0 })
    }

    @Test
    fun orbitalEngine_detectsMeridianCrossingAndSpawnsShockwave() {
        val engine = OrbitalEngine()
        val justBeforeMeridian = (1.5 * PI - 0.04).toFloat()
        engine.addSatellite(ringIndex = 0, angleRad = justBeforeMeridian)

        val strikes = engine.step(dtSeconds = 0.03f, fluxMacro = 0.7f, tiltX = 0.1f, tiltY = -0.1f)
        assertEquals("Satellite should cross 12-o'clock meridian once", 1, strikes.size)
        assertEquals(0, strikes.first().ringIndex)
        assertTrue("Ring glow should ignite on meridian strike", engine.ringGlow[0] > 0.9f)
        assertEquals(1, engine.shockwaves.size)
    }

    @Test
    fun cymaticEngine_particlesConvergeTowardChladniNodalLines() {
        val cym = CymaticEngine(particleCount = 600)
        cym.setEigenmodes(4.0f, 7.0f)

        fun meanPotential(): Float {
            var sum = 0f
            for (i in 0 until cym.particleCount) {
                sum += abs(cym.chladniPotential(cym.posX[i], cym.posY[i]))
            }
            return sum / cym.particleCount
        }

        val initialMean = meanPotential()
        repeat(40) {
            cym.step(dtSeconds = 0.016f, agitation = 0.75f)
        }
        val settledMean = meanPotential()

        assertTrue(
            "Grains must migrate toward Chladni nodal lines (initial=$initialMean, settled=$settledMean)",
            settledMean < initialMean * 0.65f
        )
    }

    @Test
    fun prismLoomEngine_diagonalGlissandoPlucksEveryCrossedString() {
        val loom = PrismLoomEngine(stringCount = 8)
        val events = loom.swipeSegment(x0 = 0.18f, y0 = 0.04f, x1 = 0.82f, y1 = 0.96f)

        assertEquals("Full vertical sweep should pluck all 8 strings", 8, events.size)
        loom.step(dtSeconds = 0.016f, resonanceMacro = 0.75f)
        val disp = abs(loom.displacementAt(3, 0.5f))
        assertTrue("Plucked waveguide string should physically oscillate", disp > 0.0005f)
    }
}
