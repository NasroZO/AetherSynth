package com.antigravity.aether.model

import com.antigravity.aether.audio.MusicalScale

enum class StudioMode(val label: String, val tag: String, val hint: String) {
    ORBIT(
        label = "ORBIT",
        tag = "01",
        hint = "Tap rings to place satellites · Tilt phone to warp gravity"
    ),
    CYMATICS(
        label = "CYMATICS",
        tag = "02",
        hint = "Drag across plate to morph Chladni standing-wave harmonics"
    ),
    LOOM(
        label = "LOOM",
        tag = "03",
        hint = "Swipe across tuned waveguide strings to strum glissandos"
    )
}

data class OrbitalSeed(val ringIndex: Int, val angleDeg: Float, val eccentricity: Float = 0.04f)

data class ScenePreset(
    val id: String,
    val name: String,
    val mode: StudioMode,
    val scale: MusicalScale,
    val flux: Float,
    val space: Float,
    val resonance: Float,
    val chladniN: Float = 3f,
    val chladniM: Float = 5f,
    val satellites: List<OrbitalSeed> = emptyList()
) {
    companion object {
        val FACTORY_PRESETS = listOf(
            ScenePreset(
                id = "kepler",
                name = "KEPLER CHOIR",
                mode = StudioMode.ORBIT,
                scale = MusicalScale.LYDIAN_F,
                flux = 0.42f,
                space = 0.48f,
                resonance = 0.68f,
                satellites = listOf(
                    OrbitalSeed(0, 270f, 0.03f),
                    OrbitalSeed(1, 315f, 0.05f),
                    OrbitalSeed(2, 40f, 0.04f),
                    OrbitalSeed(3, 145f, 0.06f),
                    OrbitalSeed(4, 215f, 0.05f),
                    OrbitalSeed(5, 90f, 0.03f)
                )
            ),
            ScenePreset(
                id = "kyoto",
                name = "KYOTO RAIN",
                mode = StudioMode.ORBIT,
                scale = MusicalScale.HIRAJOSHI_C,
                flux = 0.56f,
                space = 0.58f,
                resonance = 0.54f,
                satellites = listOf(
                    OrbitalSeed(0, 180f, 0.07f),
                    OrbitalSeed(0, 0f, 0.07f),
                    OrbitalSeed(2, 240f, 0.05f),
                    OrbitalSeed(3, 60f, 0.08f),
                    OrbitalSeed(5, 300f, 0.04f)
                )
            ),
            ScenePreset(
                id = "cathedral",
                name = "CHLADNI MANDALA",
                mode = StudioMode.CYMATICS,
                scale = MusicalScale.DORIAN_D,
                flux = 0.50f,
                space = 0.62f,
                resonance = 0.78f,
                chladniN = 4.0f,
                chladniM = 7.0f,
                satellites = listOf(
                    OrbitalSeed(1, 260f),
                    OrbitalSeed(3, 120f),
                    OrbitalSeed(5, 10f)
                )
            ),
            ScenePreset(
                id = "loom",
                name = "PRISM HARP",
                mode = StudioMode.LOOM,
                scale = MusicalScale.CELESTIAL_EB,
                flux = 0.48f,
                space = 0.52f,
                resonance = 0.75f,
                satellites = listOf(
                    OrbitalSeed(2, 270f),
                    OrbitalSeed(4, 90f)
                )
            )
        )
    }
}
