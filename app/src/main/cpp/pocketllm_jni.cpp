// PocketLLM JNI bridge to llama.cpp (pinned revision: see /llama.cpp.pin).
//
// Threading contract (enforced on the Kotlin side by InferenceEngine, which owns a
// single dedicated inference thread):
//   * load / free / template / tokenize / generate run on the inference thread.
//   * nativeRequestStop may be called from any thread. It only flips an atomic flag
//     that is polled between tokens and inside llama_decode via the abort callback.
//
// Text crosses the boundary as UTF-8 byte arrays, never as jstring, because JNI's
// "modified UTF-8" cannot represent 4-byte sequences such as emoji.
//
// No JNI global references are created; every local reference made inside a loop is
// released in the same iteration.

#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstring>
#include <exception>
#include <memory>
#include <mutex>
#include <new>
#include <stdexcept>
#include <string>
#include <vector>

#include "llama.h"
#include "utf8_stream.h"

#define LOG_TAG "PocketLLM-native"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

using pocketllm::Utf8Stream;
using Clock = std::chrono::steady_clock;

// Must match GenerationStats.StopReason on the Kotlin side.
enum StopReason : int64_t {
    STOP_EOS = 0,
    STOP_MAX_TOKENS = 1,
    STOP_USER = 2,
    STOP_CONTEXT_FULL = 3,
};

struct Session {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    const llama_vocab* vocab = nullptr;
    int n_ctx = 0;
    int n_batch = 0;
    std::vector<llama_token> cached;  // tokens currently held in KV memory, sequence 0
    std::atomic<bool> stop{false};
    std::mutex mu;                    // serialises everything except nativeRequestStop
};

std::once_flag g_backend_once;

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

void throwJava(JNIEnv* env, const char* cls, const std::string& msg) {
    if (env->ExceptionCheck()) return;  // keep the first pending exception
    jclass ex = env->FindClass(cls);
    if (ex == nullptr) return;          // FindClass already raised NoClassDefFoundError
    env->ThrowNew(ex, msg.c_str());
    env->DeleteLocalRef(ex);
}

void throwState(JNIEnv* env, const std::string& msg) {
    throwJava(env, "java/lang/IllegalStateException", msg);
}

void throwArg(JNIEnv* env, const std::string& msg) {
    throwJava(env, "java/lang/IllegalArgumentException", msg);
}

Session* toSession(jlong handle) { return reinterpret_cast<Session*>(handle); }

std::string bytesToString(JNIEnv* env, jbyteArray arr) {
    if (arr == nullptr) return {};
    const jsize n = env->GetArrayLength(arr);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte*>(&out[0]));
    return out;
}

jbyteArray stringToBytes(JNIEnv* env, const std::string& s) {
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(s.size()));
    if (arr == nullptr) return nullptr;  // OutOfMemoryError pending
    if (!s.empty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(s.size()),
                                reinterpret_cast<const jbyte*>(s.data()));
    }
    return arr;
}

