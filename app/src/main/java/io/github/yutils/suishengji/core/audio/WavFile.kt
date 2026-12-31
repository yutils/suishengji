package io.github.yutils.suishengji.core.audio

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import io.github.yutils.suishengji.core.i18n.L10n

/** Streams 16-bit mono PCM to a WAV file and patches RIFF sizes on close. */
class WavPcmWriter(private val file: File, private val sampleRate: Int = 16000) {
    private val raf: RandomAccessFile = RandomAccessFile(file, "rw")
    private var totalSamples: Long = 0L
    private var closed = false
    private val byteBuf = ByteArray(32768)

    init {
        raf.setLength(0)
        raf.seek(0)
        raf.write("RIFF".toByteArray(Charsets.US_ASCII))
        raf.write(byteArrayOf(36, 0, 0, 0))
        raf.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
        raf.write(leInt(16))
        raf.write(leShort(1))
        raf.write(leShort(1))
        raf.write(leInt(sampleRate))
        raf.write(leInt(sampleRate * 2))
        raf.write(leShort(2))
        raf.write(leShort(16))
        raf.write("data".toByteArray(Charsets.US_ASCII))
        raf.write(byteArrayOf(0, 0, 0, 0))
    }

    @Synchronized
    fun write(pcm: ShortArray, count: Int) {
        if (closed || count <= 0) return
        var outPos = 0
        for (i in 0 until count) {
            val v = pcm[i].toInt()
            if (outPos + 2 > byteBuf.size) {
                raf.write(byteBuf, 0, outPos)
                outPos = 0
            }
            byteBuf[outPos++] = (v and 0xFF).toByte()
            byteBuf[outPos++] = ((v shr 8) and 0xFF).toByte()
        }
        if (outPos > 0) raf.write(byteBuf, 0, outPos)
        totalSamples += count
    }

    @Synchronized
    fun durationMs(): Long = totalSamples * 1000L / sampleRate

    @Synchronized
    fun flush() {
        if (!closed) raf.getFD().sync()
    }

    @Synchronized
    fun closeAndFix() {
        if (closed) return
        patchHeader(raf, totalSamples * 2L)
        raf.close()
        closed = true
    }

    companion object {
        internal fun leInt(v: Int): ByteArray = byteArrayOf(
            (v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(),
            ((v shr 16) and 0xFF).toByte(), ((v shr 24) and 0xFF).toByte()
        )

        internal fun leShort(v: Int): ByteArray = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())

        internal fun patchHeader(raf: RandomAccessFile, dataBytes: Long) {
            val riffSize = (raf.length() - 8).coerceAtLeast(36)
            raf.seek(4)
            raf.write(leInt(riffSize.toInt()))
            raf.seek(40)
            raf.write(leInt(dataBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
            raf.seek(raf.length())
        }
    }
}

object WavFile {
    data class Format(
        val audioFormat: Int,
        val channels: Int,
        val sampleRate: Int,
        val bitsPerSample: Int,
        val dataOffset: Long,
        val dataSize: Long
    ) {
        val bytesPerSample: Int get() = (bitsPerSample + 7) / 8
        val frameSize: Int get() = (bytesPerSample * channels).coerceAtLeast(1)
        val durationMs: Long get() = dataSize / frameSize * 1000L / sampleRate.coerceAtLeast(1)
    }

    fun isWav(file: File): Boolean {
        if (!file.exists() || file.length() < 12) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val h = ByteArray(12)
                raf.readFully(h)
                String(h, 0, 4, Charsets.US_ASCII) == "RIFF" && String(h, 8, 4, Charsets.US_ASCII) == "WAVE"
            }
        }.getOrDefault(false)
    }

    private fun readIntLe(raf: RandomAccessFile): Int {
        val b0 = raf.read(); val b1 = raf.read(); val b2 = raf.read(); val b3 = raf.read()
        return (b0 and 0xFF) or ((b1 and 0xFF) shl 8) or ((b2 and 0xFF) shl 16) or ((b3 and 0xFF) shl 24)
    }

