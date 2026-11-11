// JNI bridge to Mozilla's Bergamot translator (MPL-2.0), used by app.marumaru.Bergamot.
#include <jni.h>

#include <fstream>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>

#include "translator/parser.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"

using namespace marian::bergamot;

namespace {
BlockingService &service() {
  // Marian aborts the process on errors by default; throwing lets the app show a message instead.
  static bool throws = (marian::setThrowExceptionOnAbort(true), true);
  static BlockingService s{BlockingService::Config{}};
  (void)throws;
  return s;
}

std::string str(JNIEnv *env, jstring s) {
  const char *c = env->GetStringUTFChars(s, nullptr);
  std::string out(c);
  env->ReleaseStringUTFChars(s, c);
  return out;
}

void fail(JNIEnv *env, const char *what) { env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), what); }

using Model = std::shared_ptr<TranslationModel>;
}  // namespace

/// Reads a whole file, aligned the way Bergamot needs (as Firefox passes its models in memory).
AlignedMemory readFile(const std::string &path, size_t alignment) {
  std::ifstream in(path, std::ios::binary | std::ios::ate);
  if (!in) throw std::runtime_error("Can't open " + path);
  size_t n = static_cast<size_t>(in.tellg());
  in.seekg(0);
  AlignedMemory m(n, alignment);
  in.read(m.begin(), static_cast<std::streamsize>(n));
  if (!in) throw std::runtime_error("Can't read " + path);
  return m;
}

extern "C" JNIEXPORT jlong JNICALL Java_app_marumaru_Bergamot_load(JNIEnv *env, jclass, jstring config, jstring model,
                                                                  jstring lex, jstring srcVocab, jstring trgVocab) {
  try {
    service();  // creates marian's loggers, which loading a model writes to
    MemoryBundle bundle;
    bundle.models.push_back(readFile(str(env, model), 256));
    bundle.shortlist = readFile(str(env, lex), 64);
    std::string src = str(env, srcVocab), trg = str(env, trgVocab);
    auto s = std::make_shared<AlignedMemory>(readFile(src, 64));
    bundle.vocabs = {s, src == trg ? s : std::make_shared<AlignedMemory>(readFile(trg, 64))};
    return reinterpret_cast<jlong>(new Model(std::make_shared<TranslationModel>(str(env, config), std::move(bundle))));
  } catch (const std::exception &e) {
    fail(env, e.what());
    return 0;
  }
}

extern "C" JNIEXPORT void JNICALL Java_app_marumaru_Bergamot_free(JNIEnv *, jclass, jlong model) {
  delete reinterpret_cast<Model *>(model);
}

/** Translates each text with [model], or through [second] too when it isn't 0 (pivoting via English). */
extern "C" JNIEXPORT jobjectArray JNICALL Java_app_marumaru_Bergamot_translate(JNIEnv *env, jclass, jlong model, jlong second,
                                                                              jobjectArray texts) {
  try {
    jsize n = env->GetArrayLength(texts);
    std::vector<std::string> in;
    for (jsize i = 0; i < n; i++) {
      auto t = (jstring)env->GetObjectArrayElement(texts, i);
      in.push_back(str(env, t));
      env->DeleteLocalRef(t);
    }
    std::vector<ResponseOptions> options(in.size());
    auto first = *reinterpret_cast<Model *>(model);
    auto out = second ? service().pivotMultiple(first, *reinterpret_cast<Model *>(second), std::move(in), options)
                      : service().translateMultiple(first, std::move(in), options);
    jobjectArray result = env->NewObjectArray(n, env->FindClass("java/lang/String"), nullptr);
    for (jsize i = 0; i < n; i++) {
      jstring s = env->NewStringUTF(out[i].target.text.c_str());
      env->SetObjectArrayElement(result, i, s);
      env->DeleteLocalRef(s);
    }
    return result;
  } catch (const std::exception &e) {
    fail(env, e.what());
    return nullptr;
  }
}
