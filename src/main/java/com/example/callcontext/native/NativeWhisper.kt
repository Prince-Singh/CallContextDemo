package com.example.callcontext.native

object NativeWhisper {
    init {
        System.loadLibrary("whisper_jni")
    }

    external fun init(modelPath: String): Boolean
    external fun transcribeAudio(audioPath: String): String
}
