#pragma once
#include <string>
#include <vector>

namespace capture {

struct Point3 {
    float x;
    float y;
    float z;
};

// A point cloud plus the metadata that identifies the capture.
struct PointCloud {
    std::vector<Point3> points;
    std::string runId;      // see capture-format.md
    std::string capturedAt; // ISO-8601 UTC, e.g. 2026-11-29T10:15:32Z
};

// Writes the cloud as ASCII PLY per docs/architecture/capture-format.md.
// Returns false if the file cannot be opened.
bool writePly(const PointCloud& cloud, const std::string& path);

// Reads an ASCII PLY written by writePly. Only x/y/z float vertices are read.
// Throws std::runtime_error on a malformed header or missing file.
PointCloud readPly(const std::string& path);

} // namespace capture
