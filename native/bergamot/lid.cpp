// fastText language identification (MIT), used by app.marumaru.FastText with Facebook's lid.176.ftz.
#include <jni.h>

#include <sstream>
#include <string>
#include <vector>

#include "fasttext.h"

namespace {
fasttext::FastText *lid = nullptr;

std::string str(JNIEnv *env, jstring s) {
  const char *c = env->GetStringUTFChars(s, nullptr);
  std::string out(c);
  env->ReleaseStringUTFChars(s, c);
  return out;
}
}  // namespace

extern "C" JNIEXPORT void JNICALL Java_app_marumaru_FastText_load(JNIEnv *env, jclass, jstring path) {
  try {
    auto ft = new fasttext::FastText();
    ft->loadModel(str(env, path));
    lid = ft;
  } catch (const std::exception &e) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), e.what());
  }
}

/** "en 0.93": the likeliest language and its probability, or "" when nothing is likely. */
extern "C" JNIEXPORT jstring JNICALL Java_app_marumaru_FastText_identify(JNIEnv *env, jclass, jstring text) {
  if (!lid) return env->NewStringUTF("");
  std::string t = str(env, text);
  for (auto &c : t)
    if (c == '\n' || c == '\r') c = ' ';
  std::istringstream in(t + "\n");
  std::vector<std::pair<fasttext::real, std::string>> out;
  lid->predictLine(in, out, 1, 0.0);
  if (out.empty()) return env->NewStringUTF("");
  std::string label = out[0].second.substr(out[0].second.rfind('_') + 1);
  return env->NewStringUTF((label + " " + std::to_string(out[0].first)).c_str());
}