    private fun parseFormatInternal(raf: RandomAccessFile, fileLen: Long): Format? {
        raf.seek(0)
        val header = ByteArray(12)
        raf.readFully(header)
        if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF") return null
        if (String(header, 8, 4, Charsets.US_ASCII) != "WAVE") return null

        var formatTag = -1
        var channels = 1
        var sampleRate = 16000
        var bits = 16
        var dataOffset = -1L
        var dataSize = 0L

        var offset = 12L
        while (offset + 8 <= fileLen) {
            raf.seek(offset)
            val idBytes = ByteArray(4)
            raf.readFully(idBytes)
            val id = String(idBytes, Charsets.US_ASCII)
            val sizeUnsigned = readIntLe(raf).toLong() and 0xFFFFFFFFL
            val chunkStart = offset + 8
            when (id) {
                "fmt " -> {
                    if (sizeUnsigned >= 16 && chunkStart + sizeUnsigned <= fileLen) {
                        val fmt = ByteArray(min(sizeUnsigned, 64L).toInt())
                        raf.readFully(fmt)
                        formatTag = (fmt[0].toInt() and 0xFF) or ((fmt[1].toInt() and 0xFF) shl 8)
                        channels = ((fmt[2].toInt() and 0xFF) or ((fmt[3].toInt() and 0xFF) shl 8)).coerceAtLeast(1)
                        sampleRate = (fmt[4].toInt() and 0xFF) or ((fmt[5].toInt() and 0xFF) shl 8) or
                            ((fmt[6].toInt() and 0xFF) shl 16) or ((fmt[7].toInt() and 0xFF) shl 24)
                        if (sampleRate <= 0) sampleRate = 16000
                        bits = (fmt[14].toInt() and 0xFF) or ((fmt[15].toInt() and 0xFF) shl 8)
                        // WAVE_FORMAT_EXTENSIBLE
                        if (formatTag == 0xFFFE && fmt.size >= 26) {
                            formatTag = (fmt[24].toInt() and 0xFF) or ((fmt[25].toInt() and 0xFF) shl 8)
                        }
                    }
                }
                "data" -> {
                    dataOffset = chunkStart
                    val avail = (fileLen - chunkStart).coerceAtLeast(0L)
                    dataSize = if (sizeUnsigned <= 0L || sizeUnsigned > avail) avail else min(sizeUnsigned, avail)
                    if (formatTag != -1) break
                }
            }
            offset = chunkStart + sizeUnsigned + (sizeUnsigned and 1L)
            if (sizeUnsigned > fileLen) break
        }
        if (formatTag == -1 || dataOffset < 0L) return null
        val bytesPerSample = (bits + 7) / 8
        val frameSize = (bytesPerSample * channels).coerceAtLeast(1)
        dataSize = dataSize - (dataSize % frameSize)
        return Format(formatTag, channels, sampleRate, bits, dataOffset, dataSize)
    }

    fun parseFormat(file: File): Format? {
        if (!file.exists() || file.length() < 44) return null
        return runCatching {
            RandomAccessFile(file, "r").use { parseFormatInternal(it, file.length()) }
        }.getOrNull()
    }

    /** Repairs unfinished WAV headers after process kill. Returns true if repaired. */
    fun fixHeaderIfNeeded(file: File): Boolean {
        return runCatching {
            val len = file.length()
            if (len < 44 || !isWav(file)) return false
            RandomAccessFile(file, "rw").use { raf ->
                val fmt = parseFormatInternal(raf, len) ?: return false
                val expectedDataBytes = (len - fmt.dataOffset).coerceAtLeast(0L)
                val aligned = expectedDataBytes - (expectedDataBytes % fmt.frameSize)
                val riffDeclared = run {
                    raf.seek(4); readIntLe(raf).toLong() and 0xFFFFFFFFL
                }
                raf.seek(40)
                val dataDeclared = readIntLe(raf).toLong() and 0xFFFFFFFFL
                if (riffDeclared != len - 8 || dataDeclared != expectedDataBytes || aligned != expectedDataBytes) {
                    if (len > fmt.dataOffset + aligned) raf.setLength(fmt.dataOffset + aligned)
                    raf.seek(4)
                    raf.write(WavPcmWriter.leInt((raf.length() - 8).toInt()))
                    raf.seek(40)
                    raf.write(WavPcmWriter.leInt(aligned.toInt()))
                    return true
                }
            }
            false
        }.getOrDefault(false)
    }

