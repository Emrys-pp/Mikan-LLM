// JNI bridge for offline speech-to-text. Kept deliberately small: init / transcribe / free.
#include <jni.h>
#include <string>
#include <vector>

#include "whisper.h"

namespace {

std::string toStr(JNIEnv *env, jstring s) {
    if (!s) return {};
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_pp_localllm_core_VoiceEngine_nativeInit(JNIEnv *env, jobject, jstring jpath) {
    const std::string path = toStr(env, jpath);
    if (path.empty()) return 0;
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;      // CPU only: Adreno Vulkan in whisper is slower on mobile
    cp.flash_attn = false;
    whisper_context *ctx = whisper_init_from_file_with_params(path.c_str(), cp);
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_pp_localllm_core_VoiceEngine_nativeFree(JNIEnv *, jobject, jlong handle) {
    if (handle) whisper_free(reinterpret_cast<whisper_context *>(handle));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pp_localllm_core_VoiceEngine_nativeTranscribe(
    JNIEnv *env, jobject, jlong handle, jfloatArray jpcm, jint threads, jstring jlang) {
    auto *ctx = reinterpret_cast<whisper_context *>(handle);
    if (!ctx || !jpcm) return env->NewStringUTF("");

    const jsize n = env->GetArrayLength(jpcm);
    if (n < 1600) return env->NewStringUTF("");   // < 100 ms, nothing to decode

    std::vector<float> pcm(static_cast<size_t>(n));
    env->GetFloatArrayRegion(jpcm, 0, n, pcm.data());

    const std::string lang = toStr(env, jlang);

    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.print_realtime   = false;
    p.print_progress   = false;
    p.print_timestamps = false;
    p.print_special    = false;
    p.translate        = false;
    p.no_context       = true;
    p.single_segment   = false;
    p.no_timestamps    = true;
    p.suppress_blank   = true;
    p.temperature      = 0.0f;
    p.n_threads        = threads > 0 ? threads : 4;

    // Empty language = let whisper detect it. Forcing "zh" was what mangled English words
    // in mixed sentences ("apple" decoded as Chinese phonetics).
    if (lang.empty()) {
        p.detect_language = true;
        p.language = nullptr;
    } else {
        p.detect_language = false;
        p.language = lang.c_str();
        if (lang == "zh") p.initial_prompt = "以下是普通话和英文混合的句子。";
    }

    if (whisper_full(ctx, p, pcm.data(), n) != 0) return env->NewStringUTF("");

    std::string out;
    const int segs = whisper_full_n_segments(ctx);
    for (int i = 0; i < segs; i++) {
        const char *t = whisper_full_get_segment_text(ctx, i);
        if (t) out += t;
    }
    // trim
    size_t b = out.find_first_not_of(" \t\n\r");
    size_t e = out.find_last_not_of(" \t\n\r");
    out = b == std::string::npos ? std::string() : out.substr(b, e - b + 1);

    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pp_localllm_core_VoiceEngine_nativeInfo(JNIEnv *env, jobject) {
    return env->NewStringUTF(whisper_print_system_info());
}
