#pragma once
#include "point_cloud.hpp"

namespace capture {

// Returns a synthetic cube point cloud (8 corners + edge midpoints) with a fresh
// run ID and timestamp. Used to validate the AWS -> notification -> dashboard ->
// retrieval path before image reconstruction is reliable (architecture Section 1).
PointCloud sampleCube();

} // namespace capture
