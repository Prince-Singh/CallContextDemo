package com.example.callcontext.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

object AudioDecoder {

    fun decodeToWav(context: Context, inputFile: File): File {
        val extractor = MediaExtractor()
        extractor.setDataSource(inputFile.absolutePath)

        var audioTrackIndex = -1
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrackIndex = i
                break
            }
        }
        require(audioTrackIndex >= 0) { "No audio track found" }

        extractor.selectTrack(audioTrackIndex)
        val inputFormat = extractor.getTrackFormat(audioTrackIndex)
        val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!

        val decoder = MediaCodec.createDecoderByType(mime)
        decoder.configure(inputFormat, null, null, 0)
        decoder.start()

        val outputWav = File.createTempFile("decoded_", ".wav", context.cacheDir)
        RandomAccessFile(outputWav, "rw").use { raf ->
            // placeholder header
            writeWavHeader(raf, 0, 44100, 2, 16)

            val bufferInfo = MediaCodec.BufferInfo()
            var totalPcmBytes = 0L
            var outputSampleRate = 44100
            var outputChannels = 2

            var inputDone = false
            var decodeDone = false

            while (!decodeDone) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inputBuffer: ByteBuffer? = decoder.getInputBuffer(inIndex)
                        val sampleSize = extractor.readSampleData(inputBuffer!!, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inIndex, 0, 0, extractor.sampleTime,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = decoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = decoder.outputFormat
                        outputSampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        outputChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    outIndex >= 0 -> {
                        val outBuffer = decoder.getOutputBuffer(outIndex)!!
                        if (bufferInfo.size > 0) {
                            val bytes = ByteArray(bufferInfo.size)
                            outBuffer.get(bytes)
                            outBuffer.clear()
                            raf.write(bytes)
                            totalPcmBytes += bytes.size
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            decodeDone = true
                        }
                    }
                }
            }

            decoder.stop()
            decoder.release()
            extractor.release()

            // fix header
            raf.seek(0)
            writeWavHeader(raf, totalPcmBytes, outputSampleRate, outputChannels, 16)
        }

        return outputWav
    }

    private fun writeWavHeader(
        raf: RandomAccessFile,
        pcmDataLength: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val totalDataLen = pcmDataLength + 36

        raf.writeBytes("RIFF")
        raf.writeIntLE(totalDataLen.toInt())
        raf.writeBytes("WAVE")

        raf.writeBytes("fmt ")
        raf.writeIntLE(16)
        raf.writeShortLE(1)
        raf.writeShortLE(channels.toShort())
        raf.writeIntLE(sampleRate)
        raf.writeIntLE(byteRate)
        raf.writeShortLE((channels * bitsPerSample / 8).toShort())
        raf.writeShortLE(bitsPerSample.toShort())

        raf.writeBytes("data")
        raf.writeIntLE(pcmDataLength.toInt())
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        this.write(byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 24) and 0xFF).toByte()
        ))
    }
    private fun RandomAccessFile.writeShortLE(value: Short) {
        this.write(byteArrayOf(
            (value.toInt() and 0xFF).toByte(),
            ((value.toInt() ushr 8) and 0xFF).toByte()
        ))
    }
}