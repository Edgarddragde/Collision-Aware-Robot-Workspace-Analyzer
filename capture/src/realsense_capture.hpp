#pragma once
#include "point_cloud.hpp"

namespace capture {

// Capture one depth frame in the RealSense depth-camera coordinate system, in metres.
PointCloud captureRealSense();

}
