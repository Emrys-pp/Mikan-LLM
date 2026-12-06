// LocalLLM native inference bridge
// Wraps llama.cpp + common library for Android usage.

#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <atomic>
#include <algorithm>
#include <cstring>
#include <cmath>

#include "llama.h"
#include "common.h"
#include "sampling.h"
#include "chat.h"

#define LOG_TAG "LocalLLM"
#define LOGi(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGe(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGw(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)

namespace {

constexpr int      BATCH_SIZE        = 512;
constexpr int      CTX_HEADROOM      = 64;
constexpr uint32_t DEFAULT_SEED      = 0xFFFFFFFFu;

struct Engine {
    llama_model *   model      = nullptr;
    llama_context * ctx        = nullptr;
    common_batch *  batch      = nullptr;
    common_chat_templates_ptr templates;
    common_sampler * sampler   = nullptr;

    // conversation cache
    std::vector<common_chat_msg> msgs;
    std::vector<llama_pos>       msg_pos;  // start position in KV of each message
    llama_pos                    cur_pos = 0;

    // generation state
    bool        generating    = false;
    int         gen_count     = 0;
    int         gen_max       = 0;
    llama_pos   gen_start     = 0;
    std::string gen_text;
    std::string utf8_buf;
    bool        last_was_eog  = false;

    // control
    std::atomic<bool> stop_flag{false};
    int               n_ctx = 8192;
    std::string       last_error;
};

std::string jstr(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string r(c);
    env->ReleaseStringUTFChars(s, c);
    return r;
}

Engine * get_engine(jlong h) {
    return reinterpret_cast<Engine *>(h);
}

bool valid_utf8(const char * s) {
    if (!s) return true;
    const unsigned char * p = (const unsigned char *) s;
    while (*p) {
        int n;
        if ((*p & 0x80) == 0x00)      n = 1;
        else if ((*p & 0xE0) == 0xC0) n = 2;
        else if ((*p & 0xF0) == 0xE0) n = 3;
        else if ((*p & 0xF8) == 0xF0) n = 4;
        else return false;
        p++;
        for (int i = 1; i < n; ++i) {
            if ((*p & 0xC0) != 0x80) return false;
            p++;
        }
    }
    return true;
}

bool decode_tokens(Engine * e, const std::vector<llama_token> & tokens, llama_pos start_pos, bool want_logit) {
    if (tokens.empty()) return true;
    const int total = (int) tokens.size();
    for (int i = 0; i < total; i += BATCH_SIZE) {
        const int n = std::min(BATCH_SIZE, total - i);
        e->batch->clear();
        for (int j = 0; j < n; ++j) {
            const int idx = i + j;
            const bool out = want_logit && (idx == total - 1);
            e->batch->add(tokens[idx], start_pos + idx, 0, out);
        }
        const int rc = llama_process(e->ctx, LLAMA_PROCESS_TYPE_DECODE, e->batch->get());
        if (rc != 0) {
            LOGe("llama_process failed rc=%d", rc);
            e->last_error = "decode failed: " + std::to_string(rc);
            return false;
        }
    }
    return true;
}

common_chat_msg make_msg(const std::string & role, const std::string & content) {
    common_chat_msg m;
    m.role = role;
    m.content = content;
    return m;
}

std::string format_one(Engine * e, const common_chat_msg & msg, bool add_ass) {
    return common_chat_format_single(e->templates.get(), e->msgs, msg, add_ass, /*use_jinja*/ false);
}

bool tokenize_for(Engine * e, const std::string & text, std::vector<llama_token> & out) {
    const bool has_tmpl = common_chat_templates_was_explicit(e->templates.get());
    out = common_tokenize(e->ctx, text, has_tmpl, has_tmpl);
    if (out.empty()) {
        e->last_error = "tokenization produced no tokens";
        return false;
    }
    return true;
}

void clear_cache(Engine * e) {
    if (e->ctx) llama_memory_clear(llama_get_memory(e->ctx), false);
    e->msgs.clear();
    e->msg_pos.clear();
    e->cur_pos = 0;
}

// Process messages[k .. end), appending to KV. Returns false on failure.
bool process_from(Engine * e, const std::vector<common_chat_msg> & all, size_t k) {
    for (size_t i = k; i < all.size(); ++i) {
        const bool is_last = (i + 1 == all.size());
        const bool add_ass = is_last && all[i].role == "user";
        const std::string text = format_one(e, all[i], add_ass);

        std::vector<llama_token> toks;
        if (!tokenize_for(e, text, toks)) return false;

        const llama_pos start = e->cur_pos;
        if (start + (llama_pos) toks.size() >= e->n_ctx - CTX_HEADROOM) {
            e->last_error = "context overflow";
            return false;
        }

        if (!decode_tokens(e, toks, start, is_last)) return false;

        e->cur_pos = start + (llama_pos) toks.size();
        e->msgs.push_back(all[i]);
        e->msg_pos.push_back(start);
    }
    return true;
}

void free_sampler(Engine * e) {
    if (e->sampler) {
        common_sampler_free(e->sampler);
        e->sampler = nullptr;
    }
}

void make_sampler(Engine * e, float temp, float top_p, int top_k, float repeat) {
    free_sampler(e);
    common_params_sampling sp;
    sp.temp           = temp;
    sp.top_p          = top_p;
    sp.top_k          = top_k;
    sp.penalty_repeat = repeat;
    sp.min_p          = 0.05f;
    sp.seed           = DEFAULT_SEED;
    e->sampler        = common_sampler_init(e->model, sp);
}

llama_token eog_token(Engine * e) {
    const auto * v = llama_model_get_vocab(e->model);
    llama_token t = llama_vocab_eot(v);
    if (t == LLAMA_TOKEN_NULL) t = llama_vocab_eos(v);
    return t;
}

void finish_generation(Engine * e) {
    if (!e->generating) return;

    // ensure the assistant turn is terminated inside the KV cache
    if (!e->last_was_eog && e->cur_pos < e->n_ctx - 4) {
        const llama_token eog = eog_token(e);
        if (eog != LLAMA_TOKEN_NULL) {
            e->batch->clear();
            e->batch->add(eog, e->cur_pos, 0, false);
            if (llama_process(e->ctx, LLAMA_PROCESS_TYPE_DECODE, e->batch->get()) == 0) {
                e->cur_pos++;
            }
        }
    }

    if (!e->gen_text.empty()) {
        e->msgs.push_back(make_msg("assistant", e->gen_text));
        e->msg_pos.push_back(e->gen_start);
    }

    e->generating = false;
    e->utf8_buf.clear();
    e->gen_text.clear();
    e->gen_count = 0;
}

} // namespace

