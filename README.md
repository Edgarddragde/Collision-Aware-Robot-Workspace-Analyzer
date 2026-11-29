# Collision-Aware-Robot-Workspace-Analyzer

Final project for CSC 5100. A RealSense depth camera captures a 3D point cloud of a
robot workspace, saves it to AWS with a run ID, and makes it available to clients that
render the capture and warn when observed points enter a configured region.

**Team:** Edgard Aviles, Juan Gonzalez

## Documentation

- [Architecture](docs/architecture/README.md) — containers, components, scenarios, and
  the story-to-component map.
- [UML](docs/architecture/uml.md) — client-side class design.
- [Capture artifact format](docs/architecture/capture-format.md) — the shared contract
  (run ID, S3 key, point-cloud format, notification payload, warning region).

## Code

- [`capture/`](capture/README.md) — C++ / OpenCV camera capture and point-cloud
  reconstruction (story 1), with calibration and outlier removal.
- [`aws/`](aws/README.md) — Java module for S3 upload (story 2) and the IoT Core
  notification Lambda (story 3). Code and config only; not yet deployed.

The original proposal this architecture follows is
[`final-project/UPDATED.md`](../5100-requirements/docs/final-project/UPDATED.md).

## Backlog

Stories are tracked in [GitHub Issues](../../issues):

1. Reconstruct a point cloud from camera images
2. Save a capture to S3
3. Announce a saved capture
4. Display a new capture
5. Detect and display points in a warning region
6. Retrieve a capture by run ID
