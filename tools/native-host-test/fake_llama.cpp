// HOST TEST ONLY: a deterministic fake of the llama.cpp functions the bridge calls.
// It produces scripted text, NOT model output. It exists to exercise the JNI plumbing
// (signatures, UTF-8 streaming, KV prefix reuse, cancellation, cleanup) on a PC.
#include "llama.h"
#include <jni.h>
#include <atomic>
#include <cstdio>
#include <cstring>
#include <string>
#include <thread>
#include <chrono>
#include <vector>

namespace {
const llama_token BOS = 1, EOS = 2, BYTE0 = 100;
// Reply contains a 4-byte emoji and Devanagari so code points are split across tokens.
const std::string kReply = "Hello \xF0\x9F\x91\x8B \xE0\xA4\xA8\xE0\xA4\xAE\xE0\xA4\xB8\xE0\xA5\x8D\xE0\xA4\xA4\xE0\xA5\x87!";
std::atomic<int> g_live{0};
std::atomic<long> g_decoded{0};
std::atomic<int> g_slow_ms{0};
}

struct llama_vocab { int dummy = 0; };
struct llama_model { llama_vocab vocab; };
struct llama_memory_i { std::vector<llama_token> tokens; };
struct llama_context { llama_context_params p; llama_memory_i mem; };
struct llama_sampler { size_t index = 0; bool chain = false; };

static llama_sampler* g_current_chain = nullptr;

void llama_backend_init(void) {}
void llama_log_set(ggml_log_callback, void*) {}
const char* llama_print_system_info(void) { return "FAKE HOST BACKEND"; }
llama_model_params llama_model_default_params(void) { return llama_model_params{0, nullptr, nullptr, false, true, false, false}; }
llama_context_params llama_context_default_params(void) { return llama_context_params{512, 512, 512, 1, 4, 4, nullptr, nullptr, true}; }
llama_sampler_chain_params llama_sampler_chain_default_params(void) { return {false}; }

