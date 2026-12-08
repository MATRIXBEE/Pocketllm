#include <jni.h>
#include <string>

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketllm_app_inference_LlamaBridge_nativeBuildId(
        JNIEnv* env,
        jobject /* thiz */) {
    const std::string build_id = "pocketllm-native m1 (stub, no inference)";
    return env->NewStringUTF(build_id.c_str());
}
