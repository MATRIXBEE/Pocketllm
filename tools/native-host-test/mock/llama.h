// HOST TEST ONLY. Subset of llama.cpp b6700 include/llama.h, reproduced from the
// declarations verified for the pinned commit 3df2244d. Field order of the param
// structs is not significant here because the fake backend owns both sides.
#pragma once
#include <cstddef>
#include <cstdint>

#define LLAMA_API
#define LLAMA_DEFAULT_SEED 0xFFFFFFFF

enum ggml_log_level { GGML_LOG_LEVEL_NONE = 0, GGML_LOG_LEVEL_DEBUG = 1, GGML_LOG_LEVEL_INFO = 2,
                      GGML_LOG_LEVEL_WARN = 3, GGML_LOG_LEVEL_ERROR = 4, GGML_LOG_LEVEL_CONT = 5 };
typedef void (*ggml_log_callback)(enum ggml_log_level level, const char * text, void * user_data);
typedef bool (*ggml_abort_callback)(void * data);

typedef int32_t llama_token;
typedef int32_t llama_pos;
typedef int32_t llama_seq_id;
struct llama_model; struct llama_context; struct llama_vocab; struct llama_memory_i;
typedef struct llama_memory_i * llama_memory_t;
typedef bool (*llama_progress_callback)(float progress, void * user_data);

typedef struct llama_batch { int32_t n_tokens; llama_token * token; void * embd; llama_pos * pos;
    int32_t * n_seq_id; llama_seq_id ** seq_id; int8_t * logits; } llama_batch;

struct llama_model_params {
    int32_t n_gpu_layers; llama_progress_callback progress_callback; void * progress_callback_user_data;
    bool vocab_only; bool use_mmap; bool use_mlock; bool check_tensors;
};
struct llama_context_params {
    uint32_t n_ctx, n_batch, n_ubatch, n_seq_max; int32_t n_threads, n_threads_batch;
    ggml_abort_callback abort_callback; void * abort_callback_data; bool no_perf;
};
typedef struct llama_chat_message { const char * role; const char * content; } llama_chat_message;
typedef struct llama_sampler_chain_params { bool no_perf; } llama_sampler_chain_params;
struct llama_sampler;

LLAMA_API void llama_backend_init(void);
LLAMA_API void llama_log_set(ggml_log_callback log_callback, void * user_data);
LLAMA_API const char * llama_print_system_info(void);
LLAMA_API struct llama_model_params llama_model_default_params(void);
LLAMA_API struct llama_context_params llama_context_default_params(void);
LLAMA_API struct llama_sampler_chain_params llama_sampler_chain_default_params(void);
LLAMA_API struct llama_model * llama_model_load_from_file(const char * path_model, struct llama_model_params params);
LLAMA_API void llama_model_free(struct llama_model * model);
LLAMA_API struct llama_context * llama_init_from_model(struct llama_model * model, struct llama_context_params params);
LLAMA_API void llama_free(struct llama_context * ctx);
LLAMA_API uint32_t llama_n_ctx(const struct llama_context * ctx);
LLAMA_API uint32_t llama_n_batch(const struct llama_context * ctx);
LLAMA_API const struct llama_vocab * llama_model_get_vocab(const struct llama_model * model);
LLAMA_API bool llama_model_has_encoder(const struct llama_model * model);
LLAMA_API int32_t llama_model_desc(const struct llama_model * model, char * buf, size_t buf_size);
LLAMA_API uint64_t llama_model_size(const struct llama_model * model);
LLAMA_API uint64_t llama_model_n_params(const struct llama_model * model);
LLAMA_API int32_t llama_model_n_ctx_train(const struct llama_model * model);
LLAMA_API int32_t llama_model_meta_val_str(const struct llama_model * model, const char * key, char * buf, size_t buf_size);
LLAMA_API const char * llama_model_chat_template(const struct llama_model * model, const char * name);
LLAMA_API int32_t llama_chat_apply_template(const char * tmpl, const struct llama_chat_message * chat, size_t n_msg, bool add_ass, char * buf, int32_t length);
LLAMA_API int32_t llama_vocab_n_tokens(const struct llama_vocab * vocab);
LLAMA_API bool llama_vocab_is_eog(const struct llama_vocab * vocab, llama_token token);
LLAMA_API int32_t llama_tokenize(const struct llama_vocab * vocab, const char * text, int32_t text_len, llama_token * tokens, int32_t n_tokens_max, bool add_special, bool parse_special);
LLAMA_API int32_t llama_token_to_piece(const struct llama_vocab * vocab, llama_token token, char * buf, int32_t length, int32_t lstrip, bool special);
LLAMA_API struct llama_batch llama_batch_get_one(llama_token * tokens, int32_t n_tokens);
LLAMA_API int32_t llama_decode(struct llama_context * ctx, struct llama_batch batch);
LLAMA_API llama_memory_t llama_get_memory(const struct llama_context * ctx);
LLAMA_API void llama_memory_clear(llama_memory_t mem, bool data);
LLAMA_API bool llama_memory_seq_rm(llama_memory_t mem, llama_seq_id seq_id, llama_pos p0, llama_pos p1);
LLAMA_API struct llama_sampler * llama_sampler_chain_init(struct llama_sampler_chain_params params);
LLAMA_API void llama_sampler_chain_add(struct llama_sampler * chain, struct llama_sampler * smpl);
LLAMA_API struct llama_sampler * llama_sampler_init_greedy(void);
LLAMA_API struct llama_sampler * llama_sampler_init_dist(uint32_t seed);
LLAMA_API struct llama_sampler * llama_sampler_init_top_k(int32_t k);
LLAMA_API struct llama_sampler * llama_sampler_init_top_p(float p, size_t min_keep);
LLAMA_API struct llama_sampler * llama_sampler_init_min_p(float p, size_t min_keep);
LLAMA_API struct llama_sampler * llama_sampler_init_temp(float t);
LLAMA_API struct llama_sampler * llama_sampler_init_penalties(int32_t penalty_last_n, float penalty_repeat, float penalty_freq, float penalty_present);
LLAMA_API llama_token llama_sampler_sample(struct llama_sampler * smpl, struct llama_context * ctx, int32_t idx);
LLAMA_API void llama_sampler_free(struct llama_sampler * smpl);
