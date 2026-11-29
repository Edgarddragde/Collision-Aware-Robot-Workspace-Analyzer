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
    int maxFeatures = 4000;
    double ransacProb = 0.999;
    double ransacThresholdPx = 1.0;
};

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