    fun streamPcmTo16k(
        file: File,
        onBytesRead: ((Long, Long) -> Unit)? = null,
        onChunk: (FloatArray) -> Unit
    ): Long {
        val fmt = parseFormat(file) ?: throw IllegalArgumentException(L10n.t("无法解析 WAV 文件头"))
        val resampler = StreamingResampler(fmt.sampleRate, 16000)
        RandomAccessFile(file, "r").use { raf ->
            val bytesPerFrame = fmt.frameSize
            val framesPerRead = max(1024, (fmt.sampleRate * 0.5).toInt())
            val buf = ByteArray(framesPerRead * bytesPerFrame)
            var remaining = fmt.dataSize
            raf.seek(fmt.dataOffset)
            var totalSourceFrames = 0L
            while (remaining >= bytesPerFrame) {
                val toRead = min(buf.size.toLong(), remaining).toInt()
                val alignedToRead = toRead - (toRead % bytesPerFrame)
                if (alignedToRead <= 0) break
                var off = 0
                while (off < alignedToRead) {
                    val n = raf.read(buf, off, alignedToRead - off)
                    if (n <= 0) break
                    off += n
                }
                val frames = off / bytesPerFrame
                if (frames <= 0) break
                val mono = FloatArray(frames)
                for (f in 0 until frames) {
                    val base = f * bytesPerFrame
                    mono[f] = decodeFrameSample(buf, base, fmt.audioFormat, fmt.bitsPerSample)
                    if (fmt.channels > 1) {
                        var acc = 0f
                        for (ch in 0 until fmt.channels) {
                            acc += decodeFrameSample(buf, base + ch * fmt.bytesPerSample, fmt.audioFormat, fmt.bitsPerSample)
                        }
                        mono[f] = acc / fmt.channels
                    }
                }
                totalSourceFrames += frames
                remaining -= off
                for (piece in resampler.feed(mono)) onChunk(piece)
                onBytesRead?.invoke(totalSourceFrames * bytesPerFrame, fmt.dataSize)
            }
            for (piece in resampler.finish()) onChunk(piece)
            return resampler.totalOutSamples
        }
    }

    fun decodeFrameSample(buf: ByteArray, base: Int, audioFormat: Int, bits: Int): Float {
        return when (bits) {
            8 -> ((buf[base].toInt() and 0xFF) - 128) / 128f
            16 -> {
                val v = (buf[base].toInt() and 0xFF) or ((buf[base + 1].toInt() and 0xFF) shl 8)
                val s = if (v >= 32768) v - 65536 else v
                s / 32768f
            }
            24 -> {
                val v = (buf[base].toInt() and 0xFF) or ((buf[base + 1].toInt() and 0xFF) shl 8) or
                    ((buf[base + 2].toInt() and 0xFF) shl 16)
                val s = if (v >= 8388608) v - 16777216 else v
                s / 8388608f
            }
            32 -> {
                if (audioFormat == 3) {
                    java.nio.ByteBuffer.wrap(buf, base, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).float.coerceIn(-1f, 1f)
                } else {
                    val lo = (buf[base].toInt() and 0xFF) or ((buf[base + 1].toInt() and 0xFF) shl 8)
                    val hi = (buf[base + 2].toInt() and 0xFF) or ((buf[base + 3].toInt() and 0xFF) shl 16)
                    val s = (hi.toLong() shl 16) or lo.toLong()
                    (s.toDouble() / 2147483648.0).coerceIn(-1.0, 1.0).toFloat()
                }
            }
            else -> 0f
        }
    }

