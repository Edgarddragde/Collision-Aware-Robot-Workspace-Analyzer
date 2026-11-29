#include "point_cloud.hpp"

#include <fstream>
#include <sstream>
#include <stdexcept>

namespace capture {

bool writePly(const PointCloud& cloud, const std::string& path) {
    std::ofstream out(path);
    if (!out) {
        return false;
    }
    out << "ply\n";
    out << "format ascii 1.0\n";
    out << "comment runId " << cloud.runId << "\n";
    out << "comment capturedAt " << cloud.capturedAt << "\n";
    out << "element vertex " << cloud.points.size() << "\n";
    out << "property float x\n";
    out << "property float y\n";
    out << "property float z\n";
    out << "end_header\n";
    for (const auto& p : cloud.points) {
        out << p.x << ' ' << p.y << ' ' << p.z << '\n';
    }
    return static_cast<bool>(out);
}

PointCloud readPly(const std::string& path) {
    std::ifstream in(path);
    if (!in) {
        throw std::runtime_error("cannot open PLY: " + path);
    }

    std::string line;
    std::size_t vertexCount = 0;
    bool sawHeaderEnd = false;
    PointCloud cloud;

    // Parse the header.
    while (std::getline(in, line)) {
        std::istringstream ls(line);
        std::string token;
        ls >> token;
        if (token == "element") {
            std::string kind;
            ls >> kind;
            if (kind == "vertex") {
                ls >> vertexCount;
            }
        } else if (token == "comment") {
            std::string key;
            ls >> key;
            if (key == "runId") {
                ls >> cloud.runId;
            } else if (key == "capturedAt") {
                ls >> cloud.capturedAt;
            }
        } else if (token == "end_header") {
            sawHeaderEnd = true;
            break;
        }
    }

    if (!sawHeaderEnd) {
        throw std::runtime_error("malformed PLY header: " + path);
    }

    cloud.points.reserve(vertexCount);
    for (std::size_t i = 0; i < vertexCount; ++i) {
        Point3 p{};
        if (!(in >> p.x >> p.y >> p.z)) {
            throw std::runtime_error("PLY has fewer vertices than declared: " + path);
        }
        cloud.points.push_back(p);
    }
    return cloud;
}

} // namespace capture