// jstring is only used for ASCII-safe values (keys, file paths inside app storage,
// numbers). Anything that may contain model-generated or user text goes through bytes.
std::string jstringToStd(JNIEnv* env, jstring s) {
    if (s == nullptr) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    if (chars == nullptr) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

std::vector<llama_token> tokenize(const llama_vocab* vocab, const std::string& text,
                                  bool add_special, bool parse_special) {
    int32_t n = -llama_tokenize(vocab, text.data(), static_cast<int32_t>(text.size()),
                                nullptr, 0, add_special, parse_special);
    if (n <= 0) {
        // A non-negative return with zero capacity means zero tokens.
        if (text.empty()) return {};
        n = static_cast<int32_t>(text.size()) + 8;
    }
    std::vector<llama_token> tokens(static_cast<size_t>(n));
    int32_t got = llama_tokenize(vocab, text.data(), static_cast<int32_t>(text.size()),
                                 tokens.data(), n, add_special, parse_special);
    if (got < 0) {
        tokens.resize(static_cast<size_t>(-got));
        got = llama_tokenize(vocab, text.data(), static_cast<int32_t>(text.size()),
                             tokens.data(), static_cast<int32_t>(tokens.size()),
                             add_special, parse_special);
    }
    if (got < 0) throw std::runtime_error("Tokenization failed");
    tokens.resize(static_cast<size_t>(got));
    return tokens;
}

std::string tokenToPiece(const llama_vocab* vocab, llama_token token) {
    char buf[256];
    int32_t n = llama_token_to_piece(vocab, token, buf, sizeof(buf), 0, true);
    if (n >= 0) return std::string(buf, static_cast<size_t>(n));
    std::string big(static_cast<size_t>(-n), '\0');
    n = llama_token_to_piece(vocab, token, &big[0], static_cast<int32_t>(big.size()), 0, true);
    if (n < 0) return {};
    big.resize(static_cast<size_t>(n));
    return big;
}

std::string metaString(const llama_model* model, const char* key) {
    char buf[512];
    const int32_t n = llama_model_meta_val_str(model, key, buf, sizeof(buf));
    if (n < 0) return {};
    return std::string(buf, static_cast<size_t>(std::min<int32_t>(n, sizeof(buf) - 1)));
}

bool abortCallback(void* data) {
    return static_cast<std::atomic<bool>*>(data)->load(std::memory_order_relaxed);
}

void logCallback(enum ggml_log_level level, const char* text, void* /*user*/) {
    if (text == nullptr) return;
    switch (level) {
        case GGML_LOG_LEVEL_ERROR: __android_log_write(ANDROID_LOG_ERROR, "llama.cpp", text); break;
        case GGML_LOG_LEVEL_WARN:  __android_log_write(ANDROID_LOG_WARN, "llama.cpp", text); break;
        case GGML_LOG_LEVEL_INFO:  __android_log_write(ANDROID_LOG_INFO, "llama.cpp", text); break;
        default: break;  // DEBUG / CONT are too chatty for logcat
    }
}

// Progress bridge for model loading. Runs on the calling (inference) thread.
struct LoadProgress {
    JNIEnv* env = nullptr;
    jobject listener = nullptr;
    jmethodID method = nullptr;
};

bool loadProgressCallback(float progress, void* user) {
    auto* p = static_cast<LoadProgress*>(user);
    if (p == nullptr || p->listener == nullptr || p->method == nullptr) return true;
    const jboolean keep = p->env->CallBooleanMethod(p->listener, p->method, static_cast<jfloat>(progress));
    if (p->env->ExceptionCheck()) return false;
    return keep == JNI_TRUE;
}

void freeSession(Session* s) {
    if (s == nullptr) return;
    if (s->ctx != nullptr) { llama_free(s->ctx); s->ctx = nullptr; }
    if (s->model != nullptr) { llama_model_free(s->model); s->model = nullptr; }
    s->vocab = nullptr;
    s->cached.clear();
    s->cached.shrink_to_fit();
}

struct SamplerDeleter {
    void operator()(llama_sampler* s) const { if (s != nullptr) llama_sampler_free(s); }
};
using SamplerPtr = std::unique_ptr<llama_sampler, SamplerDeleter>;

int64_t micros(Clock::time_point a, Clock::time_point b) {
    return std::chrono::duration_cast<std::chrono::microseconds>(b - a).count();
}

}  // namespace