llama_model* llama_model_load_from_file(const char* path, llama_model_params p) {
    if (std::strstr(path, "fail") != nullptr) return nullptr;
    FILE* f = std::fopen(path, "rb"); if (!f) return nullptr; std::fclose(f);
    if (p.progress_callback) { if (!p.progress_callback(0.5f, p.progress_callback_user_data)) return nullptr;
                               if (!p.progress_callback(1.0f, p.progress_callback_user_data)) return nullptr; }
    g_live++; return new llama_model();
}
void llama_model_free(llama_model* m) { if (m) { g_live--; delete m; } }
llama_context* llama_init_from_model(llama_model*, llama_context_params p) { g_live++; auto* c = new llama_context(); c->p = p; return c; }
void llama_free(llama_context* c) { if (c) { g_live--; delete c; } }
uint32_t llama_n_ctx(const llama_context* c) { return c->p.n_ctx; }
uint32_t llama_n_batch(const llama_context* c) { return c->p.n_batch; }
const llama_vocab* llama_model_get_vocab(const llama_model* m) { return &m->vocab; }
bool llama_model_has_encoder(const llama_model*) { return false; }
int32_t llama_model_desc(const llama_model*, char* buf, size_t n) { return std::snprintf(buf, n, "fake 1B Q4_K_M"); }
uint64_t llama_model_size(const llama_model*) { return 123456789ULL; }
uint64_t llama_model_n_params(const llama_model*) { return 1000000000ULL; }
int32_t llama_model_n_ctx_train(const llama_model*) { return 32768; }
int32_t llama_model_meta_val_str(const llama_model*, const char* key, char* buf, size_t n) {
    if (std::strcmp(key, "general.architecture") == 0) return std::snprintf(buf, n, "qwen3");
    if (std::strcmp(key, "general.name") == 0) return std::snprintf(buf, n, "Fake \xF0\x9F\x98\x80 Model");
    return -1;
}
const char* llama_model_chat_template(const llama_model*, const char*) { return "{{ <|im_start|> }}"; }
int32_t llama_chat_apply_template(const char*, const llama_chat_message* chat, size_t n, bool add_ass, char* buf, int32_t len) {
    std::string out;
    for (size_t i = 0; i < n; ++i) out += std::string("<|im_start|>") + chat[i].role + "\n" + chat[i].content + "<|im_end|>\n";
    if (add_ass) out += "<|im_start|>assistant\n";
    if (buf && len > 0) std::strncpy(buf, out.c_str(), static_cast<size_t>(len));
    return static_cast<int32_t>(out.size());
}
int32_t llama_vocab_n_tokens(const llama_vocab*) { return 356; }
bool llama_vocab_is_eog(const llama_vocab*, llama_token t) { return t == EOS; }
int32_t llama_tokenize(const llama_vocab*, const char* text, int32_t len, llama_token* out, int32_t max, bool add_special, bool) {
    const int32_t need = len + (add_special ? 1 : 0);
    if (need > max) return -need;
    int32_t k = 0;
    if (add_special) out[k++] = BOS;
    for (int32_t i = 0; i < len; ++i) out[k++] = BYTE0 + static_cast<unsigned char>(text[i]);
    return k;
}
int32_t llama_token_to_piece(const llama_vocab*, llama_token t, char* buf, int32_t len, int32_t, bool) {
    if (t < BYTE0) return 0;
    if (len < 1) return -1;
    buf[0] = static_cast<char>(t - BYTE0); return 1;
}
llama_batch llama_batch_get_one(llama_token* tokens, int32_t n) { llama_batch b{}; b.token = tokens; b.n_tokens = n; return b; }
int32_t llama_decode(llama_context* c, llama_batch b) {
    if (g_slow_ms > 0) std::this_thread::sleep_for(std::chrono::milliseconds(g_slow_ms.load()));
    if (c->p.abort_callback && c->p.abort_callback(c->p.abort_callback_data)) return 2;
    if (static_cast<uint32_t>(c->mem.tokens.size() + b.n_tokens) > c->p.n_ctx) return 1;
    c->mem.tokens.insert(c->mem.tokens.end(), b.token, b.token + b.n_tokens);
    g_decoded += b.n_tokens; return 0;
}
llama_memory_t llama_get_memory(const llama_context* c) { return const_cast<llama_memory_i*>(&c->mem); }
void llama_memory_clear(llama_memory_t m, bool) { m->tokens.clear(); }
bool llama_memory_seq_rm(llama_memory_t m, llama_seq_id, llama_pos p0, llama_pos) {
    if (p0 < 0) p0 = 0;
    if (static_cast<size_t>(p0) < m->tokens.size()) m->tokens.resize(static_cast<size_t>(p0));
    return true;
}
llama_sampler* llama_sampler_chain_init(llama_sampler_chain_params) { g_live++; auto* s = new llama_sampler(); s->chain = true; g_current_chain = s; return s; }
void llama_sampler_chain_add(llama_sampler*, llama_sampler* s) { delete s; }  // fake chain owns nothing
llama_sampler* llama_sampler_init_greedy(void) { return new llama_sampler(); }
llama_sampler* llama_sampler_init_dist(uint32_t) { return new llama_sampler(); }
llama_sampler* llama_sampler_init_top_k(int32_t) { return new llama_sampler(); }
llama_sampler* llama_sampler_init_top_p(float, size_t) { return new llama_sampler(); }
llama_sampler* llama_sampler_init_min_p(float, size_t) { return new llama_sampler(); }
llama_sampler* llama_sampler_init_temp(float) { return new llama_sampler(); }
llama_sampler* llama_sampler_init_penalties(int32_t, float, float, float) { return new llama_sampler(); }
llama_token llama_sampler_sample(llama_sampler* s, llama_context*, int32_t) {
    if (s->index >= kReply.size()) return EOS;
    return BYTE0 + static_cast<unsigned char>(kReply[s->index++]);
}
void llama_sampler_free(llama_sampler* s) { if (s) { if (s->chain) g_live--; delete s; } }

extern "C" {
JNIEXPORT jint JNICALL Java_HostProbe_liveObjects(JNIEnv*, jclass) { return g_live.load(); }
JNIEXPORT jlong JNICALL Java_HostProbe_decodedTokens(JNIEnv*, jclass) { return g_decoded.load(); }
JNIEXPORT void JNICALL Java_HostProbe_setDecodeDelayMs(JNIEnv*, jclass, jint ms) { g_slow_ms = ms; }
}
