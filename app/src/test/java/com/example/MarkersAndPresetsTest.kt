package com.example

import com.example.audio.AudioMarker
import com.example.audio.AudioMarkerCodec
import com.example.audio.ExportAudioFormat
import com.example.audio.VoiceChangerPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MarkersAndPresetsTest {

    @Test
    fun markerCodec_roundTripAndSorting() {
        val original = listOf(
            AudioMarker(15_000L, "শেষ অংশ"),
            AudioMarker(2_500L, "ভূমিকা"),
            AudioMarker(8_000L, "মূল কথা"),
        )
        val json = AudioMarkerCodec.encode(original)
        val decoded = AudioMarkerCodec.decode(json)

        assertEquals(3, decoded.size)
        assertEquals(2_500L, decoded[0].timestampMs)
        assertEquals("ভূমিকা", decoded[0].label)
        assertEquals(8_000L, decoded[1].timestampMs)
        assertEquals(15_000L, decoded[2].timestampMs)
    }

    @Test
    fun markerCodec_handlesEmptyOrInvalidJson() {
        assertTrue(AudioMarkerCodec.decode("").isEmpty())
        assertTrue(AudioMarkerCodec.decode(null).isEmpty())
        assertTrue(AudioMarkerCodec.decode("not-json").isEmpty())
    }

    @Test
    fun voiceChangerPresets_haveValidEqAndPitchRanges() {
        VoiceChangerPreset.entries.forEach { preset ->
            assertEquals("Preset ${preset.id} must have 5 EQ bands", 5, preset.eqBandsDb.size)
            assertTrue(preset.pitchSemitones in -6f..6f)
            assertTrue(preset.speedMultiplier in 0.5f..2.0f)
            preset.eqBandsDb.forEach { db ->
                assertTrue(db in -12f..12f)
            }
        }
    }

    @Test
    fun exportAudioFormats_haveUniqueIdsAndExtensions() {
        val ids = ExportAudioFormat.entries.map { it.id }.toSet()
        assertEquals(ExportAudioFormat.entries.size, ids.size)
        ExportAudioFormat.entries.forEach { fmt ->
            assertTrue(fmt.extension.isNotBlank())
            assertTrue(fmt.mimeType.startsWith("audio/"))
        }
    }
}
