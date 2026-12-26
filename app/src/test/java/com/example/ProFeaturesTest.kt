package com.example

import com.example.audio.AudioMarker
import com.example.audio.AudioTranscriber
import com.example.audio.ProDynamicsProcessor
import com.example.audio.SubtitleExporter
import com.example.audio.computeStudioAudioStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProFeaturesTest {

    @Test
    fun studioStats_detectsClippingAndSilencePercent() {
        val peaks = floatArrayOf(0.99f, 0.995f, 0.99f, 0.01f, 0.01f)
        val rmsDb = floatArrayOf(-6f, -8f, -10f, -60f, -65f)
        val stats = computeStudioAudioStats(peaks, rmsDb, silenceFloorDb = -40f)

        assertTrue(stats.hasClippingRisk)
        assertEquals(40, stats.silencePercent)
        assertTrue(stats.peakDbfs > -0.5f)
        assertTrue(stats.estimatedLufs < stats.rmsDbfs)
    }

    @Test
    fun studioStats_handlesEmptyArraysSafely() {
        val stats = computeStudioAudioStats(floatArrayOf(), floatArrayOf())
        assertFalse(stats.hasClippingRisk)
        assertEquals(100, stats.silencePercent)
    }

    @Test
    fun dynamicsProcessor_limitsPeaksUnderCeiling() {
        val proc = ProDynamicsProcessor(
            sampleRateHz = 44100,
            channels = 1,
            highPassEnabled = true,
            compressorEnabled = true,
            compressorAmount = 0.8f,
            limiterEnabled = true,
        )
        val hotFrame = floatArrayOf(2.5f)
        val gain = proc.computeFrameCompressorGain(hotFrame)
        val out = proc.processChannel(0, hotFrame[0], gain)
        assertTrue("Limiter must keep output below ceiling, got $out", abs(out) <= 0.945f)
    }

    @Test
    fun subtitleExporter_formatsSrtVttAndTxtProperly() {
        val markers = listOf(AudioMarker(0L, "ভূমিকা"), AudioMarker(5_000L, "মূল আলোচনা"))
        val cues = SubtitleExporter.buildCues(
            transcript = "আজ আমরা সাউন্ডক্যাপ নিয়ে কথা বলব। এটি খুবই দরকারি একটি অ্যাপ।",
            markers = markers,
            durationMs = 10_000L,
        )
        assertTrue(cues.size >= 2)

        val srt = SubtitleExporter.formatSrt(cues)
        assertTrue(srt.contains("00:00:00,000 -->"))
        assertTrue(srt.contains("1\n"))

        val vtt = SubtitleExporter.formatVtt(cues)
        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(vtt.contains("00:00:00.000 -->"))

        val txt = SubtitleExporter.formatNotesTxt(
            title = "টেস্ট মিটিং",
            durationMs = 10_000L,
            markers = markers,
            transcript = "সম্পূর্ণ লেখা",
            summary = "সংক্ষিপ্ত সারাংশ",
        )
        assertTrue(txt.contains("## AI সারাংশ"))
        assertTrue(txt.contains("## চ্যাপ্টার / মার্কার"))
        assertTrue(txt.contains("## সম্পূর্ণ ট্রান্সক্রিপ্ট"))
    }

    @Test
    fun parseChaptersJson_stripsMarkdownAndClampsAndSorts() {
        val raw = """
            ```json
            [
              {"t": 999999, "l": "শেষ"},
              {"t": 0, "l": "শুরু"},
              {"t": 12000, "l": "মাঝের অংশ"}
            ]
            ```
        """.trimIndent()
        val chapters = AudioTranscriber.parseChaptersJson(raw, maxDurationMs = 60_000L)
        assertEquals(3, chapters.size)
        assertEquals(0L, chapters[0].timestampMs)
        assertEquals(12_000L, chapters[1].timestampMs)
        assertEquals(60_000L, chapters[2].timestampMs)
    }
}
