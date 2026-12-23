#include "mock_imu.h"

#include <atomic>
#include <chrono>
#include <cmath>
#include <thread>

namespace spatialdex {

static std::atomic<bool> g_mock_running{false};
static std::thread g_mock_thread;
static MockPoseCallback g_mock_cb = nullptr;

static void mock_loop() {
    using clock = std::chrono::steady_clock;
    auto start = clock::now();
    const double hz = 120.0;
    const auto period = std::chrono::duration<double>(1.0 / hz);
    while (g_mock_running.load()) {
        auto now = clock::now();
        double t = std::chrono::duration<double>(now - start).count();
        float yaw = static_cast<float>(15.0 * std::sin(t * 0.7));
        float pitch = static_cast<float>(10.0 * std::sin(t * 0.5));
        float roll = static_cast<float>(5.0 * std::sin(t * 0.9));
        const double rd = roll * M_PI / 180.0;
        const double pd = pitch * M_PI / 180.0;
        const double yd = yaw * M_PI / 180.0;
        const double cr = std::cos(rd * 0.5), sr = std::sin(rd * 0.5);
        const double cp = std::cos(pd * 0.5), sp = std::sin(pd * 0.5);
        const double cy = std::cos(yd * 0.5), sy = std::sin(yd * 0.5);
        float data[7] = {
            roll, pitch, yaw,
            static_cast<float>(cr * cp * cy + sr * sp * sy),
            static_cast<float>(sr * cp * cy - cr * sp * sy),
            static_cast<float>(cr * sp * cy + sr * cp * sy),
            static_cast<float>(cr * cp * sy - sr * sp * cy),
        };
        auto ts = std::chrono::duration_cast<std::chrono::nanoseconds>(
                      std::chrono::steady_clock::now().time_since_epoch())
                      .count();
        if (g_mock_cb) g_mock_cb(data, static_cast<uint64_t>(ts));
        std::this_thread::sleep_until(now + std::chrono::duration_cast<clock::duration>(period));
    }
}

void mock_imu_start(MockPoseCallback cb) {
    if (g_mock_running.exchange(true)) return;
    g_mock_cb = cb;
    g_mock_thread = std::thread(mock_loop);
}

void mock_imu_stop() {
    if (!g_mock_running.exchange(false)) return;
    if (g_mock_thread.joinable()) g_mock_thread.join();
    g_mock_cb = nullptr;
}

}  // namespace spatialdex