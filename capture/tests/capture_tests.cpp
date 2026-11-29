// Lightweight assertion tests for the capture core. No external test framework so
// the C++ side has zero extra dependencies beyond OpenCV. Run via ctest.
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

    if (g_failures == 0) {
        std::cout << "\nAll capture tests passed.\n";
        return 0;
    }
    std::cout << "\n" << g_failures << " capture test(s) failed.\n";
    return 1;
}
