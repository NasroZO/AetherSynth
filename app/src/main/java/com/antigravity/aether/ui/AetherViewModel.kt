package com.antigravity.aether.ui

import androidx.lifecycle.ViewModel
import com.antigravity.aether.audio.AetherDspCore
import com.antigravity.aether.audio.AudioTrackEngine
import com.antigravity.aether.audio.MusicalScale
import com.antigravity.aether.model.ScenePreset
import com.antigravity.aether.model.StudioMode
import com.antigravity.aether.physics.CymaticEngine
import com.antigravity.aether.physics.OrbitalEngine
import com.antigravity.aether.physics.PrismLoomEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

data class AetherUiState(
    val mode: StudioMode = StudioMode.ORBIT,
    val scale: MusicalScale = MusicalScale.LYDIAN_F,
    val flux: Float = 0.42f,
    val space: Float = 0.48f,
    val resonance: Float = 0.68f,
    val muted: Boolean = false,
    val orbitOverdub: Boolean = true,
    val activePresetId: String = "kepler",
    val chladniN: Float = 4.0f,
    val chladniM: Float = 7.0f,
    val lastNote: String = "F4",
    val lastHz: Int = 349,
    val activeVoices: Int = 0
)

class AetherViewModel : ViewModel() {

    val dsp = AetherDspCore()
    private val audioEngine = AudioTrackEngine(dsp)

    val orbitalEngine = OrbitalEngine()
    val cymaticEngine = CymaticEngine(particleCount = 1500)
    val loomEngine = PrismLoomEngine(stringCount = 8)

    private val _uiState = MutableStateFlow(AetherUiState())
    val uiState: StateFlow<AetherUiState> = _uiState.asStateFlow()

    val scopeSnapshot = FloatArray(AetherDspCore.SCOPE_SAMPLES)
    private var telemetryCounter = 0

    init {
        applyPreset(ScenePreset.FACTORY_PRESETS.first())
    }

    fun startAudio() {
        audioEngine.start()
    }

    fun stopAudio() {
        dsp.updateCymaticDrone(false, 110f, 3f, 5f)
        audioEngine.stop()
    }

    override fun onCleared() {
        stopAudio()
        super.onCleared()
    }

    fun selectMode(mode: StudioMode) {
        if (mode != StudioMode.CYMATICS) {
            cymaticEngine.excited = false
            dsp.updateCymaticDrone(false, 110f, 3f, 5f)
        }
        _uiState.update { it.copy(mode = mode) }
    }

    fun selectScale(scale: MusicalScale) {
        _uiState.update { it.copy(scale = scale, activePresetId = "") }
    }

    fun setFlux(value: Float) {
        val v = value.coerceIn(0.05f, 1f)
        _uiState.update { it.copy(flux = v) }
    }

    fun setSpace(value: Float) {
        val v = value.coerceIn(0f, 0.85f)
        dsp.spaceMix = v
        _uiState.update { it.copy(space = v) }
    }

    fun setResonance(value: Float) {
        val v = value.coerceIn(0.05f, 1f)
        dsp.resonanceMacro = v
        _uiState.update { it.copy(resonance = v) }
    }

    fun toggleMute() {
        val next = !_uiState.value.muted
        dsp.muted = next
        _uiState.update { it.copy(muted = next) }
    }

    fun toggleOrbitOverdub() {
        _uiState.update { it.copy(orbitOverdub = !it.orbitOverdub) }
    }

    fun applyPreset(preset: ScenePreset) {
        dsp.spaceMix = preset.space
        dsp.resonanceMacro = preset.resonance
        dsp.updateCymaticDrone(false, 110f, preset.chladniN, preset.chladniM)

        orbitalEngine.clear()
        for (seed in preset.satellites) {
            val rad = (seed.angleDeg * PI / 180.0).toFloat()
            orbitalEngine.addSatellite(seed.ringIndex, rad, seed.eccentricity)
        }

        cymaticEngine.setEigenmodes(preset.chladniN, preset.chladniM)
        cymaticEngine.excited = false

        _uiState.update {
            it.copy(
                mode = preset.mode,
                scale = preset.scale,
                flux = preset.flux,
                space = preset.space,
                resonance = preset.resonance,
                activePresetId = preset.id,
                chladniN = cymaticEngine.modeN,
                chladniM = cymaticEngine.modeM
            )
        }
    }

    fun clearOrReseedCurrentStudio() {
        val state = _uiState.value
        when (state.mode) {
            StudioMode.ORBIT -> {
                if (orbitalEngine.satellites.isNotEmpty()) {
                    orbitalEngine.clear()
                } else {
                    applyPreset(ScenePreset.FACTORY_PRESETS.first())
                }
            }
            StudioMode.CYMATICS -> {
                cymaticEngine.scatterParticles()
            }
            StudioMode.LOOM -> {
                // Strum an arpeggiated chord cascade across all 8 strings
                for (i in 0 until loomEngine.stringCount) {
                    val ev = loomEngine.pluckString(
                        stringIndex = loomEngine.stringCount - 1 - i,
                        pickX = 0.25f + i * 0.07f,
                        velocity = 0.68f
                    )
                    triggerLoomEvent(ev)
                }
            }
        }
    }

    fun onOrbitTap(normCenterX: Float, normCenterY: Float, tiltX: Float, tiltY: Float): Boolean {
        val strike = orbitalEngine.tapAtNormalized(normCenterX, normCenterY, tiltX, tiltY)
        if (strike != null) {
            triggerOrbitalStrike(strike)
            return true
        }
        return false
    }

