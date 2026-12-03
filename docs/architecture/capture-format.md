# Capture Artifact Format

The one contract the capture side (Edgard) and the client side (Juan) share. Both
sides must agree on the concrete values here before writing code that crosses the
seam. Values below are proposed defaults; edit this file when the team confirms them.

## Run ID

- Type: string, safe for use in a URL and an S3 key (no spaces, no `/`).
- Proposed scheme: `yyyyMMddTHHmmssZ-<shortRand>`
  - Example: `20261129T101532Z-a1b2`
  - The timestamp is the UTC capture time to the second; `<shortRand>` is 4 hex chars
    to keep two captures in the same second distinct.

## S3 layout

- Bucket: `TODO-confirm-bucket-name`
- Key: `captures/<runId>.ply`
- Deriving the key from the run ID is deliberate: story 6 (retrieve by run ID) needs
  no database, only the rule `key = "captures/" + runId + ".ply"`.

## Point-cloud file format

Default: **ASCII PLY**. One vertex per point, XYZ in meters relative to the camera.

```text
ply
format ascii 1.0
element vertex <N>
property float x
property float y
property float z
end_header
<x0> <y0> <z0>
<x1> <y1> <z1>
...
```

Fallback: **CSV**, one point per line, `x,y,z` in meters, no header. Choose exactly
one format and delete the other from this file once decided.

## Notification payload (MQTT, topic `captures/new`)

JSON, small by design. Names the capture; never carries the points.

```json
{
  "runId": "20261129T101532Z-a1b2",
  "key": "captures/20261129T101532Z-a1b2.ply",
  "capturedAt": "2026-11-29T10:15:32Z"
}
```

## Warning region configuration

Axis-aligned box in camera coordinates (meters). Shared by both clients so a capture
yields the same verdict everywhere.

```json
{
  "xMin": -0.5, "xMax": 0.5,
  "yMin": -0.5, "yMax": 0.5,
  "zMin":  0.2, "zMax": 1.0
}
```

A point is "inside the warning region" when every coordinate is within its min/max,
inclusive of the boundary. The boundary-inclusive rule is what the story 5 boundary
test checks.

## Capture procedure (story 1 acceptance criterion 3)

How to record images that reconstruct into a usable point cloud with OpenCV. This is
the documented procedure the dashboard-loadable file depends on.

1. **Scene.** A single stationary object (or small group) on a textured surface. Avoid
   blank walls, glass, and shiny or repetitive surfaces; feature matching needs visual
   texture.
2. **Lighting.** Even, diffuse light. No moving shadows between frames.
3. **Motion.** Move the camera in an arc around the object, keeping the object centered.
   Take 20–40 images with roughly 10–15° between viewpoints and generous overlap
   (each image should share most of its content with its neighbors).
4. **Constraints.** The object must not move between frames. Keep focus and exposure
   fixed if the camera allows it.
5. **Files.** Save as sequentially named images (`img_000.jpg`, `img_001.jpg`, ...) in
   one input directory passed to the capture program.

Scale is not metric without a reference object of known size in the scene; the MVP
treats coordinates as relative unless a reference is added. Note this when configuring
the warning region.

## Reconstruction pipeline (overview)

The C++ `CaptureService` turns the image sequence into the PLY above:

1. Load the image sequence in order.
2. Detect and describe features per image (ORB).
3. Match features between overlapping image pairs; filter with the essential matrix
   (RANSAC).
4. Estimate relative camera poses (essential matrix → recover pose) using calibrated
   intrinsics when available, else assumed intrinsics.
5. Triangulate matched points into 3D.
6. Remove statistical outliers (points far from their nearest neighbors).
7. Write the resulting points to `<runId>.ply`.

A nonempty, bounded cloud is the success bar for the MVP; dense/accurate
reconstruction is a later refinement.

### Camera calibration (optional but recommended)

Assumed intrinsics (`focal = 1.2 × image width`, principal point at center) give only
rough geometry. Calibrating the camera once with a checkerboard measures the true
focal length, principal point, and lens distortion, and the reconstruction then
undistorts each frame before matching.

Procedure:

1. Display a checkerboard (9×6 inner corners) full-screen, or print one.
2. Capture 15–20 shots of it at varied angles, tilts, and distances, the whole board
   visible and in focus in each.
3. Solve and save the intrinsics:

   ```bash
   ./build/capture --calibrate <checkerboard_images_dir> \
       --calib-out intrinsics.txt --cols 9 --rows 6
   ```

   A good result reports an RMS reprojection error below ~1 px. Reuse the file for
   every capture from that camera.
4. Reconstruct with calibration:

   ```bash
   ./build/capture --images <scene_dir> --calib intrinsics.txt --out out.ply
   ```

Calibration often yields *fewer* points than the assumed-intrinsics run, because the
stricter, geometrically correct model rejects matches that were only consistent under
the wrong focal length. Fewer, correct points is the intended outcome.

### Statistical outlier removal

After triangulation, points whose mean distance to their k nearest neighbors exceeds
the global average by more than a set number of standard deviations are dropped. This
removes the stray mismatched points the two-view pipeline produces. Defaults: k = 8,
2.0 standard deviations. It is conservative by design so it does not eat real
structure.

## Sample cloud fixture

`capture/samples/sample_cube.ply` is a known-good point cloud committed for validating
the AWS → notification → dashboard → retrieval path **before** reconstruction works
(see architecture Section 1, build order). It is a synthetic cube so tests can assert
exact bounds and point count.

`capture/samples/iphone_capture_273.ply` is a **real** 273-point cloud reconstructed
from an iPhone (Continuity Camera) sequence of a desk scene. Unlike the synthetic cube,
it has hundreds of scattered points with real depth structure, so the dashboard team
can develop and test point-cloud rendering against realistic data before the live AWS
pipeline exists. Its coordinates are relative-scale (uncalibrated run); treat it as
representative geometry, not metric.


