#include "point_cloud.hpp"
#include "reconstruct.hpp"
#include "run_id.hpp"
#include "sample_cloud.hpp"

#include <iostream>
#include <string>

namespace {

void printUsage(const char* prog) {
    std::cerr << "Usage:\n"
              << "  " << prog << " --images <dir> --out <file.ply>\n"
              << "  " << prog << " --sample --out <file.ply>\n\n"
              << "  --images <dir>  Reconstruct from a sorted image sequence.\n"
              << "  --sample        Emit the known sample cube instead (pipeline test).\n"
              << "  --out <file>    Output PLY path (required).\n";
}

} // namespace

int main(int argc, char** argv) {
    std::string imagesDir;
    std::string outPath;
    bool useSample = false;

    for (int i = 1; i < argc; ++i) {
        const std::string arg = argv[i];
        if (arg == "--images" && i + 1 < argc) {
            imagesDir = argv[++i];
        } else if (arg == "--out" && i + 1 < argc) {
            outPath = argv[++i];
        } else if (arg == "--sample") {
            useSample = true;
        } else if (arg == "-h" || arg == "--help") {
            printUsage(argv[0]);
            return 0;
        } else {
            std::cerr << "Unknown or incomplete argument: " << arg << "\n";
            printUsage(argv[0]);
            return 2;
        }
    }

    if (outPath.empty() || (imagesDir.empty() && !useSample)) {
        printUsage(argv[0]);
        return 2;
    }

    try {
        capture::PointCloud cloud;
        if (useSample) {
            cloud = capture::sampleCube();
        } else {
            const auto images = capture::listImagesSorted(imagesDir);
            if (images.size() < 2) {
                std::cerr << "Need at least two images in " << imagesDir << "\n";
                return 1;
            }
            cloud = capture::reconstructFromImages(images);
        }

        if (cloud.points.empty()) {
            std::cerr << "Reconstruction produced an empty cloud. "
                         "Check scene texture, overlap, and image count "
                         "(see docs/architecture/capture-format.md).\n";
            return 1;
        }

        if (!capture::writePly(cloud, outPath)) {
            std::cerr << "Failed to write PLY: " << outPath << "\n";
            return 1;
        }

        std::cout << "runId      " << cloud.runId << "\n"
                  << "capturedAt " << cloud.capturedAt << "\n"
                  << "s3Key      " << capture::keyForRunId(cloud.runId) << "\n"
                  << "points     " << cloud.points.size() << "\n"
                  << "out        " << outPath << "\n";
        return 0;
    } catch (const std::exception& e) {
        std::cerr << "Error: " << e.what() << "\n";
        return 1;
    }
}
