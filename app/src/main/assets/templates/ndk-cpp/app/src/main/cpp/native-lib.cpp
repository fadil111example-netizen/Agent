#include <jni.h>
#include <string>

extern "C" JNIEXPORT jstring JNICALL
Java___JNI___MainActivity_message(JNIEnv *env, jobject) {
    std::string text = "Halo dari C++";
    return env->NewStringUTF(text.c_str());
}
