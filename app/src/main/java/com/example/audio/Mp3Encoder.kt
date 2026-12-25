package com.example.audio

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.LameGlobalFlags
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream

/**
 * Pure-JVM streaming MPEG-1/2 Layer III (.mp3) encoder powered by jump3r (Java port of LAME).
 * Uses zero native .so libraries and zero javax.sound.sampled dependencies, so it works reliably
 * across all Android ABIs (arm64-v8a, armeabi-v7a, x86, x86_64) and API levels 24+.
 */
class Mp3Encoder(
    outputFile: File,
    private val sampleRateHz: Int = 44100,
    private val channels: Int = 2,
    private val bitrateKbps: Int = 192,
    private val quality: Int = 5, // 2 = highest, 5 = balanced real-time, 7 = fast
) : Closeable {

    private val lame = Lame()
    private val gfp: LameGlobalFlags
    private val outStream: BufferedOutputStream
    private var mp3Buffer = ByteArray(16384)
    private var leftBuf = IntArray(4096)
    private var rightBuf = IntArray(4096)
    private var closed = false

    @Volatile
    var bytesWritten: Long = 0L
        private set

    init {
        val ga = GainAnalysis()
        val bs = BitStream()
        val p = Presets()
        val qupvt = QuantizePVT()
        val qu = Quantize()
        val vbr = VBRTag()
        val ver = Version()
        val id3 = ID3Tag()
        val rv = Reservoir()
        val tak = Takehiro()
        val mpg = MPGLib()
        val intf = Interface()
        val common = Common()

        lame.setModules(ga, bs, p, qupvt, qu, vbr, ver, id3, mpg)
        bs.setModules(ga, mpg, ver, vbr)
        id3.setModules(bs, ver)
        p.setModules(lame)
        qu.setModules(bs, rv, qupvt, tak)
        qupvt.setModules(tak, rv, lame.enc.psy)
        rv.setModules(bs)
        tak.setModules(qupvt)
        vbr.setModules(lame, bs, ver)
        mpg.setModules(intf, common)
        intf.setModules(vbr, common)

        gfp = lame.lame_init()
        id3.id3tag_init(gfp)
        gfp.num_channels = channels.coerceIn(1, 2)
        gfp.in_samplerate = sampleRateHz
        gfp.out_samplerate = normalizeOutSampleRate(sampleRateHz)
        gfp.brate = bitrateKbps.coerceIn(64, 320)
        gfp.mode = if (gfp.num_channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
        gfp.quality = quality.coerceIn(0, 9)
        gfp.bWriteVbrTag = false
        gfp.write_id3tag_automatic = false

        val initResult = lame.lame_init_params(gfp)
        require(initResult >= 0) { "LAME MP3 encoder initialization failed (code=$initResult)" }

        outputFile.parentFile?.mkdirs()
        outStream = BufferedOutputStream(FileOutputStream(outputFile), 32768)
    }

    /**
     * Encodes interleaved 16-bit signed PCM samples.
     * Note: jump3r's lame_encode_buffer_int scales ints by 1/65536f, so shifting 16-bit signed
     * samples left by 16 preserves exact full-scale loudness.
     */
    fun encodeInterleaved(pcmInterleaved: ShortArray, totalSamples: Int) {
        if (closed || totalSamples <= 0) return

        val ch = gfp.num_channels
        val numFrames = totalSamples / ch
        if (numFrames <= 0) return

        if (leftBuf.size < numFrames) {
            leftBuf = IntArray(numFrames)
            rightBuf = IntArray(numFrames)
        }

        if (ch == 1) {
            for (i in 0 until numFrames) {
                leftBuf[i] = pcmInterleaved[i].toInt() shl 16
            }
        } else {
            var idx = 0
            for (i in 0 until numFrames) {
                leftBuf[i] = pcmInterleaved[idx++].toInt() shl 16
                rightBuf[i] = pcmInterleaved[idx++].toInt() shl 16
            }
        }

        val requiredOut = (1.25 * numFrames).toInt() + 7200
        if (mp3Buffer.size < requiredOut) {
            mp3Buffer = ByteArray(requiredOut)
        }

        val encoded = lame.lame_encode_buffer_int(
            gfp,
            leftBuf,
            rightBuf,
            numFrames,
            mp3Buffer,
            0,
            mp3Buffer.size,
        )

        if (encoded > 0) {
            outStream.write(mp3Buffer, 0, encoded)
            bytesWritten += encoded
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            if (mp3Buffer.size < 7200) {
                mp3Buffer = ByteArray(7200)
            }
            val flushed = lame.lame_encode_flush(gfp, mp3Buffer, 0, mp3Buffer.size)
            if (flushed > 0) {
                outStream.write(mp3Buffer, 0, flushed)
                bytesWritten += flushed
            }
            outStream.flush()
        } finally {
            runCatching { outStream.close() }
            runCatching { lame.lame_close(gfp) }
        }
    }

    private fun normalizeOutSampleRate(rate: Int): Int = when {
        rate >= 48000 -> 48000
        rate >= 44100 -> 44100
        rate >= 32000 -> 32000
        rate >= 24000 -> 24000
        rate >= 22050 -> 22050
        else -> 16000
    }
}
