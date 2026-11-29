// Lightweight assertion tests for the capture core. No external test framework so
// the C++ side has zero extra dependencies beyond OpenCV. Run via ctest.
#include "calibrate.hpp"
#include "point_cloud.hpp"
#include "reconstruct.hpp"
#include "run_id.hpp"
#include "sample_cloud.hpp"

#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <regex>
#include <string>

namespace {

int g_failures = 0;

void check(bool cond, const std::string& name) {
    if (cond) {
        std::cout << "PASS " << name << "\n";
    } else {
        std::cout << "FAIL " << name << "\n";
        ++g_failures;
    }
}

std::string tempPlyPath() {
    return std::string(std::tmpnam(nullptr)) + ".ply";
}

} // namespace

int main() {
    // Run ID matches the documented scheme: yyyyMMddTHHmmssZ-xxxx.
    {
        const std::string id = capture::makeRunId();
        const std::regex re(R"(^\d{8}T\d{6}Z-[0-9a-f]{4}$)");
        check(std::regex_match(id, re), "run id matches capture-format scheme");
        check(capture::keyForRunId(id) == "captures/" + id + ".ply",
              "s3 key rule is captures/<runId>.ply");
    }

    // ISO timestamp shape.
    {
        const std::string ts = capture::isoTimestampUtc();
        const std::regex re(R"(^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$)");
        check(std::regex_match(ts, re), "iso timestamp is yyyy-MM-ddTHH:mm:ssZ");
    }

    // Sample cube is a nonempty, well-formed cloud with metadata.
    {
        const capture::PointCloud cube = capture::sampleCube();
        check(cube.points.size() == 8, "sample cube has 8 corners");
        check(!cube.runId.empty(), "sample cube has a run id");
        check(!cube.capturedAt.empty(), "sample cube has a timestamp");
    }

    // PLY write then read round-trips points and metadata.
    {
        const capture::PointCloud cube = capture::sampleCube();
        const std::string path = tempPlyPath();
        check(capture::writePly(cube, path), "writePly succeeds");

        const capture::PointCloud back = capture::readPly(path);
        check(back.points.size() == cube.points.size(),
              "round-trip preserves point count");
        check(back.runId == cube.runId, "round-trip preserves run id");

        bool coordsMatch = true;
        for (std::size_t i = 0; i < cube.points.size(); ++i) {
            coordsMatch &= back.points[i].x == cube.points[i].x &&
                           back.points[i].y == cube.points[i].y &&
                           back.points[i].z == cube.points[i].z;
        }
        check(coordsMatch, "round-trip preserves coordinates");
        std::remove(path.c_str());
    }

    // The committed sample fixture loads and has the expected shape.
    {
        const capture::PointCloud fixture = capture::readPly(SAMPLE_PLY_PATH);
        check(fixture.points.size() == 8, "sample_cube.ply fixture has 8 vertices");
        check(fixture.runId == "sample-cube-0001",
              "sample_cube.ply fixture carries its run id");
    }

    // Reconstruction rejects fewer than two images.
    {
        bool threw = false;
        try {
            capture::reconstructFromImages({"only-one.jpg"});
        } catch (const std::exception&) {
            threw = true;
        }
        check(threw, "reconstruction requires >= 2 images");
    }

    // Statistical outlier removal drops a lone far point and keeps a tight cluster.
    {
        std::vector<capture::Point3> pts;
        // A compact 3x3x3 grid of nearby points.
        for (int x = 0; x < 3; ++x)
            for (int y = 0; y < 3; ++y)
                for (int z = 0; z < 3; ++z)
                    pts.push_back({static_cast<float>(x) * 0.1f,
                                   static_cast<float>(y) * 0.1f,
                                   static_cast<float>(z) * 0.1f});
        const std::size_t clusterSize = pts.size();
        pts.push_back({100.0f, 100.0f, 100.0f}); // obvious outlier

        const auto kept = capture::removeStatisticalOutliers(pts, 8, 2.0);
        check(kept.size() == clusterSize, "outlier removal drops the lone far point");

        bool outlierGone = true;
        for (const auto& p : kept) {
            if (p.x > 50.0f) {
                outlierGone = false;
            }
        }
        check(outlierGone, "the far outlier is not in the kept set");
    }

    // Outlier removal is a no-op when there are too few points to form neighbors.
    {
        std::vector<capture::Point3> few{{0, 0, 0}, {1, 1, 1}};
        const auto kept = capture::removeStatisticalOutliers(few, 8, 2.0);
        check(kept.size() == few.size(), "outlier removal leaves tiny clouds unchanged");
    }

    // Intrinsics write/read round-trips.
    {
        capture::CameraIntrinsics k;
        k.fx = 1234.5; k.fy = 1230.1; k.cx = 960.0; k.cy = 540.0;
        k.imageWidth = 1920; k.imageHeight = 1080;
        k.rmsReprojectionError = 0.42; k.imagesUsed = 12;
        k.distCoeffs = {0.1, -0.2, 0.001, 0.002, 0.05};

        const std::string path = tempPlyPath();
        check(capture::writeIntrinsics(k, path), "writeIntrinsics succeeds");
        const capture::CameraIntrinsics b = capture::readIntrinsics(path);
        check(b.fx == k.fx && b.fy == k.fy && b.cx == k.cx && b.cy == k.cy,
              "intrinsics round-trip preserves fx/fy/cx/cy");
        check(b.distCoeffs.size() == k.distCoeffs.size(),
              "intrinsics round-trip preserves distortion count");
        check(b.valid(), "round-tripped intrinsics are valid");
        std::remove(path.c_str());
    }

    if (g_failures == 0) {
        std::cout << "\nAll capture tests passed.\n";
        return 0;
    }
    std::cout << "\n" << g_failures << " capture test(s) failed.\n";
    return 1;
}
