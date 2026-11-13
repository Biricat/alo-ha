// The JNI side of LlamaNative (core/src/jvmSharedMain): an embedding model and its context per handle, one batch at a time.
#include <jni.h>
#include <string>
#include <vector>
#include <cmath>
#include "llama.h"
#ifdef __ANDROID__
#include <sys/resource.h>
#include <unistd.h>
#endif

namespace {
// Background priority for this thread; threads llama.cpp starts from it inherit it, so the screen always comes first.
void background() {
#ifdef __ANDROID__
    setpriority(PRIO_PROCESS, gettid(), 10);
#endif
}

struct Session {
    llama_model *model;
    llama_context *ctx;
    int n_ctx;
};

std::string utf8(JNIEnv *env, jstring s) {
    if (!s) return {};
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

}

extern "C" {

JNIEXPORT void JNICALL Java_app_marumaru_LlamaNative_free(JNIEnv *, jobject, jlong h) {
    auto *s = (Session *) h;
    if (!s) return;
    llama_free(s->ctx);
    llama_model_free(s->model);
    delete s;
}

// ---------- embeddings: a meaning vector per text, in one pass (no text is generated) ----------

JNIEXPORT jlong JNICALL Java_app_marumaru_LlamaNative_loadEmbedder(JNIEnv *env, jobject, jstring path, jint threads, jint n_ctx, jint n_seq) {
    static bool started = false;
    if (!started) { llama_backend_init(); started = true; }
    background();
    llama_model_params mp = llama_model_default_params();
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;
    mp.use_extra_bufts = false;
    llama_model *model = llama_model_load_from_file(utf8(env, path).c_str(), mp);
    if (!model) return 0;
    llama_context_params cp = llama_context_default_params();
    cp.embeddings = true;
    cp.n_ctx = n_ctx;
    cp.n_batch = n_ctx;
    cp.n_ubatch = n_ctx; // models that read both ways need each text in one micro-batch
    cp.n_seq_max = n_seq;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); return 0; }
    return (jlong) new Session{model, ctx, n_ctx};
}

// One L2-normalised vector per text (row-major, n_embd floats each); null when it couldn't. Texts are cut to fit.
JNIEXPORT jfloatArray JNICALL Java_app_marumaru_LlamaNative_embed(JNIEnv *env, jobject, jlong h, jobjectArray texts) {
    auto *s = (Session *) h;
    if (!s) return nullptr;
    background();
    const llama_vocab *vocab = llama_model_get_vocab(s->model);
    const int n = env->GetArrayLength(texts);
    const int n_embd = llama_model_n_embd(s->model);
    if (n <= 0) return nullptr;
    const int per = s->n_ctx / n;
    std::vector<std::vector<llama_token>> toks(n);
    int total = 0;
    for (int i = 0; i < n; i++) {
        std::string t = utf8(env, (jstring) env->GetObjectArrayElement(texts, i));
        int c = -llama_tokenize(vocab, t.c_str(), (int) t.size(), nullptr, 0, true, true);
        if (c <= 0) c = 1;
        toks[i].resize(c);
        llama_tokenize(vocab, t.c_str(), (int) t.size(), toks[i].data(), c, true, true);
        if ((int) toks[i].size() > per) toks[i].resize(per);
        total += (int) toks[i].size();
    }
    llama_batch batch = llama_batch_init(total, 0, 1);
    for (int i = 0; i < n; i++) {
        for (size_t j = 0; j < toks[i].size(); j++) {
            int k = batch.n_tokens++;
            batch.token[k] = toks[i][j];
            batch.pos[k] = (llama_pos) j;
            batch.n_seq_id[k] = 1;
            batch.seq_id[k][0] = i;
            batch.logits[k] = true;
        }
    }
    llama_memory_clear(llama_get_memory(s->ctx), true);
    bool encoder = llama_model_has_encoder(s->model) && !llama_model_has_decoder(s->model);
    int rc = encoder ? llama_encode(s->ctx, batch) : llama_decode(s->ctx, batch);
    jfloatArray out = nullptr;
    if (rc == 0) {
        std::vector<float> all((size_t) n * n_embd);
        bool ok = true;
        for (int i = 0; i < n && ok; i++) {
            const float *e = llama_get_embeddings_seq(s->ctx, i);
            if (!e) { ok = false; break; }
            double norm = 0;
            for (int d = 0; d < n_embd; d++) norm += (double) e[d] * e[d];
            norm = norm > 0 ? 1.0 / sqrt(norm) : 0;
            for (int d = 0; d < n_embd; d++) all[(size_t) i * n_embd + d] = (float) (e[d] * norm);
        }
        if (ok) {
            out = env->NewFloatArray((jsize) all.size());
            env->SetFloatArrayRegion(out, 0, (jsize) all.size(), all.data());
        }
    }
    llama_batch_free(batch);
    return out;
}

}