// ---------------------------------------------------------------------------
// JNI exports. Kotlin: com.pocketllm.app.inference.LlamaBridge (@JvmStatic externals)
// ---------------------------------------------------------------------------
extern "C" {

JNIEXPORT void JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeInit(JNIEnv*, jclass) {
    std::call_once(g_backend_once, [] {
        llama_log_set(logCallback, nullptr);
        llama_backend_init();
        LOGI("llama backend initialised");
    });
}

JNIEXPORT jstring JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeSystemInfo(JNIEnv* env, jclass) {
    const char* info = llama_print_system_info();
    return env->NewStringUTF(info != nullptr ? info : "");
}

JNIEXPORT jlong JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeLoadModel(
        JNIEnv* env, jclass, jstring jpath, jint nCtx, jint nThreads, jint nBatch,
        jint nGpuLayers, jboolean useMmap, jobject progressListener) {
    const std::string path = jstringToStd(env, jpath);
    if (path.empty()) { throwArg(env, "Model path is empty"); return 0; }
    if (nCtx < 256) { throwArg(env, "Context length must be at least 256"); return 0; }

    auto* session = new (std::nothrow) Session();
    if (session == nullptr) { throwJava(env, "java/lang/OutOfMemoryError", "Session allocation failed"); return 0; }

    try {
        LoadProgress progress;
        llama_model_params mparams = llama_model_default_params();
        mparams.n_gpu_layers = nGpuLayers;
        mparams.use_mmap = useMmap == JNI_TRUE;
        mparams.use_mlock = false;
        if (progressListener != nullptr) {
            jclass cls = env->GetObjectClass(progressListener);
            progress.env = env;
            progress.listener = progressListener;
            progress.method = env->GetMethodID(cls, "onProgress", "(F)Z");
            env->DeleteLocalRef(cls);
            if (progress.method == nullptr) { delete session; return 0; }  // NoSuchMethodError pending
            mparams.progress_callback = loadProgressCallback;
            mparams.progress_callback_user_data = &progress;
        }

        const auto t0 = Clock::now();
        session->model = llama_model_load_from_file(path.c_str(), mparams);
        if (env->ExceptionCheck()) { freeSession(session); delete session; return 0; }
        if (session->model == nullptr) {
            delete session;
            throwState(env, "llama.cpp could not load the model. The file may be corrupted, "
                            "use an unsupported architecture, or there may not be enough memory.");
            return 0;
        }
        if (llama_model_has_encoder(session->model)) {
            freeSession(session); delete session;
            throwState(env, "Encoder-decoder models are not supported for chat");
            return 0;
        }
        session->vocab = llama_model_get_vocab(session->model);

        llama_context_params cparams = llama_context_default_params();
        cparams.n_ctx = static_cast<uint32_t>(nCtx);
        const int batch = std::max(32, std::min<int>(nBatch, nCtx));
        cparams.n_batch = static_cast<uint32_t>(batch);
        cparams.n_ubatch = static_cast<uint32_t>(batch);
        cparams.n_seq_max = 1;
        cparams.n_threads = std::max(1, static_cast<int>(nThreads));
        cparams.n_threads_batch = std::max(1, static_cast<int>(nThreads));
        cparams.no_perf = false;
        cparams.abort_callback = abortCallback;
        cparams.abort_callback_data = &session->stop;

        session->ctx = llama_init_from_model(session->model, cparams);
        if (session->ctx == nullptr) {
            freeSession(session); delete session;
            throwState(env, "Could not create an inference context. Try a smaller context length.");
            return 0;
        }
        session->n_ctx = static_cast<int>(llama_n_ctx(session->ctx));
        session->n_batch = static_cast<int>(llama_n_batch(session->ctx));
        LOGI("model loaded in %lld ms (n_ctx=%d, n_batch=%d, threads=%d)",
             static_cast<long long>(micros(t0, Clock::now()) / 1000), session->n_ctx,
             session->n_batch, static_cast<int>(nThreads));
        return reinterpret_cast<jlong>(session);
    } catch (const std::bad_alloc&) {
        freeSession(session); delete session;
        throwJava(env, "java/lang/OutOfMemoryError", "Out of memory while loading the model");
    } catch (const std::exception& e) {
        freeSession(session); delete session;
        throwState(env, std::string("Model load failed: ") + e.what());
    }
    return 0;
}

JNIEXPORT void JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeFreeModel(JNIEnv*, jclass, jlong handle) {
    Session* s = toSession(handle);
    if (s == nullptr) return;
    s->stop.store(true);
    {
        std::lock_guard<std::mutex> lock(s->mu);  // waits for any running generate()
        freeSession(s);
    }
    delete s;
    LOGI("model and context released");
}

JNIEXPORT void JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeRequestStop(JNIEnv*, jclass, jlong handle) {
    Session* s = toSession(handle);
    if (s != nullptr) s->stop.store(true);
}

// Returns flattened key/value pairs: [k0, v0, k1, v1, ...]
JNIEXPORT jobjectArray JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeModelInfo(JNIEnv* env, jclass, jlong handle) {
    Session* s = toSession(handle);
    if (s == nullptr || s->model == nullptr) { throwState(env, "No model loaded"); return nullptr; }
    std::lock_guard<std::mutex> lock(s->mu);

    char desc[256] = {0};
    llama_model_desc(s->model, desc, sizeof(desc));
    const char* tmpl = llama_model_chat_template(s->model, nullptr);

    std::vector<std::pair<std::string, std::string>> kv = {
        {"description", desc},
        {"architecture", metaString(s->model, "general.architecture")},
        {"name", metaString(s->model, "general.name")},
        {"size_label", metaString(s->model, "general.size_label")},
        {"file_type", metaString(s->model, "general.file_type")},
        {"n_params", std::to_string(llama_model_n_params(s->model))},
        {"size_bytes", std::to_string(llama_model_size(s->model))},
        {"n_ctx_train", std::to_string(llama_model_n_ctx_train(s->model))},
        {"n_ctx", std::to_string(s->n_ctx)},
        {"n_vocab", std::to_string(llama_vocab_n_tokens(s->vocab))},
        {"has_chat_template", tmpl != nullptr ? "true" : "false"},
    };

    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(kv.size() * 2), strCls, nullptr);
    env->DeleteLocalRef(strCls);
    if (arr == nullptr) return nullptr;
    jsize i = 0;
    for (const auto& p : kv) {
        // Metadata can contain arbitrary bytes; sanitise so NewStringUTF never sees invalid input.
        // 4-byte sequences are replaced as well since modified UTF-8 cannot carry them.
        std::string v = pocketllm::sanitizeUtf8(p.second);
        std::string safe;
        safe.reserve(v.size());
        for (size_t k = 0; k < v.size();) {
            const int len = pocketllm::utf8SequenceLength(static_cast<unsigned char>(v[k]));
            if (len == 4) { safe += "?"; k += 4; continue; }
            if (len == 1 && v[k] == '\0') { k += 1; continue; }
            safe.append(v, k, static_cast<size_t>(std::max(1, len)));
            k += static_cast<size_t>(std::max(1, len));
        }
        jstring key = env->NewStringUTF(p.first.c_str());
        jstring val = env->NewStringUTF(safe.c_str());
        env->SetObjectArrayElement(arr, i++, key);
        env->SetObjectArrayElement(arr, i++, val);
        env->DeleteLocalRef(key);
        env->DeleteLocalRef(val);
    }
    return arr;
}

