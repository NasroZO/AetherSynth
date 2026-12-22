package com.antigravity.aether.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlin.math.max

/**
 * Streams real-time stereo PCM frames from [AetherDspCore] to Android's low-latency [AudioTrack].
 */
class AudioTrackEngine(val dsp: AetherDspCore = AetherDspCore()) {

    @Volatile
    private var running = false
    private var audioThread: Thread? = null

    fun start() {
        if (running) return
        running = true

        audioThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

            val sampleRate = dsp.sampleRate
            val minBufferBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val framesPerBlock = 256
            val blockBytes = framesPerBlock * 2 * 2 // stereo 16-bit
            val bufferSizeBytes = max(minBufferBytes, blockBytes * 2)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSizeBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build()
            } catch (_: Throwable) {
                running = false
                return@Thread
            }

            val pcmBuffer = ShortArray(framesPerBlock * 2)
            try {
                track.play()
                while (running) {
                    dsp.renderStereoPcm16(pcmBuffer, framesPerBlock)
                    track.write(pcmBuffer, 0, pcmBuffer.size)
                }
            } catch (_: Throwable) {
                // Audio device closed or interrupted
            } finally {
                try {
                    track.stop()
                } catch (_: Throwable) {
                }
                track.release()
            }
        }, "AetherAudioDspThread").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        audioThread?.join(250)
        audioThread = null
    }
}
