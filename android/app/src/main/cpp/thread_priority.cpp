#include <sched.h>
#include <sys/resource.h>
#include <android/log.h>

#ifndef USE_MOCK_IMU
#include "viture_glasses_provider.h"
#endif

#define LOG_TAG "VitureThread"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace spatialdex {

int elevate_viture_threads(void* handle) {
#ifdef USE_MOCK_IMU
    (void)handle;
    return 0;
#else
    auto* h = static_cast<XRDeviceProviderHandle>(handle);
    if (!h) return -1;
    int tids[VITURE_THREAD_ID_COUNT];
    for (int& tid : tids) tid = -1;
    if (xr_device_provider_get_thread_id(h, tids) != 0) {
        LOGW("get_thread_id failed");
        return -1;
    }
    int elevated = 0;
    for (int tid : tids) {
        if (tid <= 0) continue;
        struct sched_param sp{};
        sp.sched_priority = sched_get_priority_max(SCHED_FIFO);
        if (sched_setscheduler(tid, SCHED_FIFO, &sp) == 0) {
            elevated++;
            LOGI("SCHED_FIFO tid=%d prio=%d", tid, sp.sched_priority);
            continue;
        }
        if (setpriority(PRIO_PROCESS, tid, -10) == 0) {
            elevated++;
            LOGI("nice -10 tid=%d", tid);
        } else {
            LOGW("priority boost failed tid=%d", tid);
        }
    }
    return elevated;
#endif
}

}  // namespace spatialdex