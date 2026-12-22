#include <jni.h>
#include <string>
#include <cstring>
#include <vector>
#include <android/log.h>
#include "llama.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "NovaLLM", __VA_ARGS__)
static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;

extern "C" JNIEXPORT jboolean JNICALL
Java_com_nova_agent_LocalModel_nativeLoad(JNIEnv *env, jobject, jstring path_) {
    const char *path = env->GetStringUTFChars(path_, nullptr);
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0; // CPU-first for broad Snapdragon compatibility.
    g_model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(path_, path);
    if (!g_model) { LOGE("Model load failed"); return JNI_FALSE; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 2048;
    cp.n_threads = 4;
    cp.n_threads_batch = 4;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) { llama_model_free(g_model); g_model = nullptr; return JNI_FALSE; }
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nova_agent_LocalModel_nativeGenerate(JNIEnv *env, jobject, jstring prompt_, jint maxTokens) {
    if (!g_ctx || !g_model) return env->NewStringUTF("The local model is not loaded yet.");
    const char *prompt = env->GetStringUTFChars(prompt_, nullptr);
    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    int n = llama_tokenize(vocab, prompt, (int)strlen(prompt), nullptr, 0, true, true);
    std::vector<llama_token> tokens(n < 0 ? -n : n);
    n = llama_tokenize(vocab, prompt, (int)strlen(prompt), tokens.data(), (int)tokens.size(), true, true);
    env->ReleaseStringUTFChars(prompt_, prompt);
    if (n < 0) return env->NewStringUTF("Could not tokenize the prompt.");
    tokens.resize(n);
    if (tokens.empty() || tokens.size() > 1800) return env->NewStringUTF("Prompt is too long for this phone-sized model context. Please shorten it.");
    llama_memory_clear(llama_get_memory(g_ctx), true);
    llama_batch batch = llama_batch_init((int)tokens.size(), 0, 1);
    for (int i = 0; i < (int)tokens.size(); ++i) { batch.token[i] = tokens[i]; batch.pos[i] = i; batch.n_seq_id[i] = 1; batch.seq_id[i][0] = 0; batch.logits[i] = (i == (int)tokens.size() - 1); }
    batch.n_tokens = (int)tokens.size();
    if (llama_decode(g_ctx, batch) != 0) { llama_batch_free(batch); return env->NewStringUTF("The model could not process this prompt."); }
    llama_sampler *sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.90f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    std::string out;
    int pos = batch.n_tokens;
    for (int i = 0; i < maxTokens; ++i) {
        llama_token t = llama_sampler_sample(sampler, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, t)) break;
        char piece[256];
        int len = llama_token_to_piece(vocab, t, piece, sizeof(piece), 0, true);
        if (len > 0) out.append(piece, len);
        llama_batch next = llama_batch_init(1, 0, 1);
        next.token[0] = t; next.pos[0] = pos++; next.n_seq_id[0] = 1; next.seq_id[0][0] = 0; next.logits[0] = true; next.n_tokens = 1;
        if (llama_decode(g_ctx, next) != 0) { llama_batch_free(next); break; }
        llama_batch_free(next);
    }
    llama_sampler_free(sampler);
    llama_batch_free(batch);
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_nova_agent_LocalModel_nativeRelease(JNIEnv *, jobject) {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}
