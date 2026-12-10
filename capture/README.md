# CaptureService (C++ / RealSense and OpenCV) — Story 1

Captures a metric depth point cloud with a RealSense camera, or reconstructs a
point cloud from RGB images, and writes it as a PLY file following the
[capture artifact contract](../docs/architecture/capture-format.md). This is the one
C++ component in the project; everything downstream (stories 3–6) is Java and talks to
it only through the PLY file, S3, and MQTT.

## Why C++ and image-based

RealSense depth capture is the intended MVP input. The existing OpenCV image
reconstruction is retained as an alternative for development without the camera;
its output has relative scale and is not a substitute for calibrated metric depth.

This scaffold deliberately uses **core OpenCV** (`features2d`, `calib3d`) rather than
the `opencv_contrib/sfm` module, so a plain `brew install opencv` is enough.

## Build

Requires CMake and OpenCV 4.

For RealSense capture also install the librealsense2 C++ SDK and configure with
`-DCAPTURE_REALSENSE=ON` (make its CMake package discoverable if necessary).

```bash
brew install opencv          # one time
cd capture
cmake -S . -B build
cmake --build build
```

For RealSense, replace the configure command above with:

```bash
cmake -S . -B build -DCAPTURE_REALSENSE=ON
```

Produces two executables in `build/`:

- `capture` — the reconstruction pipeline (story 1).
- `capture_tests` — assertions over the sample cloud and the PLY round-trip.

## Run

```bash
# Capture one depth frame after the camera settles.
./build/capture --realsense --out /tmp/scene.ply

# Reconstruct from an image directory (see capture procedure in capture-format.md)
./build/capture --images ../path/to/images --out /tmp/out.ply

# Reconstruct with calibrated intrinsics (recommended, see Calibration below)
./build/capture --images ../path/to/images --calib intrinsics.txt --out /tmp/out.ply

# Emit the known sample cloud instead of reconstructing (to validate the AWS pipeline)
./build/capture --sample --out /tmp/sample.ply
```

The program prints the generated run ID and the point count. The `--sample` mode exists
so the AWS → notification → dashboard → retrieval path can be validated before
reconstruction is reliable (architecture Section 1, build order).

## Capture images from a camera (macOS)

`tools/capture_images.sh` grabs a sequence from a macOS camera with ffmpeg. List
cameras with `ffmpeg -f avfoundation -list_devices true -i ""`, then:

```bash
tools/capture_images.sh /tmp/scene 30 1 2.5   # 30 images, camera 1, every 2.5s
```

Move the camera slowly in small steps around a textured, well-lit, stationary scene.
Dark or blurry frames contribute nothing, so favor good light and steady motion.

## Calibration

Measures the camera's true intrinsics (focal length, principal point, lens
distortion) so reconstruction geometry is correct instead of assumed.

```bash
# 1. Capture 15-20 shots of a 9x6-inner-corner checkerboard at varied angles.
tools/capture_images.sh /tmp/calib 20 1 2.5

# 2. Solve and save intrinsics (aim for RMS reprojection error < 1 px).
./build/capture --calibrate /tmp/calib --calib-out intrinsics.txt --cols 9 --rows 6

# 3. Reconstruct with them.
./build/capture --images /tmp/scene --calib intrinsics.txt --out /tmp/out.ply
```

Calibration is done once per camera and the file reused. See `capture-format.md` for
details and the expected effect on point count.

## Test

```bash
ctest --test-dir build --output-on-failure
```

The C++ tests cover run-ID format, the S3 key rule, PLY write/read round-trip, the
committed sample fixture, and the "needs >= 2 images" guard.

### Verify real reconstruction from images

To confirm the full image → point-cloud path actually works, generate a synthetic
multi-view scene and run the reconstructor on it:

```bash
python3 tests/gen_synthetic_scene.py /tmp/scene_imgs 24   # needs opencv-python, numpy
./build/capture --images /tmp/scene_imgs --out /tmp/recon.ply
```

A successful run prints a run ID and a nonempty point count and writes a PLY the
dashboard can load. The synthetic scene is a textured box seen from an arc of cameras,
standing in for real photos taken around a stationary object. Point counts are modest
and scale is relative: the two-view pipeline has no bundle adjustment yet, so treat
the result as relative geometry (see `capture-format.md`).

## S3 upload

Uploading the PLY file to S3 (story 2) is kept out of this binary for the MVP: run the
program to produce the PLY, then upload with the AWS CLI or a small wrapper. Deriving
the key from the run ID is the rule in `capture-format.md`:

```bash
aws s3 cp /tmp/out.ply s3://<bucket>/captures/<runId>.ply
```

A native C++ upload via the AWS SDK for C++ is a later refinement; it does not change
the artifact contract.

## Status

The RealSense path requires a supported camera and librealsense2; it has not been
verified on hardware in this workspace. `reconstructFromImages` implements feature-match → essential-matrix
→ pose → triangulation across consecutive image pairs, with optional calibrated
intrinsics (undistortion) and statistical outlier removal. The output is sparse,
relative-scale geometry (no bundle adjustment or dense MVS yet); treat it as such until
a reference object and denser reconstruction are added. Verified end to end on both
synthetic scenes and real iPhone (Continuity Camera) captures.
