#include "sample_cloud.hpp"
#include "run_id.hpp"

namespace capture {

PointCloud sampleCube() {
    PointCloud cloud;
    cloud.runId = makeRunId();
    cloud.capturedAt = isoTimestampUtc();

    // Unit cube from (0,0,0) to (1,1,1): 8 corners.
    for (int xi = 0; xi <= 1; ++xi) {
        for (int yi = 0; yi <= 1; ++yi) {
            for (int zi = 0; zi <= 1; ++zi) {
                cloud.points.push_back({static_cast<float>(xi),
                                        static_cast<float>(yi),
                                        static_cast<float>(zi)});
            }
        }
    }
    return cloud;
}

} // namespace capture
