#include <jni.h>
#include <string>
#include <android/log.h>
#include <cstdarg>
#include <cstring>

// Optional tun2socks headers; when unavailable, we provide stubs.
#if HAVE_TUN2SOCKS
#include "tun2socks/tun2socks.h"
#else
typedef struct {
    int tun_fd;
    const char* socks_server;
    int socks_port;
    bool enable_udp;
    const char* dns_servers;
    int verbose;
} tun2socks_options;
static inline int tun2socks_start(const tun2socks_options*, void(*)(), void(*)(), void(*)(const char*)) { return -1; }
static inline void tun2socks_stop() {}
static inline bool tun2socks_is_running() { return false; }
#endif

#define TAG "Tun2SocksJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// Global variables
static JavaVM *gJavaVM = nullptr;
static jobject gJniCallback = nullptr;

// Function to call back to Java
static void callJavaMethod(const char *methodName, const char *methodSig, ...) {
    if (gJniCallback == nullptr) return;

    JNIEnv *env;
    if (gJavaVM->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        gJavaVM->AttachCurrentThread(&env, nullptr);
    }

    jclass callbackClass = env->GetObjectClass(gJniCallback);
    jmethodID methodID = env->GetMethodID(callbackClass, methodName, methodSig);

    if (methodID != nullptr) {
        va_list args;
        va_start(args, methodSig);

        if (strstr(methodSig, "Ljava/lang/String;") != nullptr) {
            const char *message = va_arg(args, const char*);
            jstring jMessage = env->NewStringUTF(message);
            env->CallVoidMethod(gJniCallback, methodID, jMessage);
            env->DeleteLocalRef(jMessage);
        } else {
            env->CallVoidMethod(gJniCallback, methodID);
        }

        va_end(args);
    }

    env->DeleteLocalRef(callbackClass);
}

// Callback from tun2socks
static void on_tun2socks_started() {
    callJavaMethod("onTun2SocksStarted", "()V");
}

static void on_tun2socks_stopped() {
    callJavaMethod("onTun2SocksStopped", "()V");
}

static void on_tun2socks_error(const char *message) {
    callJavaMethod("onTun2SocksError", "(Ljava/lang/String;)V", message);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_wireguardsocksvpn_Tun2SocksController_startTun2Socks(
        JNIEnv *env,
        jobject /* this */,
        jint tunFd,
        jstring socksServer,
        jint socksPort,
        jboolean isUdpEnabled,
        jstring dnsServers
) {
    const char *server = env->GetStringUTFChars(socksServer, nullptr);
    const char *dns = env->GetStringUTFChars(dnsServers, nullptr);

    tun2socks_options options{};
    options.tun_fd = tunFd;
    options.socks_server = server;
    options.socks_port = static_cast<int>(socksPort);
    options.enable_udp = (isUdpEnabled == JNI_TRUE);
    options.dns_servers = dns;
    options.verbose = 1;

    int result = tun2socks_start(&options, on_tun2socks_started, on_tun2socks_stopped, on_tun2socks_error);

    env->ReleaseStringUTFChars(socksServer, server);
    env->ReleaseStringUTFChars(dnsServers, dns);

    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_wireguardsocksvpn_Tun2SocksController_stopTun2Socks(
        JNIEnv * /* env */,
        jobject /* this */
) {
    tun2socks_stop();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_wireguardsocksvpn_Tun2SocksController_isRunning(
        JNIEnv * /* env */,
        jobject /* this */
) {
    return tun2socks_is_running() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_wireguardsocksvpn_Tun2SocksController_setJniCallback(
        JNIEnv *env,
        jobject /* this */,
        jobject callback
) {
    if (gJniCallback != nullptr) {
        env->DeleteGlobalRef(gJniCallback);
    }

    if (callback != nullptr) {
        gJniCallback = env->NewGlobalRef(callback);
    } else {
        gJniCallback = nullptr;
    }
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void * /* reserved */) {
    gJavaVM = vm;
    return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM *vm, void * /* reserved */) {
    if (gJniCallback != nullptr) {
        JNIEnv *env;
        vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        env->DeleteGlobalRef(gJniCallback);
        gJniCallback = nullptr;
    }
}