// Applies the chat template embedded in the GGUF (llama.cpp detects Qwen/ChatML,
// Gemma, Llama 3, Phi, etc. from it). Falls back to ChatML only if the model has no
// template at all.
JNIEXPORT jbyteArray JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeApplyTemplate(
        JNIEnv* env, jclass, jlong handle, jobjectArray roles, jobjectArray contents,
        jboolean addAssistant) {
    Session* s = toSession(handle);
    if (s == nullptr || s->model == nullptr) { throwState(env, "No model loaded"); return nullptr; }
    const jsize n = env->GetArrayLength(roles);
    if (n != env->GetArrayLength(contents)) { throwArg(env, "roles/contents length mismatch"); return nullptr; }
    std::lock_guard<std::mutex> lock(s->mu);

    try {
        std::vector<std::string> roleStore(static_cast<size_t>(n));
        std::vector<std::string> contentStore(static_cast<size_t>(n));
        for (jsize i = 0; i < n; ++i) {
            auto r = static_cast<jstring>(env->GetObjectArrayElement(roles, i));
            auto c = static_cast<jbyteArray>(env->GetObjectArrayElement(contents, i));
            roleStore[static_cast<size_t>(i)] = jstringToStd(env, r);
            contentStore[static_cast<size_t>(i)] = bytesToString(env, c);
            env->DeleteLocalRef(r);
            env->DeleteLocalRef(c);
        }
        std::vector<llama_chat_message> msgs(static_cast<size_t>(n));
        size_t total = 0;
        for (size_t i = 0; i < msgs.size(); ++i) {
            msgs[i].role = roleStore[i].c_str();
            msgs[i].content = contentStore[i].c_str();
            total += roleStore[i].size() + contentStore[i].size();
        }

        const char* tmpl = llama_model_chat_template(s->model, nullptr);
        std::vector<char> buf(total * 2 + 512);
        int32_t len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), addAssistant == JNI_TRUE,
                                                buf.data(), static_cast<int32_t>(buf.size()));
        if (len < 0) {
            throwState(env, "This model's chat template is not supported by the bundled llama.cpp");
            return nullptr;
        }
        if (static_cast<size_t>(len) > buf.size()) {
            buf.resize(static_cast<size_t>(len));
            len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), addAssistant == JNI_TRUE,
                                            buf.data(), static_cast<int32_t>(buf.size()));
        }
        return stringToBytes(env, std::string(buf.data(), static_cast<size_t>(len)));
    } catch (const std::exception& e) {
        throwState(env, std::string("Chat template failed: ") + e.what());
    }
    return nullptr;
}

