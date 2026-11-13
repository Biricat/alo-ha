// The JNI side of LlamaNative (core/src/jvmSharedMain): one model and context per handle, one answer at a time.
#include <jni.h>
#include <string>
#include <vector>
#include "llama.h"

namespace {
struct Session {
    llama_model *model;
    llama_context *ctx;
    int n_ctx;
    // What the context holds now: the next prompt reuses its common beginning (the fixed instructions), so each post
    // costs only its own tokens.
    std::vector<llama_token> held;
};

std::string utf8(JNIEnv *env, jstring s) {
    if (!s) return {};
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

// Java's modified UTF-8 can't take every byte sequence; build the string from bytes through String(byte[], UTF-8).
jstring jstr(JNIEnv *env, const std::string &s) {
    jbyteArray bytes = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(bytes, 0, (jsize) s.size(), (const jbyte *) s.data());
    jclass cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    return (jstring) env->NewObject(cls, ctor, bytes, env->NewStringUTF("UTF-8"));
}
}

extern "C" {

JNIEXPORT jlong JNICALL Java_app_marumaru_LlamaNative_load(JNIEnv *env, jobject, jstring path, jint threads, jint n_ctx) {
    static bool started = false;
    if (!started) { llama_backend_init(); started = true; }
    llama_model_params mp = llama_model_default_params();
    llama_model *model = llama_model_load_from_file(utf8(env, path).c_str(), mp);
    if (!model) return 0;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = n_ctx;
    cp.n_batch = n_ctx;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); return 0; }
    return (jlong) new Session{model, ctx, n_ctx};
}

JNIEXPORT void JNICALL Java_app_marumaru_LlamaNative_free(JNIEnv *, jobject, jlong h) {
    auto *s = (Session *) h;
    if (!s) return;
    llama_free(s->ctx);
    llama_model_free(s->model);
    delete s;
}

// The model's answer to [system] + [user] in its own chat template; [grammar] (GBNF, may be empty) shapes the answer.
// [prefill] starts the answer (an empty <think></think> turns thinking off on models that think first).
JNIEXPORT jstring JNICALL Java_app_marumaru_LlamaNative_answer(JNIEnv *env, jobject, jlong h, jstring system, jstring user, jstring prefill, jstring grammar, jint max_tokens) {
    auto *s = (Session *) h;
    if (!s) return nullptr;
    const llama_vocab *vocab = llama_model_get_vocab(s->model);
    std::string sys = utf8(env, system), usr = utf8(env, user), gram = utf8(env, grammar);

    llama_chat_message msgs[2] = {{"system", sys.c_str()}, {"user", usr.c_str()}};
    const char *tmpl = llama_model_chat_template(s->model, nullptr);
    std::vector<char> buf(sys.size() + usr.size() + 1024);
    int n = llama_chat_apply_template(tmpl, msgs, 2, true, buf.data(), (int) buf.size());
    if (n > (int) buf.size()) { buf.resize(n); n = llama_chat_apply_template(tmpl, msgs, 2, true, buf.data(), (int) buf.size()); }
    if (n < 0) return nullptr;
    std::string prompt(buf.data(), n);
    prompt += utf8(env, prefill);

    int count = -llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), nullptr, 0, true, true);
    if (count <= 0 || count + max_tokens > s->n_ctx) return nullptr;
    std::vector<llama_token> tokens(count);
    llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), tokens.data(), count, true, true);

    // Keep what the last prompt shared with this one; drop the rest (the last post and its answer).
    size_t common = 0;
    while (common < s->held.size() && common < tokens.size() - 1 && s->held[common] == tokens[common]) common++;
    llama_memory_t mem = llama_get_memory(s->ctx);
    if (!llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) { llama_memory_clear(mem, true); common = 0; }
    s->held.assign(tokens.begin(), tokens.end());

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!gram.empty()) llama_sampler_chain_add(smpl, llama_sampler_init_grammar(vocab, gram.c_str(), "root"));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.2f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string out;
    llama_batch batch = llama_batch_get_one(tokens.data() + common, (int) (tokens.size() - common));
    llama_token next;
    for (int i = 0; i < max_tokens; i++) {
        if (llama_decode(s->ctx, batch) != 0) break;
        next = llama_sampler_sample(smpl, s->ctx, -1);
        if (llama_vocab_is_eog(vocab, next)) break;
        s->held.push_back(next);
        char piece[256];
        int len = llama_token_to_piece(vocab, next, piece, sizeof(piece), 0, false);
        if (len > 0) out.append(piece, len);
        batch = llama_batch_get_one(&next, 1);
    }
    llama_sampler_free(smpl);
    return jstr(env, out);
}

}
