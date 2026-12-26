package com.example

import com.example.audio.EqPreset
import com.example.audio.FiveBandEqProcessor
import com.example.audio.Id3Metadata
import com.example.audio.Id3TagWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AudioToolsDspTest {

    @Test
    fun fiveBandEq_bassBoostIncreasesLowFrequencyAndProducesFiniteOutput() {
        val sampleRate = 44100
        val eq = FiveBandEqProcessor(
            sampleRateHz = sampleRate,
            channels = 1,
            bandsDb = listOf(10f, 0f, 0f, 0f, 0f),
        )
        var inEnergy = 0.0
        var outEnergy = 0.0
        for (i in 0 until 4410) {
            val s = (sin(2.0 * PI * 60.0 * i / sampleRate) * 0.2).toFloat()
            val out = eq.processSample(0, s)
            assertTrue("EQ output must be finite", out.isFinite())
            if (i > 1000) { // after transient settles
                inEnergy += abs(s)
                outEnergy += abs(out)
            }
        }
        assertTrue("Expected bass boost to increase 60Hz energy (in=$inEnergy, out=$outEnergy)", outEnergy > inEnergy * 1.4)
    }

    @Test
    fun fiveBandEq_flatPresetIsTransparent() {
        val eq = FiveBandEqProcessor(44100, 2, EqPreset.FLAT.bandsDb)
        val input = 0.42f
        assertEquals(input, eq.processSample(0, input), 0.0001f)
        assertEquals(-input, eq.processSample(1, -input), 0.0001f)
    }

    @Test
    fun id3TagWriter_writesValidV23HeaderAndReplacesWithoutStacking() = runBlocking {
        val tmp = File.createTempFile("soundcap_id3_test_", ".mp3")
        try {
            val dummyAudio = ByteArray(256) { 0xFF.toByte() }
            tmp.writeBytes(dummyAudio)

            val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x01, 0x02)
            val res1 = Id3TagWriter.writeTagsToFile(
                tmp,
                Id3Metadata(
                    title = "আমার অডিও",
                    artist = "সাউন্ডক্যাপ",
                    album = "টেস্ট",
                    year = "2026",
                    coverArtBytes = fakeJpeg,
                ),
            )
            assertTrue(res1.isSuccess)
            val bytes1 = tmp.readBytes()
            assertEquals('I'.code.toByte(), bytes1[0])
            assertEquals('D'.code.toByte(), bytes1[1])
            assertEquals('3'.code.toByte(), bytes1[2])
            assertEquals(0x03.toByte(), bytes1[3]) // ID3v2.3
            assertEquals(0x00.toByte(), bytes1[4])
            val size1 = bytes1.size

            // Re-writing same metadata should replace the tag rather than stacking
            val res2 = Id3TagWriter.writeTagsToFile(
                tmp,
                Id3Metadata(
                    title = "আমার অডিও",
                    artist = "সাউন্ডক্যাপ",
                    album = "টেস্ট",
                    year = "2026",
                    coverArtBytes = fakeJpeg,
                ),
            )
            assertTrue(res2.isSuccess)
            val size2 = tmp.readBytes().size
            assertEquals("Re-writing identical ID3 tags must not grow file size", size1, size2)
        } finally {
            tmp.delete()
        }
    }
}