JNIEXPORT jint JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeCountTokens(JNIEnv* env, jclass, jlong handle,
                                                               jbyteArray text) {
    Session* s = toSession(handle);
    if (s == nullptr || s->model == nullptr) { throwState(env, "No model loaded"); return 0; }
    std::lock_guard<std::mutex> lock(s->mu);
    try {
        return static_cast<jint>(tokenize(s->vocab, bytesToString(env, text), true, true).size());
    } catch (const std::exception& e) {
        throwState(env, e.what());
    }
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeContextLength(JNIEnv*, jclass, jlong handle) {
    Session* s = toSession(handle);
    return s == nullptr ? 0 : static_cast<jint>(s->n_ctx);
}

// Runs one completion. Returns stats:
// [promptTokens, reusedTokens, promptMicros, generatedTokens, generationMicros, stopReason]
JNIEXPORT jlongArray JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeGenerate(
        JNIEnv* env, jclass, jlong handle, jbyteArray jprompt, jint maxTokens,
        jfloat temperature, jint topK, jfloat topP, jfloat minP, jfloat repeatPenalty,
        jint repeatLastN, jint seed, jobject listener) {
    Session* s = toSession(handle);
    if (s == nullptr || s->ctx == nullptr) { throwState(env, "No model loaded"); return nullptr; }
    if (listener == nullptr) { throwArg(env, "listener is null"); return nullptr; }

    std::lock_guard<std::mutex> lock(s->mu);
    s->stop.store(false);

    jclass listenerCls = env->GetObjectClass(listener);
    jmethodID onToken = env->GetMethodID(listenerCls, "onToken", "([B)Z");
    env->DeleteLocalRef(listenerCls);
    if (onToken == nullptr) return nullptr;  // NoSuchMethodError pending

    llama_memory_t mem = llama_get_memory(s->ctx);
    int64_t stats[6] = {0, 0, 0, 0, 0, STOP_EOS};

    try {
        const std::string prompt = bytesToString(env, jprompt);
        const std::vector<llama_token> tokens = tokenize(s->vocab, prompt, true, true);
        if (tokens.empty()) { throwArg(env, "Prompt is empty"); return nullptr; }
        if (static_cast<int>(tokens.size()) >= s->n_ctx - 4) {
            throwState(env, "The conversation (" + std::to_string(tokens.size()) +
                            " tokens) does not fit in the context window (" +
                            std::to_string(s->n_ctx) + " tokens). Start a new chat or raise the context length.");
            return nullptr;
        }
        stats[0] = static_cast<int64_t>(tokens.size());

        // ---- Reuse the KV cache for the shared prefix (previous turns) --------------
        size_t common = 0;
        while (common < s->cached.size() && common < tokens.size() && s->cached[common] == tokens[common]) {
            ++common;
        }
        if (common == tokens.size()) --common;  // at least one token must be decoded for logits
        if (common < s->cached.size()) {
            if (!llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(common), -1)) {
                llama_memory_clear(mem, false);
                common = 0;
            }
        }
        s->cached.resize(common);
        stats[1] = static_cast<int64_t>(common);

        // ---- Prompt processing ------------------------------------------------------
        bool abortedInPrompt = false;
        const auto tPrompt = Clock::now();
        for (size_t i = common; i < tokens.size(); i += static_cast<size_t>(s->n_batch)) {
            const int32_t n = static_cast<int32_t>(std::min<size_t>(static_cast<size_t>(s->n_batch), tokens.size() - i));
            llama_batch batch = llama_batch_get_one(const_cast<llama_token*>(tokens.data() + i), n);
            const int32_t rc = llama_decode(s->ctx, batch);
            if (rc == 2 || s->stop.load()) {
                // Aborted mid-prompt: memory holds a partial prompt, start clean next time.
                llama_memory_clear(mem, false);
                s->cached.clear();
                stats[5] = STOP_USER;
                abortedInPrompt = true;
                break;
            }
            if (rc != 0) {
                llama_memory_clear(mem, false);
                s->cached.clear();
                throw std::runtime_error("llama_decode failed while reading the prompt (code " + std::to_string(rc) + ")");
            }
            s->cached.insert(s->cached.end(), tokens.begin() + static_cast<long>(i),
                             tokens.begin() + static_cast<long>(i) + n);
        }
        stats[2] = micros(tPrompt, Clock::now());

        if (!abortedInPrompt) {
            // ---- Sampler chain ------------------------------------------------------
            llama_sampler_chain_params sp = llama_sampler_chain_default_params();
            sp.no_perf = true;
            SamplerPtr chain(llama_sampler_chain_init(sp));
            if (!chain) throw std::runtime_error("Could not create sampler");
            if (repeatPenalty > 1.0f && repeatLastN != 0) {
                llama_sampler_chain_add(chain.get(), llama_sampler_init_penalties(repeatLastN, repeatPenalty, 0.0f, 0.0f));
            }
            if (temperature <= 0.0f) {
                llama_sampler_chain_add(chain.get(), llama_sampler_init_greedy());
            } else {
                if (topK > 0) llama_sampler_chain_add(chain.get(), llama_sampler_init_top_k(topK));
                if (topP > 0.0f && topP < 1.0f) llama_sampler_chain_add(chain.get(), llama_sampler_init_top_p(topP, 1));
                if (minP > 0.0f) llama_sampler_chain_add(chain.get(), llama_sampler_init_min_p(minP, 1));
                llama_sampler_chain_add(chain.get(), llama_sampler_init_temp(temperature));
                const uint32_t useSeed = seed < 0 ? LLAMA_DEFAULT_SEED : static_cast<uint32_t>(seed);
                llama_sampler_chain_add(chain.get(), llama_sampler_init_dist(useSeed));
            }

            // ---- Generation loop -----------------------------------------------------
            Utf8Stream utf8;
            const auto tGen = Clock::now();
            int64_t generated = 0;
            int64_t reason = STOP_MAX_TOKENS;
            bool listenerStopped = false;

            while (generated < maxTokens) {
                if (s->stop.load()) { reason = STOP_USER; break; }
                if (static_cast<int>(s->cached.size()) >= s->n_ctx - 1) { reason = STOP_CONTEXT_FULL; break; }

                const llama_token tok = llama_sampler_sample(chain.get(), s->ctx, -1);
                if (llama_vocab_is_eog(s->vocab, tok)) { reason = STOP_EOS; break; }

                const std::string ready = utf8.push(tokenToPiece(s->vocab, tok));
                if (!ready.empty()) {
                    jbyteArray chunk = stringToBytes(env, ready);
                    if (chunk == nullptr) { reason = STOP_USER; listenerStopped = true; break; }
                    const jboolean keep = env->CallBooleanMethod(listener, onToken, chunk);
                    env->DeleteLocalRef(chunk);
                    if (env->ExceptionCheck()) { listenerStopped = true; reason = STOP_USER; break; }
                    if (keep != JNI_TRUE) { listenerStopped = true; reason = STOP_USER; break; }
                }
                ++generated;

                llama_token next = tok;
                llama_batch batch = llama_batch_get_one(&next, 1);
                const int32_t rc = llama_decode(s->ctx, batch);
                if (rc == 2) {
                    // Aborted: the sampled token was not added. KV still matches s->cached.
                    reason = STOP_USER;
                    break;
                }
                if (rc != 0) {
                    llama_memory_clear(mem, false);
                    s->cached.clear();
                    throw std::runtime_error("llama_decode failed during generation (code " + std::to_string(rc) + ")");
                }
                s->cached.push_back(tok);
            }

            if (!listenerStopped && !env->ExceptionCheck()) {
                const std::string rest = utf8.flush();
                if (!rest.empty()) {
                    jbyteArray chunk = stringToBytes(env, rest);
                    if (chunk != nullptr) {
                        env->CallBooleanMethod(listener, onToken, chunk);
                        env->DeleteLocalRef(chunk);
                    }
                }
            }
            stats[3] = generated;
            stats[4] = micros(tGen, Clock::now());
            stats[5] = reason;
        }
    } catch (const std::bad_alloc&) {
        llama_memory_clear(mem, false);
        s->cached.clear();
        throwJava(env, "java/lang/OutOfMemoryError", "Out of memory during inference");
        return nullptr;
    } catch (const std::exception& e) {
        throwState(env, e.what());
        return nullptr;
    }

    s->stop.store(false);
    if (env->ExceptionCheck()) return nullptr;  // exception thrown by the Kotlin listener
    jlongArray out = env->NewLongArray(6);
    if (out == nullptr) return nullptr;
    env->SetLongArrayRegion(out, 0, 6, reinterpret_cast<const jlong*>(stats));
    return out;
}

