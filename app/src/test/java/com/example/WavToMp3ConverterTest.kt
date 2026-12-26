package com.example

import com.example.audio.AiVoiceoverEngine
import com.example.audio.DecodedWavPcm
import com.example.audio.WavToMp3Converter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class WavToMp3ConverterTest {

    private fun buildWavBytes(
        samples: ShortArray,
        sampleRateHz: Int = 24000,
        channels: Int = 1,
        extraListChunk: Boolean = false,
    ): ByteArray {
        val dataBytes = samples.size * 2
        val listPayload = if (extraListChunk) "INFOtest".toByteArray(Charsets.US_ASCII) else ByteArray(0)
        val listSectionSize = if (extraListChunk) 8 + listPayload.size else 0
        val riffSize = 36 + listSectionSize + dataBytes

        val out = ByteArrayOutputStream()
        val hdr = ByteBuffer.allocate(44 + listSectionSize).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put("RIFF".toByteArray(Charsets.US_ASCII))
        hdr.putInt(riffSize)
        hdr.put("WAVE".toByteArray(Charsets.US_ASCII))
        hdr.put("fmt ".toByteArray(Charsets.US_ASCII))
        hdr.putInt(16)
        hdr.putShort(1) // PCM
        hdr.putShort(channels.toShort())
        hdr.putInt(sampleRateHz)
        hdr.putInt(sampleRateHz * channels * 2)
        hdr.putShort((channels * 2).toShort())
        hdr.putShort(16)
        if (extraListChunk) {
            hdr.put("LIST".toByteArray(Charsets.US_ASCII))
            hdr.putInt(listPayload.size)
            hdr.put(listPayload)
        }
        hdr.put("data".toByteArray(Charsets.US_ASCII))
        hdr.putInt(dataBytes)
        out.write(hdr.array())

        val pcmBuf = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { pcmBuf.putShort(it) }
        out.write(pcmBuf.array())
        return out.toByteArray()
    }

    @Test
    fun parseWavPcm16_standardHeader_roundTripsSamples() {
        val input = shortArrayOf(0, 1200, -1200, 15000, -15000)
        val wav = buildWavBytes(input, sampleRateHz = 24000, channels = 1)
        val decoded = WavToMp3Converter.parseWavPcm16(wav)
        assertEquals(24000, decoded.sampleRateHz)
        assertEquals(1, decoded.channels)
        assertTrue(decoded.samples.contentEquals(input))
    }

    @Test
    fun parseWavPcm16_skipsExtraListChunk() {
        val input = shortArrayOf(300, -300, 8000, -8000)
        val wav = buildWavBytes(input, sampleRateHz = 24000, channels = 1, extraListChunk = true)
        val decoded = WavToMp3Converter.parseWavPcm16(wav)
        assertEquals(24000, decoded.sampleRateHz)
        assertTrue(decoded.samples.contentEquals(input))
    }

    @Test
    fun parseWavPcm16_rawPcmFallback() {
        val input = shortArrayOf(100, -200, 300)
        val raw = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
        input.forEach { raw.putShort(it) }
        val decoded = WavToMp3Converter.parseWavPcm16(raw.array())
        assertEquals(24000, decoded.sampleRateHz)
        assertEquals(1, decoded.channels)
        assertTrue(decoded.samples.contentEquals(input))
    }

    @Test
    fun splitScriptIntoChunks_respectsBengaliDandaAndPreservesContent() {
        val sentence = "এটি একটি বাংলা ভয়েসওভার বাক্য।"
        val full = List(12) { sentence }.joinToString(" ")
        val chunks = WavToMp3Converter.splitScriptIntoChunks(full, maxChars = 120)
        assertTrue(chunks.size >= 3)
        chunks.forEach { assertTrue(it.length <= 120) }
        assertTrue(chunks.first().endsWith("।"))
    }

    @Test
    fun parseDialogueTurns_mapsSpeakersCorrectly() {
        val script = """
            বক্তা ১: স্বাগতম আমাদের বাংলা পডকাস্টে।
            বক্তা ২: ধন্যবাদ, শুরু করা যাক!
            রাহুল: আজকে দারুণ বিষয় আছে।
        """.trimIndent()
        val turns = AiVoiceoverEngine.parseDialogueTurns(script, "বক্তা ১", "বক্তা ২")
        assertEquals(3, turns.size)
        assertEquals("বক্তা ১", turns[0].speaker)
        assertEquals("বক্তা ২", turns[1].speaker)
        assertEquals("বক্তা ১", turns[2].speaker)
        assertEquals("স্বাগতম আমাদের বাংলা পডকাস্টে।", turns[0].text)
    }

    @Test
    fun encodePcmChunksToMp3_createsPlayableMp3File() {
        val sr = 24000
        val count = sr / 2 // 0.5 sec sine wave per chunk
        val tone = ShortArray(count) { i ->
            (sin(2.0 * PI * 440.0 * i / sr) * 14000).toInt().toShort()
        }
        val chunk = DecodedWavPcm(samples = tone, sampleRateHz = sr, channels = 1)
        val tmpMp3 = File.createTempFile("voiceover_test_", ".mp3")
        try {
            val durMs = WavToMp3Converter.encodePcmChunksToMp3(
                chunks = listOf(chunk, chunk),
                outputFile = tmpMp3,
                bitrateKbps = 192,
                pauseMs = 200,
            )
            assertTrue("MP3 file should be non-empty", tmpMp3.exists() && tmpMp3.length() > 2000L)
            assertTrue("Duration should be around 1200ms, got $durMs", durMs in 1050L..1350L)
        } finally {
            tmpMp3.delete()
        }
    }

    @Test
    fun masterChunksForBroadcast_boostsQuietAndLimitsLoudSafely() {
        val sr = 24000
        val count = sr / 2
        val quiet = ShortArray(count) { i ->
            (sin(2.0 * PI * 300.0 * i / sr) * 2000).toInt().toShort()
        }
        val masteredQuiet = WavToMp3Converter.masterChunksForBroadcast(
            chunks = listOf(DecodedWavPcm(quiet, sr, 1)),
            sampleRateHz = sr,
            channels = 1,
        ).first()
        val quietInPeak = quiet.maxOf { kotlin.math.abs(it.toInt()) }
        val quietOutPeak = masteredQuiet.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Quiet vocal should be boosted ($quietOutPeak > $quietInPeak)", quietOutPeak > quietInPeak)
        assertTrue("Boosted peak should stay below clipping ($quietOutPeak)", quietOutPeak <= 30000)

        val loud = ShortArray(count) { i ->
            (sin(2.0 * PI * 300.0 * i / sr) * 32700).toInt().toShort()
        }
        val masteredLoud = WavToMp3Converter.masterChunksForBroadcast(
            chunks = listOf(DecodedWavPcm(loud, sr, 1)),
            sampleRateHz = sr,
            channels = 1,
        ).first()
        val loudOutPeak = masteredLoud.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Loud vocal should be limited below -1 dBFS cap ($loudOutPeak)", loudOutPeak in 24000..29500)
    }

    @Test
    fun encodePcmChunksToMp3_withBroadcastMastering_createsPlayableMp3() {
        val sr = 24000
        val count = sr / 2
        val tone = ShortArray(count) { i ->
            (sin(2.0 * PI * 360.0 * i / sr) * 4000).toInt().toShort()
        }
        val chunk = DecodedWavPcm(samples = tone, sampleRateHz = sr, channels = 1)
        val tmpMp3 = File.createTempFile("voiceover_mastered_", ".mp3")
        try {
            val durMs = WavToMp3Converter.encodePcmChunksToMp3(
                chunks = listOf(chunk),
                outputFile = tmpMp3,
                bitrateKbps = 192,
                pauseMs = 150,
                applyBroadcastMastering = true,
            )
            assertTrue("Mastered MP3 file should be non-empty", tmpMp3.exists() && tmpMp3.length() > 1500L)
            assertTrue("Duration should be around 500ms, got $durMs", durMs in 450L..550L)
        } finally {
            tmpMp3.delete()
        }
    }
}