    fun onCymaticTouch(normX: Float, normY: Float, active: Boolean) {
        cymaticEngine.excited = active
        if (!active) {
            dsp.updateCymaticDrone(false, 110f, cymaticEngine.modeN, cymaticEngine.modeM)
            return
        }
        val n = 1.0f + normX.coerceIn(0f, 1f) * 7.2f
        val m = 1.2f + (1f - normY.coerceIn(0f, 1f)) * 7.2f
        setCymaticModes(n, m, pan = (normX * 2f - 1f) * 0.65f, engageDrone = true)
    }

    fun setCymaticModes(n: Float, m: Float, pan: Float = 0f, engageDrone: Boolean = false) {
        cymaticEngine.setEigenmodes(n, m)
        val scale = _uiState.value.scale
        val degree = ((cymaticEngine.modeN.toInt() + cymaticEngine.modeM.toInt()) % 8)
        val baseFreq = scale.frequencyForDegree(degree, octaveShift = -1)
        val label = scale.noteLabelForDegree(degree, octaveShift = -1)

        if (engageDrone) {
            dsp.updateCymaticDrone(
                active = true,
                baseFreqHz = baseFreq,
                modeN = cymaticEngine.modeN,
                modeM = cymaticEngine.modeM,
                pan = pan,
                intensity = 0.55f + _uiState.value.flux * 0.4f
            )
        } else {
            // Audition modal chime burst when tapping a preset ratio chip
            dsp.triggerNote(
                freqHz = baseFreq * 2f,
                velocity = 0.65f,
                pan = pan,
                timbre = AetherDspCore.VoiceTimbre.FM_CELESTIAL,
                noteLabel = label
            )
        }

        _uiState.update {
            it.copy(
                chladniN = cymaticEngine.modeN,
                chladniM = cymaticEngine.modeM,
                lastNote = label,
                lastHz = baseFreq.toInt()
            )
        }
    }

    fun onLoomTap(normX: Float, normY: Float): Boolean {
        val ev = loomEngine.pluckNearest(normX, normY) ?: return false
        triggerLoomEvent(ev)
        return true
    }

    fun onLoomSwipe(x0: Float, y0: Float, x1: Float, y1: Float): Int {
        val events = loomEngine.swipeSegment(x0, y0, x1, y1)
        for (ev in events) {
            triggerLoomEvent(ev)
        }
        return events.size
    }

    /**
     * Steps active physics studios for one display frame and returns number of haptic strikes.
     */
    fun stepFrame(dtSeconds: Float, tiltX: Float, tiltY: Float): Int {
        val state = _uiState.value
        var hapticHits = 0

        if (state.mode == StudioMode.ORBIT || state.orbitOverdub) {
            val strikes = orbitalEngine.step(dtSeconds, state.flux, tiltX, tiltY)
            for (strike in strikes) {
                triggerOrbitalStrike(strike)
                if (state.mode == StudioMode.ORBIT) {
                    hapticHits++
                }
            }
        }

        if (state.mode == StudioMode.CYMATICS) {
            cymaticEngine.step(
                dtSeconds = dtSeconds,
                agitation = 0.45f + state.flux * 0.85f,
                tiltX = tiltX,
                tiltY = tiltY
            )
        }

        loomEngine.step(dtSeconds, state.resonance)
        dsp.copyScopeSnapshot(scopeSnapshot)

        telemetryCounter++
        if (telemetryCounter >= 6) {
            telemetryCounter = 0
            val voices = dsp.activeVoiceCount()
            val hz = dsp.lastTriggeredHz.toInt()
            val label = dsp.lastNoteLabel
            if (voices != state.activeVoices || (hz > 0 && hz != state.lastHz)) {
                _uiState.update {
                    it.copy(
                        activeVoices = voices,
                        lastHz = if (hz > 0) hz else it.lastHz,
                        lastNote = if (label != "—") label else it.lastNote
                    )
                }
            }
        }

        return hapticHits
    }

    private fun triggerOrbitalStrike(strike: OrbitalEngine.StrikeEvent) {
        val scale = _uiState.value.scale
        val octaveShift = if (strike.ringIndex == 5) -1 else 0
        val freq = scale.frequencyForDegree(strike.degree, octaveShift)
        val label = scale.noteLabelForDegree(strike.degree, octaveShift)
        val timbre = if (strike.ringIndex >= 4) {
            AetherDspCore.VoiceTimbre.KARPLUS_STRING
        } else {
            AetherDspCore.VoiceTimbre.FM_CELESTIAL
        }
        dsp.triggerNote(
            freqHz = freq,
            velocity = strike.velocity,
            pan = strike.pan,
            timbre = timbre,
            pickPosition = 0.42f,
            noteLabel = label
        )
    }

    private fun triggerLoomEvent(ev: PrismLoomEngine.PluckEvent) {
        val scale = _uiState.value.scale
        val octaveShift = if (ev.degree <= 1) -1 else 0
        val freq = scale.frequencyForDegree(ev.degree, octaveShift)
        val label = scale.noteLabelForDegree(ev.degree, octaveShift)
        dsp.triggerNote(
            freqHz = freq,
            velocity = ev.velocity,
            pan = (ev.pickX * 2f - 1f) * 0.72f,
            timbre = AetherDspCore.VoiceTimbre.KARPLUS_STRING,
            pickPosition = ev.pickX,
            noteLabel = label
        )
    }
}
