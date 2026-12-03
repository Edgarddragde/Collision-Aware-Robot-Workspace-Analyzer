#include "reconstruct.hpp"
#include "run_id.hpp"

#include <algorithm>
#include <cmath>
#include <filesystem>
#include <stdexcept>

#include <opencv2/calib3d.hpp>
#include <opencv2/features2d.hpp>
#include <opencv2/imgcodecs.hpp>
#include <opencv2/imgproc.hpp>

namespace capture {
namespace fs = std::filesystem;

std::vector<std::string> listImagesSorted(const std::string& directory) {
    std::vector<std::string> paths;
    if (!fs::is_directory(directory)) {
        throw std::runtime_error("not a directory: " + directory);
    }
    for (const auto& entry : fs::directory_iterator(directory)) {
        if (!entry.is_regular_file()) {
            continue;
        }
        std::string ext = entry.path().extension().string();
        std::transform(ext.begin(), ext.end(), ext.begin(),
                       [](unsigned char c) { return std::tolower(c); });
        if (ext == ".jpg" || ext == ".jpeg" || ext == ".png") {
            paths.push_back(entry.path().string());
        }
    }
    std::sort(paths.begin(), paths.end());
    return paths;
}

// Triangulates matched points between two views given their projection matrices.
static void appendTriangulated(const cv::Mat& P0, const cv::Mat& P1,
                               const std::vector<cv::Point2f>& pts0,
                               const std::vector<cv::Point2f>& pts1,
                               std::vector<Point3>& out) {
    if (pts0.empty()) {
        return;
    }
    cv::Mat points4d;
    cv::triangulatePoints(P0, P1, pts0, pts1, points4d);
    for (int i = 0; i < points4d.cols; ++i) {
        const float w = points4d.at<float>(3, i);
        if (std::abs(w) < 1e-6f) {
            continue; // point at infinity
        }
        const float x = points4d.at<float>(0, i) / w;
        const float y = points4d.at<float>(1, i) / w;
        const float z = points4d.at<float>(2, i) / w;
        if (std::isfinite(x) && std::isfinite(y) && std::isfinite(z)) {
            out.push_back({x, y, z});
        }
    }
}

std::vector<Point3> removeStatisticalOutliers(const std::vector<Point3>& points,
                                               int neighbors,
                                               double stdDevMultiplier) {
    const std::size_t n = points.size();
    if (neighbors < 1 || n < static_cast<std::size_t>(neighbors) + 1) {
        return points;
    }

    // Mean distance from each point to its k nearest neighbors (brute force; point
    // counts here are small, in the hundreds).
    std::vector<double> meanDist(n, 0.0);
    for (std::size_t i = 0; i < n; ++i) {
        std::vector<double> d;
        d.reserve(n - 1);
        for (std::size_t j = 0; j < n; ++j) {
            if (i == j) {
                continue;
            }
            const double dx = points[i].x - points[j].x;
            const double dy = points[i].y - points[j].y;
            const double dz = points[i].z - points[j].z;
            d.push_back(std::sqrt(dx * dx + dy * dy + dz * dz));
        }
        std::nth_element(d.begin(), d.begin() + neighbors, d.end());
        double sum = 0.0;
        for (int k = 0; k < neighbors; ++k) {
            sum += d[k];
        }
        meanDist[i] = sum / neighbors;
    }

    // Global mean and standard deviation of those per-point means.
    double gsum = 0.0;
    for (double m : meanDist) {
        gsum += m;
    }
    const double gmean = gsum / n;
    double var = 0.0;
    for (double m : meanDist) {
        var += (m - gmean) * (m - gmean);
    }
    const double gstd = std::sqrt(var / n);
    const double threshold = gmean + stdDevMultiplier * gstd;

    std::vector<Point3> kept;
    kept.reserve(n);
    for (std::size_t i = 0; i < n; ++i) {
        if (meanDist[i] <= threshold) {
            kept.push_back(points[i]);
        }
    }
    return kept;
}

PointCloud reconstructFromImages(const std::vector<std::string>& imagePaths,
                                 const ReconstructOptions& opts) {
    if (imagePaths.size() < 2) {
        throw std::runtime_error("reconstruction needs at least two images");
    }

    auto orb = cv::ORB::create(opts.maxFeatures);
    cv::BFMatcher matcher(cv::NORM_HAMMING);

    PointCloud cloud;
    cloud.runId = makeRunId();
    cloud.capturedAt = isoTimestampUtc();

    bool readAny = false;

    for (std::size_t i = 0; i + 1 < imagePaths.size(); ++i) {
        cv::Mat img0 = cv::imread(imagePaths[i], cv::IMREAD_GRAYSCALE);
        cv::Mat img1 = cv::imread(imagePaths[i + 1], cv::IMREAD_GRAYSCALE);
        if (img0.empty() || img1.empty()) {
            continue;
        }
        readAny = true;

        // Intrinsics: use calibrated values when supplied, else assumed.
        cv::Mat K = cv::Mat::eye(3, 3, CV_64F);
        cv::Mat distCoeffs;
        if (opts.fx > 0 && opts.fy > 0) {
            K.at<double>(0, 0) = opts.fx;
            K.at<double>(1, 1) = opts.fy;
            K.at<double>(0, 2) = opts.cx;
            K.at<double>(1, 2) = opts.cy;
            if (!opts.distCoeffs.empty()) {
                distCoeffs = cv::Mat(opts.distCoeffs).clone();
            }
        } else {
            const double f = opts.focalAsImageWidthFraction * img0.cols;
            K.at<double>(0, 0) = f;
            K.at<double>(1, 1) = f;
            K.at<double>(0, 2) = img0.cols / 2.0;
            K.at<double>(1, 2) = img0.rows / 2.0;
        }

        // When calibrated with distortion, undistort both frames so the pinhole model
        // used by findEssentialMat holds.
        if (!distCoeffs.empty()) {
            cv::Mat u0, u1;
            cv::undistort(img0, u0, K, distCoeffs);
            cv::undistort(img1, u1, K, distCoeffs);
            img0 = u0;
            img1 = u1;
        }

        std::vector<cv::KeyPoint> kp0, kp1;
        cv::Mat des0, des1;
        orb->detectAndCompute(img0, cv::noArray(), kp0, des0);
        orb->detectAndCompute(img1, cv::noArray(), kp1, des1);
        if (des0.empty() || des1.empty()) {
            continue;
        }

        // Ratio-test matching.
        std::vector<std::vector<cv::DMatch>> knn;
        matcher.knnMatch(des0, des1, knn, 2);
        std::vector<cv::Point2f> pts0, pts1;
        for (const auto& m : knn) {
            if (m.size() == 2 && m[0].distance < 0.75f * m[1].distance) {
                pts0.push_back(kp0[m[0].queryIdx].pt);
                pts1.push_back(kp1[m[0].trainIdx].pt);
            }
        }
        if (pts0.size() < 8) {
            continue; // not enough to estimate geometry
        }

        cv::Mat inlierMask;
        cv::Mat E;
        cv::Mat R, tvec;
        try {
            E = cv::findEssentialMat(pts0, pts1, K, cv::RANSAC,
                                     opts.ransacProb, opts.ransacThresholdPx,
                                     1000, inlierMask);
            if (E.empty() || E.rows != 3 || E.cols != 3) {
                continue; // degenerate pair
            }
            cv::recoverPose(E, pts0, pts1, K, R, tvec, inlierMask);
        } catch (const cv::Exception&) {
            continue; // skip a numerically degenerate image pair
        }

        // Keep only RANSAC/pose inliers.
        std::vector<cv::Point2f> in0, in1;
        for (int j = 0; j < inlierMask.rows; ++j) {
            if (inlierMask.at<unsigned char>(j)) {
                in0.push_back(pts0[j]);
                in1.push_back(pts1[j]);
            }
        }
        if (in0.size() < 8) {
            continue;
        }

        // Projection matrices for this pair: first camera at the origin.
        cv::Mat P0 = K * cv::Mat::eye(3, 4, CV_64F);
        cv::Mat Rt1(3, 4, CV_64F);
        R.copyTo(Rt1(cv::Rect(0, 0, 3, 3)));
        tvec.copyTo(Rt1(cv::Rect(3, 0, 1, 3)));
        cv::Mat P1 = K * Rt1;

        appendTriangulated(P0, P1, in0, in1, cloud.points);
    }

    if (!readAny) {
        throw std::runtime_error("no readable images in the input sequence");
    }

    if (opts.outlierRemovalEnabled) {
        cloud.points = removeStatisticalOutliers(
            cloud.points, opts.outlierNeighbors, opts.outlierStdDevMultiplier);
    }
    return cloud;
}

} // namespace capture
