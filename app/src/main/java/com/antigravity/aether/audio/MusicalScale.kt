package com.antigravity.aether.audio

import kotlin.math.pow

enum class MusicalScale(
    val displayName: String,
    val code: String,
    val mood: String,
    val rootMidi: Int,
    val intervals: IntArray
) {
    DORIAN_D(
        displayName = "D Dorian",
        code = "DOR",
        mood = "Warm Modal Cinema",
        rootMidi = 62, // D4
        intervals = intArrayOf(0, 2, 3, 5, 7, 9, 10)
    ),
    LYDIAN_F(
        displayName = "F Lydian",
        code = "LYD",
        mood = "Celestial Horizon",
        rootMidi = 65, // F4
        intervals = intArrayOf(0, 2, 4, 6, 7, 9, 11)
    ),
    HIRAJOSHI_C(
        displayName = "C Hirajoshi",
        code = "HIR",
        mood = "Kyoto Koto Glass",
        rootMidi = 60, // C4
        intervals = intArrayOf(0, 2, 3, 7, 8)
    ),
    PENTATONIC_A(
        displayName = "A Minor Pent",
        code = "PNT",
        mood = "Deep Harmonic Well",
        rootMidi = 57, // A3
        intervals = intArrayOf(0, 3, 5, 7, 10)
    ),
    CELESTIAL_EB(
        displayName = "Eb Maj9 Voicing",
        code = "MJ9",
        mood = "Ambient Prism",
        rootMidi = 63, // Eb4
        intervals = intArrayOf(0, 2, 4, 7, 11)
    );

    fun midiForDegree(degree: Int, octaveShift: Int = 0): Int {
        val count = intervals.size
        val octave = degree.floorDiv(count) + octaveShift
        val idx = ((degree % count) + count) % count
        return (rootMidi + octave * 12 + intervals[idx]).coerceIn(36, 96)
    }

    fun frequencyForDegree(degree: Int, octaveShift: Int = 0): Float {
        val midi = midiForDegree(degree, octaveShift)
        return midiToHz(midi)
    }

    fun noteLabelForDegree(degree: Int, octaveShift: Int = 0): String {
        val midi = midiForDegree(degree, octaveShift)
        return midiToNoteName(midi)
    }

    companion object {
        private val NOTE_NAMES = arrayOf(
            "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"
        )

        fun midiToHz(midi: Int): Float {
            return (440.0 * 2.0.pow((midi - 69) / 12.0)).toFloat()
        }

        fun midiToNoteName(midi: Int): String {
            val note = NOTE_NAMES[((midi % 12) + 12) % 12]
            val octave = (midi / 12) - 1
            return "$note$octave"
        }
    }
}
