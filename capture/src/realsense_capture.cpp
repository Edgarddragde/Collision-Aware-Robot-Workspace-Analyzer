#include "realsense_capture.hpp"
#include "run_id.hpp"

#include <cmath>
#include <stdexcept>

#ifdef CAPTURE_HAS_REALSENSE
#include <librealsense2/rs.hpp>
#endif

namespace capture {

PointCloud captureRealSense() {
#ifdef CAPTURE_HAS_REALSENSE
    rs2::pipeline pipeline;
    rs2::config config;
    config.enable_stream(RS2_STREAM_DEPTH, RS2_FORMAT_Z16);
    pipeline.start(config);
    // Allow auto-exposure to settle before capturing a stationary scene.
    rs2::frameset frames;
    for (int i = 0; i < 30; ++i) frames = pipeline.wait_for_frames(5000);
    rs2::depth_frame depth = frames.get_depth_frame();
    if (!depth) throw std::runtime_error("RealSense did not provide a depth frame");

    rs2::pointcloud converter;
    rs2::points vertices = converter.calculate(depth);
    PointCloud cloud;
    cloud.runId = makeRunId();
    cloud.capturedAt = isoTimestampUtc();
    cloud.points.reserve(vertices.size());
    const rs2::vertex* points = vertices.get_vertices();
    for (std::size_t i = 0; i < vertices.size(); ++i) {
        const auto& p = points[i];
        if (p.z > 0 && std::isfinite(p.x) && std::isfinite(p.y) && std::isfinite(p.z))
            cloud.points.push_back({p.x, p.y, p.z});
    }
    if (cloud.points.empty()) throw std::runtime_error("RealSense depth frame contained no valid points");
    return cloud;
#else
    throw std::runtime_error("RealSense support is disabled; rebuild with -DCAPTURE_REALSENSE=ON");
#endif
}

}
