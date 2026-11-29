#pragma once
#include <string>
#include <vector>

namespace capture {

// Inner-corner counts of the calibration checkerboard (corners = squares - 1 per side).
struct BoardSpec {
    int cols = 9; // inner corners along the wider side
    int rows = 6; // inner corners along the shorter side
    float squareSize = 1.0f; // physical square edge; 1.0 gives relative units
};

struct CameraIntrinsics {
    double fx = 0, fy = 0, cx = 0, cy = 0;
    std::vector<double> distCoeffs; // k1,k2,p1,p2,k3
    int imageWidth = 0, imageHeight = 0;
    double rmsReprojectionError = 0;
    int imagesUsed = 0;

    bool valid() const { return fx > 0 && fy > 0 && imagesUsed >= 3; }
};

// Detects the checkerboard in each image and solves for intrinsics. Returns a result
// whose valid() is false if too few boards were found. Throws std::runtime_error if
// no images can be read.
CameraIntrinsics calibrateFromImages(const std::vector<std::string>& imagePaths,
                                     const BoardSpec& board);

// Writes/reads intrinsics as a small flat text file (one key-value per line).
bool writeIntrinsics(const CameraIntrinsics& k, const std::string& path);
CameraIntrinsics readIntrinsics(const std::string& path);

} // namespace capture
