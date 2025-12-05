#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <thread>
#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <android/log.h>

// Whisper C API
#include "whisper.h"

#define LOG_TAG "WhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static std::mutex g_mutex;
static struct whisper_context* g_ctx = nullptr;

static std::string jstringToString(JNIEnv* env, jstring js) {
    if (!js) return {};
    const char* utf = env->GetStringUTFChars(js, nullptr);
    std::string out = utf ? std::string(utf) : std::string();
    if (utf) env->ReleaseStringUTFChars(js, utf);
    return out;
}

// --- Simple WAV loader for 16-bit PCM ---
#pragma pack(push, 1)
typedef struct {
    char riffId[4];    // "RIFF"
    uint32_t riffSize; // 4 + (8 + SubChunk1Size) + (8 + SubChunk2Size)
    char waveId[4];    // "WAVE"
} RiffHeader;

typedef struct {
    char fmtId[4];     // "fmt "
    uint32_t fmtSize;  // 16 for PCM
    uint16_t audioFormat; // 1 for PCM
    uint16_t numChannels;
    uint32_t sampleRate;
    uint32_t byteRate;
    uint16_t blockAlign;
    uint16_t bitsPerSample; // 16
} FmtChunk;

typedef struct {
    char dataId[4]; // "data"
    uint32_t dataSize;
} DataChunk;
#pragma pack(pop)

struct WavData {
    std::vector<float> mono;
    uint32_t sampleRate = 0;
};

static bool load_wav_16bit_pcm(const std::string& path, WavData& out) {
    FILE* f = fopen(path.c_str(), "rb");
    if (!f) {
        LOGE("Failed to open WAV: %s", path.c_str());
        return false;
    }

    RiffHeader riff{};
    if (fread(&riff, sizeof(riff), 1, f) != 1) { fclose(f); return false; }
    if (strncmp(riff.riffId, "RIFF", 4) != 0 || strncmp(riff.waveId, "WAVE", 4) != 0) {
        fclose(f);
        LOGE("Not a RIFF/WAVE file");
        return false;
    }

    FmtChunk fmt{};
    if (fread(&fmt, sizeof(fmt), 1, f) != 1) { fclose(f); return false; }
    if (strncmp(fmt.fmtId, "fmt ", 4) != 0) {
        fclose(f); LOGE("Missing fmt chunk"); return false;
    }

    // Skip any extra bytes if fmtSize > 16
    if (fmt.fmtSize > 16) {
        if (fseek(f, fmt.fmtSize - 16, SEEK_CUR) != 0) { fclose(f); return false; }
    }

    DataChunk data{};
    // Find the data chunk (skip other chunks if any)
    while (true) {
        if (fread(&data, sizeof(data), 1, f) != 1) { fclose(f); return false; }
        if (strncmp(data.dataId, "data", 4) == 0) break;
        // Skip this chunk
        if (fseek(f, data.dataSize, SEEK_CUR) != 0) { fclose(f); return false; }
    }

    if (fmt.audioFormat != 1 || fmt.bitsPerSample != 16) {
        fclose(f); LOGE("Unsupported WAV (need PCM 16-bit)"); return false;
    }

    const uint32_t numSamplesTotal = data.dataSize / (fmt.bitsPerSample / 8);
    const uint32_t numFrames = numSamplesTotal / fmt.numChannels;

    std::vector<int16_t> buf(numSamplesTotal);
    if (fread(buf.data(), sizeof(int16_t), numSamplesTotal, f) != numSamplesTotal) {
        fclose(f); LOGE("Failed to read samples"); return false;
    }
    fclose(f);

    out.sampleRate = fmt.sampleRate;
    out.mono.resize(numFrames);

    if (fmt.numChannels == 1) {
        for (uint32_t i = 0; i < numFrames; ++i) {
            out.mono[i] = buf[i] / 32768.0f;
        }
    } else {
        for (uint32_t i = 0; i < numFrames; ++i) {
            const int32_t l = buf[2 * i];
            const int32_t r = buf[2 * i + 1];
            out.mono[i] = ((l + r) * 0.5f) / 32768.0f;
        }
    }
    return true;
}

static std::vector<float> resample_linear(const std::vector<float>& in, uint32_t in_sr, uint32_t out_sr) {
    if (in.empty() || in_sr == 0 || out_sr == 0 || in_sr == out_sr) return in;
    const double ratio = static_cast<double>(out_sr) / static_cast<double>(in_sr);
    const size_t out_count = static_cast<size_t>(in.size() * ratio);
    std::vector<float> out(out_count);
    for (size_t i = 0; i < out_count; ++i) {
        double src_pos = static_cast<double>(i) / ratio;
        size_t idx = static_cast<size_t>(src_pos);
        double frac = src_pos - static_cast<double>(idx);
        float s0 = in[std::min(idx, in.size() - 1)];
        float s1 = in[std::min(idx + 1, in.size() - 1)];
        out[i] = static_cast<float>(s0 + (s1 - s0) * frac);
    }
    return out;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_callcontext_native_NativeWhisper_init(
        JNIEnv* env,
        jobject /*thiz*/,
        jstring jModelPath) {
    const std::string modelPath = jstringToString(env, jModelPath);
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_ctx) {
        whisper_free(g_ctx);
        g_ctx = nullptr;
    }

    if (modelPath.empty()) {
        LOGE("Model path is empty");
        return JNI_FALSE;
    }

    LOGI("Initializing whisper with model: %s", modelPath.c_str());
    g_ctx = whisper_init_from_file(modelPath.c_str());

    if (!g_ctx) {
        LOGE("Failed to initialize whisper context");
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_callcontext_native_NativeWhisper_transcribeAudio(
        JNIEnv* env,
        jobject /*thiz*/,
        jstring jAudioPath) {
    const std::string audioPath = jstringToString(env, jAudioPath);

    std::lock_guard<std::mutex> lock(g_mutex);

    if (!g_ctx) {
        const char* msg = "ERROR: model not initialized";
        return env->NewStringUTF(msg);
    }

    WavData wav{};
    if (!load_wav_16bit_pcm(audioPath, wav)) {
        const char* msg = "ERROR: failed to load WAV (need 16-bit PCM)";
        return env->NewStringUTF(msg);
    }

    // Whisper expects 16 kHz mono float samples
    std::vector<float> pcm16k = resample_linear(wav.mono, wav.sampleRate, 16000);

    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_progress = false;
    params.print_special = false;
    params.print_realtime = false;
    params.translate = false; // keep original language
    params.no_timestamps = false;

    unsigned int hw = std::thread::hardware_concurrency();
    params.n_threads = hw == 0 ? 4 : static_cast<int>(std::min(8u, hw));

    LOGI("Running whisper on %zu samples (sr=%u -> 16000)", pcm16k.size(), wav.sampleRate);

    if (whisper_full(g_ctx, params, pcm16k.data(), (int) pcm16k.size()) != 0) {
        const char* msg = "ERROR: transcription failed";
        return env->NewStringUTF(msg);
    }

    // Collect segments
    const int n_segments = whisper_full_n_segments(g_ctx);
    std::string out;
    out.reserve(4096);
    for (int i = 0; i < n_segments; ++i) {
        const char* text = whisper_full_get_segment_text(g_ctx, i);
        if (text) {
            out += text;
            out += ' ';
        }
    }

    if (out.empty()) {
        out = "";
    }
    return env->NewStringUTF(out.c_str());
}
