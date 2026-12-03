# UML — Collision-Aware Robot Workspace Analyzer

Class-level design for the client-side Java library and the two client applications.
The C++ `CaptureService` and the AWS `NotifyLambda` are shown as boundary
participants, since they are separate processes that communicate through S3 and MQTT
rather than through Java method calls.

## Client-side class diagram

```mermaid
classDiagram
    class Point3D {
        +double x
        +double y
        +double z
    }

    class PointCloud {
        -List~Point3D~ points
        +int size()
        +List~Point3D~ points()
        +static PointCloud fromPly(InputStream in)
    }

    class CaptureMeta {
        +String runId
        +Instant capturedAt
        +String s3Key
        +static String keyFor(String runId)
    }

    class WarningRegion {
        +double xMin
        +double xMax
        +double yMin
        +double yMax
        +double zMin
        +double zMax
        +boolean contains(Point3D p)
    }

    class ProximityStatus {
        <<enumeration>>
        SAFE
        WARNING
    }

    class ProximityResult {
        +ProximityStatus status
        +List~Point3D~ flaggedPoints
        +int flaggedCount()
    }

    class ProximityAnalyzer {
        +ProximityResult analyze(PointCloud cloud, WarningRegion region)
    }

    class CaptureLoader {
        <<interface>>
        +PointCloud load(String runId)
    }

    class S3CaptureLoader {
        -S3Client s3
        -String bucket
        +PointCloud load(String runId)
    }

    class LocalCaptureLoader {
        -Path directory
        +PointCloud load(String runId)
    }

    class CaptureSubscriber {
        -MqttClient mqtt
        -String topic
        +void onCaptureSaved(Consumer~CaptureMeta~ handler)
        +void start()
    }

    class PointCloudView {
        +void show(PointCloud cloud, WarningRegion region, ProximityResult result)
    }

    class Dashboard {
        -CaptureSubscriber subscriber
        -CaptureLoader loader
        -ProximityAnalyzer analyzer
        -WarningRegion region
        -PointCloudView view
        +void run()
    }

    class ReplayClient {
        -CaptureLoader loader
        -ProximityAnalyzer analyzer
        -WarningRegion region
        -PointCloudView view
        +void retrieve(String runId)
    }

    PointCloud "1" o-- "*" Point3D
    ProximityResult "1" o-- "*" Point3D : flaggedPoints
    ProximityResult --> ProximityStatus
    ProximityAnalyzer ..> PointCloud
    ProximityAnalyzer ..> WarningRegion
    ProximityAnalyzer ..> ProximityResult
    CaptureLoader <|.. S3CaptureLoader
    CaptureLoader <|.. LocalCaptureLoader
    S3CaptureLoader ..> CaptureMeta : keyFor
    S3CaptureLoader ..> PointCloud
    CaptureSubscriber ..> CaptureMeta
    Dashboard --> CaptureSubscriber
    Dashboard --> CaptureLoader
    Dashboard --> ProximityAnalyzer
    Dashboard --> WarningRegion
    Dashboard --> PointCloudView
    ReplayClient --> CaptureLoader
    ReplayClient --> ProximityAnalyzer
    ReplayClient --> WarningRegion
    ReplayClient --> PointCloudView
```

## Story-to-class ownership

| Story | Classes |
|---|---|
| 1 Reconstruct point cloud | `CaptureService` (C++ / OpenCV, external), produces a file read by `PointCloud.fromPly` |
| 2 Save to S3 | `CaptureUploader` (external to this diagram), writes key from `CaptureMeta.keyFor` |
| 3 Announce a saved capture | `NotifyLambda` (external), payload consumed by `CaptureSubscriber` |
| 4 Display a new capture | `CaptureSubscriber`, `S3CaptureLoader`, `PointCloudView`, `Dashboard` |
| 5 Warning region | `WarningRegion`, `ProximityAnalyzer`, `ProximityResult`, `ProximityStatus` |
| 6 Retrieve by run ID | `ReplayClient`, `CaptureMeta.keyFor`, `S3CaptureLoader` |

## Why these boundaries

- `CaptureLoader` is an interface with an S3 implementation and a local-file
  implementation, so the degraded demo mode (Section 8 of the architecture) and unit
  tests swap in `LocalCaptureLoader` without touching client logic.
- `ProximityAnalyzer` depends only on `PointCloud` and `WarningRegion` and returns a
  `ProximityResult`. It touches no UI and no AWS SDK, which makes story 5 the easiest
  part to test in isolation.
- `CaptureMeta.keyFor(runId)` is the one place the run-ID-to-S3-key rule lives, shared
  by the loader and the uploader so stories 2 and 6 cannot drift apart.