    fun loadFirstSeconds(file: File, seconds: Int = 30): FloatArray {
        val target = seconds * 16000
        val out = ArrayList<Float>(target)
        var got = 0
        streamPcmTo16k(file) { chunk ->
            if (got < target) {
                val take = min(chunk.size, target - got)
                for (i in 0 until take) out.add(chunk[i])
                got += take
            }
        }
        return out.toFloatArray()
    }
}

/** Streaming linear resampler that avoids boundary glitches between blocks. */
class StreamingResampler(
    private val srcRate: Int,
    private val dstRate: Int = 16000,
    private val emitChunkSamples: Int = 8000
) {
    private var carry = FloatArray(0)
    private var nextOutSrcPos = 0.0
    private var totalInSamples = 0L
    private var emittedTotal = 0L
    private val pending = ArrayList<Float>(emitChunkSamples * 2)
    val totalOutSamples: Long get() = emittedTotal

    fun feed(input: FloatArray): List<FloatArray> {
        totalInSamples += input.size
        val combined = FloatArray(carry.size + input.size)
        System.arraycopy(carry, 0, combined, 0, carry.size)
        System.arraycopy(input, 0, combined, carry.size, input.size)

        val step = srcRate.toDouble() / dstRate.toDouble()
        var pos = nextOutSrcPos
        val emitted = ArrayList<FloatArray>()
        while (pos + 1.0 < combined.size) {
            val i0 = pos.toInt()
            val frac = (pos - i0).toFloat()
            val v = combined[i0] * (1f - frac) + combined[i0 + 1] * frac
            pending.add(v)
            emittedTotal++
            pos += step
            if (pending.size >= emitChunkSamples) {
                emitted.add(takePending())
            }
        }
        val consumed = min(pos.toInt(), combined.size)
        nextOutSrcPos = pos - consumed
        carry = combined.copyOfRange(consumed, combined.size)
        return emitted
    }

    fun finish(): List<FloatArray> {
        val step = srcRate.toDouble() / dstRate.toDouble()
        val expectedTotal = (totalInSamples.toDouble() / step).roundToInt().toLong()
        if (carry.isEmpty()) {
            val out = ArrayList<FloatArray>()
            while (emittedTotal < expectedTotal) {
                emitChunkFromTail(out)
            }
            return flushPendingInto(out) ?: out
        }
        val combined = carry
        val emitted = ArrayList<FloatArray>()
        while (emittedTotal < expectedTotal) {
            val pos = nextOutSrcPos
            val i0 = pos.toInt().coerceIn(0, combined.size - 1)
            val i1 = min(i0 + 1, combined.size - 1)
            val frac = (pos - pos.toInt()).toFloat()
            val v = combined[i0] * (1f - frac) + combined[i1] * frac
            pending.add(v)
            emittedTotal++
            nextOutSrcPos += step
            if (pending.size >= emitChunkSamples) emitted.add(takePending())
            if (combined.size == 1 && nextOutSrcPos >= 100000) break
        }
        val tailRest = flushPending()
        if (tailRest != null) emitted.add(tailRest)
        carry = FloatArray(0)
        return emitted
    }

    private fun emitChunkFromTail(out: MutableList<FloatArray>) {
        pending.add(0f)
        emittedTotal++
        if (pending.size >= emitChunkSamples) out.add(takePending())
    }

    private fun flushPendingInto(out: MutableList<FloatArray>): List<FloatArray>? {
        val tail = flushPending()
        if (tail != null) out.add(tail)
        return null
    }

    private fun takePending(): FloatArray {
        val arr = FloatArray(pending.size)
        for (i in pending.indices) arr[i] = pending[i]
        pending.clear()
        return arr
    }

    private fun flushPending(): FloatArray? = if (pending.isEmpty()) null else takePending()
}
