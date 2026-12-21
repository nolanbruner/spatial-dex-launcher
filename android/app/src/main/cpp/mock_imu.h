#pragma once

#include <cstdint>

namespace spatialdex {

using MockPoseCallback = void (*)(const float data[7], uint64_t timestampNs);

void mock_imu_start(MockPoseCallback cb);
void mock_imu_stop();

}  // namespace spatialdex