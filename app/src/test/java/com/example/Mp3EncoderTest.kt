package com.example

import com.example.audio.LiveFxParams
import com.example.audio.Mp3Encoder
import com.example.audio.RealTimeAudioProcessor
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class Mp3EncoderTest {

    @Test
    fun encodesStereo44100ToValidMp3WithoutCrash() {
        val outFile = File.createTempFile("soundcap_stereo_", ".mp3")
        try {
            val sampleRate = 44100
            val channels = 2
            val framesPerChunk = 1152
            val pcm = ShortArray(framesPerChunk * channels)
            val dsp = RealTimeAudioProcessor(sampleRate)
            val fx = LiveFxParams(
                noiseCancelEnabled = true,
                echoEnabled = true,
                echoMix = 0.25f,
                reverbEnabled = true,
                reverbMix = 0.30f,
            )

            Mp3Encoder(
                outputFile = outFile,
                sampleRateHz = sampleRate,
                channels = channels,
                bitrateKbps = 192,
            ).use { encoder ->
                var phase = 0.0
                val inc = 2.0 * PI * 440.0 / sampleRate
                repeat(20) {
                    for (f in 0 until framesPerChunk) {
                        val s = (sin(phase) * 18000.0).toInt().toShort()
                        pcm[f * 2] = s
                        pcm[f * 2 + 1] = s
                        phase += inc
                    }
                    dsp.processInPlace(pcm, pcm.size, channels, fx)
                    encoder.encodeInterleaved(pcm, pcm.size)
                }
            }

            assertTrue("MP3 file should be non-empty", outFile.length() > 1000L)
            val header = outFile.readBytes()
            assertTrue(
                "First bytes should start with MPEG frame sync 0xFF 0xE0+",
                (header[0].toInt() and 0xFF) == 0xFF && (header[1].toInt() and 0xE0) == 0xE0,
            )
        } finally {
            outFile.delete()
        }
    }

    @Test
    fun encodesMono48000ToValidMp3WithoutCrash() {
        val outFile = File.createTempFile("soundcap_mono_", ".mp3")
        try {
            val sampleRate = 48000
            val pcm = ShortArray(1152)
            Mp3Encoder(
                outputFile = outFile,
                sampleRateHz = sampleRate,
                channels = 1,
                bitrateKbps = 128,
            ).use { encoder ->
                for (i in pcm.indices) {
                    pcm[i] = (sin(2.0 * PI * 523.25 * i / sampleRate) * 16000.0).toInt().toShort()
                }
                repeat(15) {
                    encoder.encodeInterleaved(pcm, pcm.size)
                }
            }
            assertTrue("Mono MP3 file should be non-empty", outFile.length() > 500L)
        } finally {
            outFile.delete()
        }
    }
}
