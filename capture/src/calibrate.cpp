#include "calibrate.hpp"

#include <fstream>
#include <sstream>
#include <stdexcept>

#include <opencv2/calib.hpp>
#include <opencv2/calib3d.hpp>
#include <opencv2/imgcodecs.hpp>
#include <opencv2/imgproc.hpp>
#include <opencv2/objdetect.hpp>

namespace capture {

CameraIntrinsics calibrateFromImages(const std::vector<std::string>& imagePaths,
                                     const BoardSpec& board) {
    const cv::Size patternSize(board.cols, board.rows);

    // Object points for one board: a planar grid in board units, z = 0.
    std::vector<cv::Point3f> boardPoints;
    for (int r = 0; r < board.rows; ++r) {
        for (int c = 0; c < board.cols; ++c) {
            boardPoints.emplace_back(c * board.squareSize, r * board.squareSize, 0.0f);
        }
    }

    std::vector<std::vector<cv::Point3f>> objectPoints;
    std::vector<std::vector<cv::Point2f>> imagePoints;
    cv::Size imageSize;
    bool readAny = false;

    for (const auto& path : imagePaths) {
        cv::Mat gray = cv::imread(path, cv::IMREAD_GRAYSCALE);
        if (gray.empty()) {
            continue;
        }
        readAny = true;
        imageSize = gray.size();

        std::vector<cv::Point2f> corners;
        const int flags = cv::CALIB_CB_ADAPTIVE_THRESH | cv::CALIB_CB_NORMALIZE_IMAGE;
        if (!cv::findChessboardCorners(gray, patternSize, corners, flags)) {
            continue;
        }
        cv::cornerSubPix(
            gray, corners, cv::Size(11, 11), cv::Size(-1, -1),
            cv::TermCriteria(cv::TermCriteria::EPS + cv::TermCriteria::MAX_ITER, 30, 0.1));

        objectPoints.push_back(boardPoints);
        imagePoints.push_back(corners);
    }

    if (!readAny) {
        throw std::runtime_error("no readable calibration images");
    }

    CameraIntrinsics result;
    result.imageWidth = imageSize.width;
    result.imageHeight = imageSize.height;
    result.imagesUsed = static_cast<int>(objectPoints.size());
    if (result.imagesUsed < 3) {
        return result; // invalid(): caller reports too few boards
    }

    cv::Mat K, dist;
    std::vector<cv::Mat> rvecs, tvecs;
    const double rms =
        cv::calibrateCamera(objectPoints, imagePoints, imageSize, K, dist, rvecs, tvecs);

    result.fx = K.at<double>(0, 0);
    result.fy = K.at<double>(1, 1);
    result.cx = K.at<double>(0, 2);
    result.cy = K.at<double>(1, 2);
    result.rmsReprojectionError = rms;
    for (int i = 0; i < dist.cols * dist.rows; ++i) {
        result.distCoeffs.push_back(dist.at<double>(i));
    }
    return result;
}

bool writeIntrinsics(const CameraIntrinsics& k, const std::string& path) {
    std::ofstream out(path);
    if (!out) {
        return false;
    }
    out << "fx " << k.fx << "\n";
    out << "fy " << k.fy << "\n";
    out << "cx " << k.cx << "\n";
    out << "cy " << k.cy << "\n";
    out << "width " << k.imageWidth << "\n";
    out << "height " << k.imageHeight << "\n";
    out << "rms " << k.rmsReprojectionError << "\n";
    out << "imagesUsed " << k.imagesUsed << "\n";
    out << "dist";
    for (double d : k.distCoeffs) {
        out << " " << d;
    }
    out << "\n";
    return static_cast<bool>(out);
}

CameraIntrinsics readIntrinsics(const std::string& path) {
    std::ifstream in(path);
    if (!in) {
        throw std::runtime_error("cannot open intrinsics file: " + path);
    }
    CameraIntrinsics k;
    std::string line;
    while (std::getline(in, line)) {
        std::istringstream ls(line);
        std::string key;
        ls >> key;
        if (key == "fx") ls >> k.fx;
        else if (key == "fy") ls >> k.fy;
        else if (key == "cx") ls >> k.cx;
        else if (key == "cy") ls >> k.cy;
        else if (key == "width") ls >> k.imageWidth;
        else if (key == "height") ls >> k.imageHeight;
        else if (key == "rms") ls >> k.rmsReprojectionError;
        else if (key == "imagesUsed") ls >> k.imagesUsed;
        else if (key == "dist") {
            double d;
            while (ls >> d) k.distCoeffs.push_back(d);
        }
    }
    return k;
}

} // namespace capture
