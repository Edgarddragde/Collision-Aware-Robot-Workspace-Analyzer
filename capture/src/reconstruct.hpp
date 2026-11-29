#pragma once
#include "point_cloud.hpp"
#include <string>
#include <vector>

namespace capture {

struct ReconstructOptions {
    // Assumed pinhole intrinsics when no calibration is supplied. The focal length is
    // expressed as a fraction of the image width; the principal point is the image
    // center. Good enough for a relative-scale MVP reconstruction.
    double focalAsImageWidthFraction = 1.2;

    // Optional calibrated intrinsics. When fx > 0, these are used instead of the
    // assumed focal/center above, and lens distortion is undistorted before matching.
    double fx = 0, fy = 0, cx = 0, cy = 0;
    std::vector<double> distCoeffs;

    int maxFeatures = 4000;
    double ransacProb = 0.999;
    double ransacThresholdPx = 1.0;

    // Statistical outlier removal applied after triangulation. For each point, the
    // mean distance to its k nearest neighbors is computed; points whose mean is more
    // than stdDevMultiplier standard deviations above the global average are dropped.
    // This removes the stray mismatched points that the two-view pipeline produces.
    // Set enabled = false to see the raw cloud.
    bool outlierRemovalEnabled = true;
    int outlierNeighbors = 8;
    double outlierStdDevMultiplier = 2.0;
};

// Removes statistical outliers from a point cloud (see ReconstructOptions). Exposed so
// it can be unit-tested directly. Returns the filtered cloud; clouds with fewer than
// neighbors + 1 points are returned unchanged.
std::vector<Point3> removeStatisticalOutliers(const std::vector<Point3>& points,
                                               int neighbors,
                                               double stdDevMultiplier);

// Reconstructs a point cloud from an ordered list of image file paths using core
// OpenCV (ORB features -> matching -> essential matrix -> pose -> triangulation),
// accumulating triangulated points across consecutive image pairs.
//
// Needs at least two images. Throws std::runtime_error if fewer than two images are
// given or none can be read. A fresh run ID and timestamp are assigned to the result.
PointCloud reconstructFromImages(const std::vector<std::string>& imagePaths,
                                 const ReconstructOptions& opts = {});

// Lists image files (jpg/jpeg/png) in a directory, sorted by name so the capture
// order matches the file naming convention in capture-format.md.
std::vector<std::string> listImagesSorted(const std::string& directory);

} // namespace capture
