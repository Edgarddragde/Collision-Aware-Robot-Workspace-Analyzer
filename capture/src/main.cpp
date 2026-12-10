#include "calibrate.hpp"
#include "point_cloud.hpp"
#include "reconstruct.hpp"
#include "run_id.hpp"
#include "sample_cloud.hpp"
#include "realsense_capture.hpp"

#include <iostream>
#include <string>

namespace {

void printUsage(const char* prog) {
    std::cerr << "Usage:\n"
              << "  " << prog << " --images <dir> --out <file.ply> [--calib <intrinsics.txt>]\n"
              << "  " << prog << " --sample --out <file.ply>\n"
              << "  " << prog << " --realsense --out <file.ply>\n"
              << "  " << prog << " --calibrate <dir> --calib-out <intrinsics.txt> [--cols N --rows M]\n\n"
              << "Reconstruct:\n"
              << "  --images <dir>   Reconstruct from a sorted image sequence.\n"
              << "  --calib <file>   Use calibrated intrinsics from this file.\n"
              << "  --sample         Emit the known sample cube (pipeline test).\n"
              << "  --realsense      Capture a metric depth point cloud.\n"
              << "  --out <file>     Output PLY path.\n\n"
              << "Calibrate:\n"
              << "  --calibrate <dir>   Detect a checkerboard across images in <dir>.\n"
              << "  --calib-out <file>  Write the solved intrinsics here.\n"
              << "  --cols N --rows M   Inner-corner counts (default 9x6).\n";
}

int runCalibrate(const std::string& dir, const std::string& out,
                 int cols, int rows) {
    const auto images = capture::listImagesSorted(dir);
    if (images.empty()) {
        std::cerr << "No images in " << dir << "\n";
        return 1;
    }
    capture::BoardSpec board;
    board.cols = cols;
    board.rows = rows;
    const capture::CameraIntrinsics k = capture::calibrateFromImages(images, board);
    std::cout << "boards detected " << k.imagesUsed << " / " << images.size() << "\n";
    if (!k.valid()) {
        std::cerr << "Calibration failed: need the checkerboard found in >= 3 images "
                     "(check pattern size --cols/--rows and that the board is fully "
                     "visible).\n";
        return 1;
    }
    if (!capture::writeIntrinsics(k, out)) {
        std::cerr << "Failed to write intrinsics: " << out << "\n";
        return 1;
    }
    std::cout << "fx " << k.fx << "  fy " << k.fy << "\n"
              << "cx " << k.cx << "  cy " << k.cy << "\n"
              << "rms reprojection error " << k.rmsReprojectionError << " px\n"
              << "intrinsics written to " << out << "\n";
    return 0;
}

} // namespace

int main(int argc, char** argv) {
    std::string imagesDir, outPath, calibPath, calibrateDir, calibOut;
    bool useSample = false, useRealSense = false;
    int cols = 9, rows = 6;

    for (int i = 1; i < argc; ++i) {
        const std::string arg = argv[i];
        auto next = [&]() { return (i + 1 < argc) ? std::string(argv[++i]) : std::string(); };
        if (arg == "--images") imagesDir = next();
        else if (arg == "--out") outPath = next();
        else if (arg == "--calib") calibPath = next();
        else if (arg == "--calibrate") calibrateDir = next();
        else if (arg == "--calib-out") calibOut = next();
        else if (arg == "--cols") cols = std::stoi(next());
        else if (arg == "--rows") rows = std::stoi(next());
        else if (arg == "--sample") useSample = true;
        else if (arg == "--realsense") useRealSense = true;
        else if (arg == "-h" || arg == "--help") { printUsage(argv[0]); return 0; }
        else { std::cerr << "Unknown argument: " << arg << "\n"; printUsage(argv[0]); return 2; }
    }

    try {
        // Calibration mode.
        if (!calibrateDir.empty()) {
            if (calibOut.empty()) { printUsage(argv[0]); return 2; }
            return runCalibrate(calibrateDir, calibOut, cols, rows);
        }

        if (outPath.empty() || (static_cast<int>(!imagesDir.empty()) + static_cast<int>(useSample)
                + static_cast<int>(useRealSense)) != 1) {
            printUsage(argv[0]);
            return 2;
        }

        capture::PointCloud cloud;
        if (useRealSense) {
            cloud = capture::captureRealSense();
        } else if (useSample) {
            cloud = capture::sampleCube();
        } else {
            const auto images = capture::listImagesSorted(imagesDir);
            if (images.size() < 2) {
                std::cerr << "Need at least two images in " << imagesDir << "\n";
                return 1;
            }
            capture::ReconstructOptions opts;
            if (!calibPath.empty()) {
                const capture::CameraIntrinsics k = capture::readIntrinsics(calibPath);
                opts.fx = k.fx; opts.fy = k.fy; opts.cx = k.cx; opts.cy = k.cy;
                opts.distCoeffs = k.distCoeffs;
                std::cout << "using calibrated intrinsics fx=" << k.fx
                          << " fy=" << k.fy << "\n";
            }
            cloud = capture::reconstructFromImages(images, opts);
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