// Loads only the vocabulary and metadata (no weights) to validate an imported file
// with llama.cpp itself. Returns flattened key/value pairs like nativeModelInfo.
JNIEXPORT jobjectArray JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeValidateModel(JNIEnv* env, jclass, jstring jpath) {
    const std::string path = jstringToStd(env, jpath);
    llama_model_params mparams = llama_model_default_params();
    mparams.vocab_only = true;
    mparams.use_mmap = true;
    mparams.n_gpu_layers = 0;
    llama_model* model = nullptr;
    try {
        model = llama_model_load_from_file(path.c_str(), mparams);
    } catch (const std::exception& e) {
        throwState(env, std::string("Validation failed: ") + e.what());
        return nullptr;
    }
    if (model == nullptr) {
        throwState(env, "llama.cpp rejected this file. It is not a supported GGUF language model, "
                        "or it is corrupted or truncated.");
        return nullptr;
    }
    const char* tmpl = llama_model_chat_template(model, nullptr);
    const std::vector<std::pair<std::string, std::string>> kv = {
        {"architecture", metaString(model, "general.architecture")},
        {"name", metaString(model, "general.name")},
        {"n_ctx_train", std::to_string(llama_model_n_ctx_train(model))},
        {"has_chat_template", tmpl != nullptr ? "true" : "false"},
        {"has_encoder", llama_model_has_encoder(model) ? "true" : "false"},
    };
    llama_model_free(model);

    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(kv.size() * 2), strCls, nullptr);
    env->DeleteLocalRef(strCls);
    if (arr == nullptr) return nullptr;
    jsize i = 0;
    for (const auto& p : kv) {
        std::string v;
        for (char c : p.second) v += (static_cast<unsigned char>(c) < 0x80 && c != '\0') ? c : '?';
        jstring key = env->NewStringUTF(p.first.c_str());
        jstring val = env->NewStringUTF(v.c_str());
        env->SetObjectArrayElement(arr, i++, key);
        env->SetObjectArrayElement(arr, i++, val);
        env->DeleteLocalRef(key);
        env->DeleteLocalRef(val);
    }
    return arr;
}

}  // extern "C"
