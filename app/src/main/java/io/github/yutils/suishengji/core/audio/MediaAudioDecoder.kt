package io.github.yutils.suishengji.core.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import io.github.yutils.suishengji.core.i18n.L10n

object MediaAudioDecoder {

    data class DecodeInfo(
        val durationMs: Long,
        val sampleRate: Int,
        val channels: Int,
        val mime: String
    )

    /**
     * Decodes any audio file readable by MediaExtractor/MediaCodec to 16 kHz mono float chunks.
     * Guards against OEM hardware/software codec stalls with a 15-second no-progress watchdog.
     */
    fun decodeTo16k(
        file: File,
        onChunk: (FloatArray) -> Unit,
        onProgress: ((decodedSec: Float, durationSec: Float) -> Unit)? = null,
        isCancelled: () -> Boolean = { false }
    ): DecodeInfo {
        if (WavFile.isWav(file)) {
            val fmt = WavFile.parseFormat(file)
            val durMs = fmt?.durationMs ?: 0L
            val total = WavFile.streamPcmTo16k(
                file,
                onBytesRead = { read, totalBytes ->
                    val p = if (totalBytes > 0) read.toFloat() / totalBytes else 0f
                    onProgress?.invoke(p * (durMs / 1000f), durMs / 1000f)
                },
                onChunk = { arr ->
                    if (isCancelled()) throw InterruptedIOExceptionCancelled()
                    onChunk(arr)
                }
            )
            if (isCancelled()) throw InterruptedIOExceptionCancelled()
            return DecodeInfo((total * 1000L / 16000L), 16000, 1, "audio/wav")
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                throw IOException(L10n.t("文件中未找到可识别的音轨（请确认为常见音频格式）"))
            }
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: "audio/mp4"
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 16000
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1) else 1
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val durationSec = durationUs / 1_000_000f

            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(format, null, null, 0)
            dec.start()

            val resampler = StreamingResampler(sampleRate, 16000)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var curSampleRate = sampleRate
            var curChannels = channels
            var pcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT
            runCatching {
                if (Build.VERSION.SDK_INT >= 24 && format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    pcmEncoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                }
            }
            var lastProgressAt = SystemClock.elapsedRealtime()
            var outSecAccum = 0f

            fun deliver(arr: FloatArray) {
                for (piece in resampler.feed(arr)) {
                    onChunk(piece)
                    outSecAccum += piece.size / 16000f
                }
                onProgress?.invoke(outSecAccum.coerceAtMost(durationSec.takeIf { it > 0 } ?: outSecAccum), durationSec)
            }

            while (!outputDone) {
                if (isCancelled()) throw InterruptedIOExceptionCancelled()
                if (SystemClock.elapsedRealtime() - lastProgressAt > 15_000) {
                    throw IOException(L10n.t("本机音频解码器响应超时（编码可能不受支持），建议转为 MP3/M4A/WAV 后重试"))
                }

                if (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = dec.getInputBuffer(inIdx)
                        val sample = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        lastProgressAt = SystemClock.elapsedRealtime()
                        if (sample < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(inIdx, 0, sample, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = dec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) curSampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) curChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        runCatching {
                            if (Build.VERSION.SDK_INT >= 24 && of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        lastProgressAt = SystemClock.elapsedRealtime()
                    }
                    outIdx >= 0 -> {
                        lastProgressAt = SystemClock.elapsedRealtime()
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val obuf = dec.getOutputBuffer(outIdx)
                            if (obuf != null) {
                                obuf.position(info.offset)
                                obuf.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                obuf.get(bytes)
                                val mono = convertDecodedBytes(bytes, curChannels, pcmEncoding)
                                deliver(mono)
                            }
                        }
                        dec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            for (piece in resampler.finish()) onChunk(piece)
            val finalDurMs = ((outSecAccum * 1000).toLong()).let { if (it > 0) it else durationUs / 1000 }
            return DecodeInfo(finalDurMs, 16000, 1, mime)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun convertDecodedBytes(bytes: ByteArray, channels: Int, encoding: Int): FloatArray {
        val ch = channels.coerceAtLeast(1)
        if (encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
            val bb = java.nio.ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val frames = bytes.size / 4 / ch
            val out = FloatArray(frames)
            for (f in 0 until frames) {
                var acc = 0f
                for (c in 0 until ch) acc += bb.float
                out[f] = (acc / ch).coerceIn(-1f, 1f)
            }
            return out
        }
        if (encoding == android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED) {
            val frameBytes = 3 * ch
            val frames = bytes.size / frameBytes
            val out = FloatArray(frames)
            for (f in 0 until frames) {
                var acc = 0f
                for (c in 0 until ch) {
                    val b = f * frameBytes + c * 3
                    acc += WavFile.decodeFrameSample(bytes, b, 1, 24)
                }
                out[f] = acc / ch
            }
            return out
        }
        // Default 16-bit PCM
        val frameBytes = 2 * ch
        val frames = bytes.size / frameBytes
        val out = FloatArray(frames)
        for (f in 0 until frames) {
            var acc = 0f
            for (c in 0 until ch) {
                val b = f * frameBytes + c * 2
                val v = (bytes[b].toInt() and 0xFF) or ((bytes[b + 1].toInt() and 0xFF) shl 8)
                val s = if (v >= 32768) v - 65536 else v
                acc += s / 32768f
            }
            out[f] = acc / ch
        }
        return out
    }
}

class InterruptedIOExceptionCancelled : IOException(L10n.t("已取消"))
