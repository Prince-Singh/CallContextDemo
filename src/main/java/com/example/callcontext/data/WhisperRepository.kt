package com.example.callcontext.data

import android.content.Context
import com.example.callcontext.native.NativeWhisper
import java.io.File
import java.io.FileOutputStream

class WhisperRepository(private val context: Context) {

    companion object {
        private const val ASSET_MODEL_PATH = "models/ggml-base.en.bin"
        private const val MODEL_FILE_NAME = "ggml-base.en.bin"
    }

    @Volatile
    private var initialized = false

    private fun ensureModelAvailable(): File {
        val outFile = File(context.filesDir, MODEL_FILE_NAME)
        if (outFile.exists() && outFile.length() > 0L) return outFile

        outFile.parentFile?.mkdirs()
        context.assets.open(ASSET_MODEL_PATH).use { input ->
            FileOutputStream(outFile).use { output ->
                val buffer = ByteArray(8 * 1024)
                var read: Int
                while (true) {
                    read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        return outFile
    }

    @Synchronized
    private fun initIfNeeded(modelPath: String): Boolean {
        if (initialized) return true
        val ok = NativeWhisper.init(modelPath)
        initialized = ok
        return ok
    }

    fun transcribeAudioFile(audioFilePath: String): String {
        val model = ensureModelAvailable()
        if (!initIfNeeded(model.absolutePath)) {
            return "ERROR: model initialization failed"
        }
        return NativeWhisper.transcribeAudio(audioFilePath)
    }
}
