#pragma once

#include <atomic>
#include <cmath>
#include <cstdint>
#include <mutex>

namespace spatialdex {

struct PoseSnapshot {
    float roll{0.f};
    float pitch{0.f};
    float yaw{0.f};
    float qw{1.f};
    float qx{0.f};
    float qy{0.f};
    float qz{0.f};
    uint64_t timestampNs{0};
    bool valid{false};
};

class PoseStore {
public:
    void update(const float data[7], uint64_t timestampNs) {
        PoseSnapshot snap;
        snap.roll = data[0];
        snap.pitch = data[1];
        snap.yaw = data[2];
        snap.qw = data[3];
        snap.qx = data[4];
        snap.qy = data[5];
        snap.qz = data[6];
        snap.timestampNs = timestampNs;
        if (std::isfinite(snap.roll) && std::isfinite(snap.pitch) && std::isfinite(snap.yaw)) {
            snap.valid = true;
        }
        std::lock_guard<std::mutex> lock(mutex_);
        latest_ = snap;
    }

    PoseSnapshot copy() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return latest_;
    }

private:
    mutable std::mutex mutex_;
    PoseSnapshot latest_{};
};

}  // namespace spatialdex