// ---------------------------------------------------------------- lifecycle

extern "C"
JNIEXPORT jlong JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeCreate(JNIEnv * *, jclass) {
    return reinterpret_cast<jlong>(new Engine());
}

extern "C"
JNIEXPORT void JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeInitBackend(JNIEnv * *, jclass) {
    llama_backend_init();
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeLastError(JNIEnv * env, jclass, jlong h) {
    Engine * e = get_engine(h);
    if (!e || e->last_error.empty()) return nullptr;
    return env->NewStringUTF(e->last_error.c_str());
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeLoad(JNIEnv * env, jclass, jlong h,
                                                  jstring jpath, jint n_ctx, jint n_threads,
                                                  jint n_gpu_layers) {
    Engine * e = get_engine(h);
    if (!e) return env->NewStringUTF("engine is null");
    const std::string path = jstr(env, jpath);

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = n_gpu_layers;
    e->model = llama_model_load_from_file(path.c_str(), mp);

    // Vulkan is opt-in and its drivers are the least predictable thing on Android: if the
    // offloaded load fails, quietly retry on CPU instead of handing the user a dead model.
    if (!e->model && n_gpu_layers > 0) {
        LOGi("gpu offload failed, retrying on CPU");
        mp.n_gpu_layers = 0;
        e->model = llama_model_load_from_file(path.c_str(), mp);
    }
    if (!e->model) return env->NewStringUTF(("model load failed: " + path).c_str());

    const int trained = llama_model_n_ctx_train(e->model);
    int want_ctx = n_ctx > 0 ? n_ctx : 8192;
    if (trained > 0 && want_ctx > trained) want_ctx = trained;
    e->n_ctx = want_ctx;

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx          = (uint32_t) e->n_ctx;
    cp.n_batch        = BATCH_SIZE;
    cp.n_ubatch       = BATCH_SIZE;
    // K cache at q8_0 halves the K side of the KV cache (~25% less RAM overall at 8k ctx).
    // V must stay f16 unless flash attention is on, which we do not enable.
    cp.type_k         = GGML_TYPE_Q8_0;
    cp.type_v         = GGML_TYPE_F16;
    cp.n_threads      = n_threads;
    cp.n_threads_batch = n_threads;

    e->ctx = llama_init_from_model(e->model, cp);
    if (!e->ctx) {
        llama_model_free(e->model);
        e->model = nullptr;
        return env->NewStringUTF("context init failed (not enough RAM?)");
    }

    e->batch = new common_batch(e->ctx);
    e->templates = common_chat_templates_init(e->model, "");
    e->msgs.clear();
    e->msg_pos.clear();
    e->cur_pos = 0;
    e->generating = false;
    e->last_error.clear();

    LOGi("model loaded, n_ctx=%d, train_ctx=%d, threads=%d, gpu_layers=%d, gpu_support=%d",
         e->n_ctx, trained, n_threads, n_gpu_layers, (int) llama_supports_gpu_offload());
    return nullptr;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeInfo(JNIEnv * env, jclass, jlong h) {
    Engine * e = get_engine(h);
    if (!e || !e->model) return env->NewStringUTF("");
    char desc[256] = {0};
    llama_model_desc(e->model, desc, sizeof(desc));
    const double size_gb = (double) llama_model_size(e->model) / 1024.0 / 1024.0 / 1024.0;
    const double params_b = (double) llama_model_n_params(e->model) / 1e9;
    // Weights size and the KV cache actually allocated, so the UI can show a memory budget
    // and decide whether the configured context still fits.
    const long long model_bytes = (long long) llama_model_size(e->model);
    const long long state_bytes = e->ctx ? (long long) llama_state_get_size(e->ctx) : 0LL;
    char buf[512];
    snprintf(buf, sizeof(buf), "%s|%.2f|%.2f|%d|%lld|%lld",
             desc, size_gb, params_b, e->n_ctx, model_bytes, state_bytes);
    return env->NewStringUTF(buf);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeReset(JNIEnv * *, jclass, jlong h) {
    Engine * e = get_engine(h);
    if (!e) return;
    finish_generation(e);
    clear_cache(e);
    free_sampler(e);
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeChat(JNIEnv * env, jclass, jlong h,
                                                  jobjectArray jroles, jobjectArray jcontents,
                                                  jint max_tokens, jfloat temp, jfloat top_p,
                                                  jint top_k, jfloat repeat) {
    Engine * e = get_engine(h);
    if (!e || !e->model || !e->ctx) return env->NewStringUTF("model not loaded");

    const jsize n = env->GetArrayLength(jroles);
    if (n <= 0) return env->NewStringUTF("empty messages");

    // stop any running generation
    if (e->generating) finish_generation(e);

    std::vector<common_chat_msg> all;
    all.reserve((size_t) n);
    for (jsize i = 0; i < n; ++i) {
        auto jr = (jstring) env->GetObjectArrayElement(jroles, i);
        auto jc = (jstring) env->GetObjectArrayElement(jcontents, i);
        std::string role = jstr(env, jr);
        std::string content = jstr(env, jc);
        env->DeleteLocalRef(jr);
        env->DeleteLocalRef(jc);
        if (role != "system" && role != "user" && role != "assistant") role = "user";
        all.push_back(make_msg(role, content));
    }

    // longest common prefix with cached conversation
    size_t common = 0;
    while (common < all.size() && common < e->msgs.size() &&
           all[common].role == e->msgs[common].role &&
           all[common].content == e->msgs[common].content) {
        ++common;
    }

    if (common == 0) {
        clear_cache(e);
    } else if (common < e->msgs.size()) {
        const llama_pos from = e->msg_pos[common];
        llama_memory_seq_rm(llama_get_memory(e->ctx), 0, from, -1);
        e->cur_pos = from;
        e->msgs.resize(common);
        e->msg_pos.resize(common);
    }

    make_sampler(e, temp, top_p, top_k, repeat);

    // try to append; on overflow drop the oldest non-system turn and rebuild
    bool ok = process_from(e, all, common);
    if (!ok && e->last_error == "context overflow") {
        for (int attempt = 0; attempt < 16 && !ok; ++attempt) {
            size_t drop = 0;
            for (size_t i = 0; i < all.size(); ++i) {
                if (all[i].role != "system") { drop = i; break; }
            }
            if (all.size() <= drop + 1) break;
            all.erase(all.begin() + (long) drop, all.begin() + (long) std::min(drop + 2, all.size()));
            clear_cache(e);
            ok = process_from(e, all, 0);
        }
    }
    if (!ok) {
        return env->NewStringUTF(e->last_error.empty() ? "failed to process prompt" : e->last_error.c_str());
    }

    e->generating   = true;
    e->gen_count    = 0;
    e->gen_max      = max_tokens;
    e->gen_start    = e->cur_pos;
    e->gen_text.clear();
    e->utf8_buf.clear();
    e->last_was_eog = false;
    e->stop_flag    = false;
    return nullptr;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeNextToken(JNIEnv * env, jclass, jlong h) {
    Engine * e = get_engine(h);
    if (!e || !e->generating) return nullptr;

    if (e->stop_flag || e->gen_count >= e->gen_max || e->cur_pos >= e->n_ctx - 4) {
        finish_generation(e);
        return nullptr;
    }

    const llama_token tok = common_sampler_sample(e->sampler, e->ctx, -1);
    common_sampler_accept(e->sampler, tok, true);

    e->batch->clear();
    e->batch->add(tok, e->cur_pos, 0, true);
    const int rc = llama_process(e->ctx, LLAMA_PROCESS_TYPE_DECODE, e->batch->get());
    if (rc != 0) {
        LOGe("generate decode failed rc=%d", rc);
        finish_generation(e);
        return nullptr;
    }
    e->cur_pos++;
    e->gen_count++;

    if (llama_vocab_is_eog(llama_model_get_vocab(e->model), tok)) {
        e->last_was_eog = true;
        finish_generation(e);
        return nullptr;
    }

    const std::string piece = common_token_to_piece(e->ctx, tok);
    e->utf8_buf += piece;
    if (!valid_utf8(e->utf8_buf.c_str())) {
        return env->NewStringUTF("");
    }
    const std::string out = e->utf8_buf;
    e->utf8_buf.clear();
    e->gen_text += out;
    return env->NewStringUTF(out.c_str());
}

extern "C"
JNIEXPORT void JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeStop(JNIEnv * *, jclass, jlong h) {
    Engine * e = get_engine(h);
    if (e) e->stop_flag = true;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeUnload(JNIEnv * *, jclass, jlong h) {
    Engine * e = get_engine(h);
    if (!e) return;
    if (e->generating) { e->stop_flag = true; finish_generation(e); }
    free_sampler(e);
    if (e->batch) { delete e->batch; e->batch = nullptr; }
    e->templates.reset();
    if (e->ctx) { llama_free(e->ctx); e->ctx = nullptr; }
    if (e->model) { llama_model_free(e->model); e->model = nullptr; }
    clear_cache(e);
    LOGi("model unloaded");
}

extern "C"
JNIEXPORT void JNICALL
Java_com_emrys_mikan_core_NativeEngine_nativeDestroy(JNIEnv * *, jclass, jlong h) {
    Engine * e = get_engine(h);
    if (!e) return;
    if (e->generating) { e->stop_flag = true; finish_generation(e); }
    free_sampler(e);
    if (e->batch) { delete e->batch; e->batch = nullptr; }
    e->templates.reset();
    if (e->ctx) { llama_free(e->ctx); e->ctx = nullptr; }
    if (e->model) { llama_model_free(e->model); e->model = nullptr; }
    delete e;
}
