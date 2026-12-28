#include <jni.h>
#include <android/log.h>
#include <chrono>
#include <cstring>
#include <mutex>

#include "pose_snapshot.h"
#include "thread_priority.h"

#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
#include "mock_imu.h"
#else
#include "viture_device.h"
#include "viture_glasses_provider.h"
#include "viture_protocol_public.h"
#include "viture_version.h"
#endif

#define LOG_TAG "VitureJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

spatialdex::PoseStore g_pose;

#if defined(USE_MOCK_IMU) && USE_MOCK_IMU

void on_mock_pose(const float data[7], uint64_t ts) {
    g_pose.update(data, ts);
}

#else

static XRDeviceProviderHandle g_handle = nullptr;
static std::mutex g_handle_mu;

void on_imu_pose(float* data, uint64_t ts) {
    if (ts == 0) {
        ts = static_cast<uint64_t>(
            std::chrono::duration_cast<std::chrono::nanoseconds>(
                std::chrono::steady_clock::now().time_since_epoch())
                .count());
    }
    g_pose.update(data, ts);
}

static void on_state(int id, int value) {
    if (id == VITURE_CALLBACK_ID_BRIGHTNESS) {
        LOGI("brightness report %d", value);
    }
}

#endif

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeSdkLabel(JNIEnv* env, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return env->NewStringUTF("mock-imu");
#else
    return env->NewStringUTF(VITURE_VERSION_STRING);
#endif
}

static void destroy_handle_locked() {
#if !(defined(USE_MOCK_IMU) && USE_MOCK_IMU)
    if (!g_handle) return;
    // CommandMonitor aborts with "Pure virtual function called!" if destroy races
    // ahead of stop/shutdown. Always tear down in order, then destroy.
    xr_device_provider_close_imu(g_handle, VITURE_IMU_MODE_POSE);
    xr_device_provider_stop(g_handle);
    xr_device_provider_shutdown(g_handle);
    xr_device_provider_destroy(g_handle);
    g_handle = nullptr;
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeCreate(JNIEnv*, jclass, jint pid, jint fd) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    (void)pid;
    (void)fd;
    return JNI_TRUE;
#else
    std::lock_guard<std::mutex> lock(g_handle_mu);
    destroy_handle_locked();
    g_handle = xr_device_provider_create(pid, fd);
    if (!g_handle) {
        LOGE("create failed pid=0x%04x fd=%d", pid, fd);
        return JNI_FALSE;
    }
    return JNI_TRUE;
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeInitialize(JNIEnv*, jclass) {
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeSdkInitialize(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
  int r = xr_device_provider_initialize(g_handle, nullptr, nullptr);
    if (r != VITURE_GLASSES_SUCCESS) LOGE("initialize failed %d", r);
    return r;
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeStart(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    spatialdex::mock_imu_start(on_mock_pose);
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
    xr_device_provider_register_state_callback(g_handle, on_state);
    int r = xr_device_provider_start(g_handle);
    if (r == VITURE_GLASSES_SUCCESS) {
        spatialdex::elevate_viture_threads(g_handle);
    }
    return r;
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeOpenImu(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
    xr_device_provider_register_imu_pose_callback(g_handle, on_imu_pose);
    int r = xr_device_provider_open_imu(
        g_handle, VITURE_IMU_MODE_POSE, VITURE_IMU_FREQUENCY_MEDIUM);
    if (r != VITURE_GLASSES_SUCCESS) LOGE("open_imu failed %d", r);
    return r;
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeCloseImu(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
    return xr_device_provider_close_imu(g_handle, VITURE_IMU_MODE_POSE);
#endif
}

JNIEXPORT jfloatArray JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeGetPose(JNIEnv* env, jclass) {
    jfloatArray arr = env->NewFloatArray(8);
    auto snap = g_pose.copy();
    float out[8] = {
        snap.roll, snap.pitch, snap.yaw, snap.qw, snap.qx, snap.qy, snap.qz,
        snap.valid ? 1.f : 0.f,
    };
    env->SetFloatArrayRegion(arr, 0, 8, out);
    return arr;
}

JNIEXPORT jlong JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeGetPoseTimestampNs(JNIEnv*, jclass) {
    return static_cast<jlong>(g_pose.copy().timestampNs);
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeGetBrightness(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return 4;
#else
    if (!g_handle) return -1;
    return xr_device_provider_get_brightness_level(g_handle);
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeSetBrightness(JNIEnv*, jclass, jint level) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    (void)level;
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
    return xr_device_provider_set_brightness_level(g_handle, level);
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeRecenterDof(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
    return xr_device_provider_native_recenter_dof(g_handle);
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeStop(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    spatialdex::mock_imu_stop();
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
    return xr_device_provider_stop(g_handle);
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeShutdown(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return 0;
#else
    if (!g_handle) return VITURE_GLASSES_ERROR_INVALID_PARAM;
    return xr_device_provider_shutdown(g_handle);
#endif
}

JNIEXPORT void JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeDestroy(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    spatialdex::mock_imu_stop();
#else
    std::lock_guard<std::mutex> lock(g_handle_mu);
    destroy_handle_locked();
#endif
}

JNIEXPORT jint JNICALL
Java_com_spatialdex_launcher_device_viture_VitureGlassesBridge_nativeElevateImuThreadPriority(JNIEnv*, jclass) {
#if defined(USE_MOCK_IMU) && USE_MOCK_IMU
    return 0;
#else
    if (!g_handle) return -1;
    return spatialdex::elevate_viture_threads(g_handle);
#endif
}

}  // extern "C"