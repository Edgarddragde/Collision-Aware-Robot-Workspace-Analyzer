# Architecture — Collision-Aware Robot Workspace Analyzer

**Team:** Edgard Aviles, Juan Gonzalez
**Status:** draft to get the team moving. Revise as stories are refined.

This document describes the architecture for the MVP described in
[`final-project/UPDATED.md`](../../../5100-requirements/docs/final-project/UPDATED.md).
It is written so that each of the six backlog stories maps to a named component with
a defined contract, so the two of us can work in parallel and meet at documented seams.

## 1. What the system does

A RealSense depth camera captures a 3D point cloud of a robot workspace. Each capture
is saved to AWS with a run ID. After a capture is saved, the system notifies clients,
A standard RGB camera (initially a laptop/Mac camera) records a sequence of images
while moving around a stationary scene. An OpenCV reconstruction pipeline turns that
image sequence into a 3D point cloud. Each capture is saved to AWS with a run ID.
After a capture is saved, the system notifies clients, which retrieve the point cloud,
render it, and check whether any observed points fall inside a configured warning
region. If points are inside the region, the client highlights them and shows an
obstacle-proximity warning.

Two client paths exist:

- **Live path:** a dashboard subscribes to notifications and displays each new capture
  as it arrives.
- **Replay path:** a second client retrieves a past capture by its run ID.

### Build order: validate the pipeline with a sample cloud first (advisor guidance)

Camera reconstruction from a standard RGB camera is the hardest and least certain part
of the project, so it must not block the AWS integration. Per advisor guidance, the
team builds in this order:

1. **Validate the full workflow with a known sample point cloud.** A hand-made or
   downloaded sample `.ply` (committed as a fixture) is uploaded to S3, triggers the
   Lambda notification over MQTT, is rendered by the dashboard, and is retrievable by
   run ID. This exercises stories 2–6 end to end without any working camera code.
2. **Develop the OpenCV reconstruction (story 1) in parallel.** Because it produces the
   same `.ply` contract the sample used, it drops into the already-validated pipeline
   when ready. If reconstruction is incomplete at any milestone, the sample cloud keeps
   the demo working.

Testing and integration are treated as part of each story, not a final isolated step:
every story below lists how it is verified, and the end-to-end test in Section 9 spans
the whole chain.

### Capture technique: image-based reconstruction (OpenCV), not a depth camera

The team does not have a RealSense depth camera, so story 1 reconstructs 3D points from
a **sequence of ordinary RGB images** taken while moving around a stationary scene,
using **OpenCV** (structure-from-motion / multi-view geometry). This is harder and less
accurate than a depth sensor and its scale is ambiguous without a reference object, but
it needs only a standard camera. The output is the same point-cloud contract (Section 6)
regardless of how the points were produced, so the rest of the system is unaffected by
the technique.

### Capture language: C++, not Java (checked)

We want the whole system in Java, but the **camera capture (story 1) stays C++**.
OpenCV's structure-from-motion module (`opencv_contrib/sfm`) is C++ only and has no
Java API, and the reconstruction math is better documented and supported in C++. (The
same conclusion held for RealSense: its only official Java wrapper is Android-only.)

This does not compromise the "everything in Java" goal in a way that matters: the C++
capture is one isolated process whose entire job is to produce a point-cloud file and
upload it to S3. It talks to the rest of the system through S3 and MQTT, not through
Java calls. **Stories 3–6 (notification, dashboard, warning region, retrieval) are all
Java**, so every piece a team member writes after the camera is Java.

## 2. Backlog stories mapped to components

Every story in the backlog owns a component with an explicit input and output. Nothing
in the architecture exists that no story needs.

| # | Story | Component | Primary owner |
|---|---|---|---|
| 1 | Reconstruct a point cloud from camera images | `CaptureService` (C++ / OpenCV, image sequence → PLY) | Edgard |
| 2 | Save a capture to S3 | `CaptureUploader` → S3 | Edgard |
| 3 | Announce a saved capture | S3 event → `NotifyLambda` → IoT Core | Together |
| 4 | Display a new capture | `Dashboard` (MQTT subscribe + S3 fetch + render) | Juan |
| 5 | Detect and display points in a warning region | `ProximityAnalyzer` + highlight in view | Edgard (calc), Juan (display) |
| 6 | Retrieve a capture by run ID | `ReplayClient` (fetch by S3 key) | Juan |

The seam between the two of us is the **capture artifact contract** (Section 6): the
point-cloud file format, the run ID scheme, and the S3 key layout. Edgard produces
artifacts that satisfy it; Juan consumes them. We own that contract jointly.

## 3. Containers

```mermaid
graph TB
    subgraph edge["Edge / capture host"]
        cam["Standard RGB camera<br/>(laptop / Mac camera)"]
        cap["CaptureService (C++ / OpenCV)<br/>Story 1: reconstruct point cloud"]
        up["CaptureUploader<br/>Story 2: save to S3"]
    end

    subgraph aws["AWS"]
        s3["Amazon S3<br/>point-cloud objects<br/>key = captures/&lt;runId&gt;.ply"]
        lam["NotifyLambda<br/>Story 3: announce capture"]
        iot["AWS IoT Core (MQTT)<br/>topic: captures/new"]
        iam["AWS IAM<br/>upload / publish / read policies"]
    end

    subgraph clients["Client applications (Java / Swing)"]
        dash["Dashboard<br/>Story 4: display new capture<br/>Story 5: warning region"]
        replay["ReplayClient<br/>Story 6: retrieve by run ID"]
    end

    cam -->|RGB image sequence| cap
    cap -->|point-cloud file + runId| up
    up -->|PutObject| s3
    s3 -->|ObjectCreated event| lam
    lam -->|publish runId + key| iot
    iot -->|MQTT notification| dash
    dash -->|GetObject by key| s3
    replay -->|GetObject by runId key| s3
    iam -.authorizes.- up
    iam -.authorizes.- lam
    iam -.authorizes.- dash
    iam -.authorizes.- replay
```

### Container responsibilities

- **CaptureService (C++).** Records or reads a sequence of RGB images of a stationary
  scene and reconstructs a point cloud with OpenCV (feature detection and matching,
  camera pose estimation, triangulation). Assigns a run ID and capture timestamp.
  Writes a point-cloud file in the agreed PLY format. *Story 1.*
- **CaptureUploader.** Uploads the point-cloud file to S3 under a predictable key
  derived from the run ID. May be part of the capture process or a thin adjacent
  step. *Story 2.*
- **Amazon S3.** Durable store for point-cloud objects. The single source of truth both
  clients read from. No separate database for the MVP; the key encodes the run ID.
- **NotifyLambda.** Triggered by an S3 `ObjectCreated` event. Publishes a small MQTT
  notification (run ID + S3 key, not the point-cloud data) to IoT Core. This decouples
  capture from notification. *Story 3.*
- **AWS IoT Core.** MQTT broker that delivers the "new capture" notification to
  subscribed clients.
- **Dashboard (Java/Swing).** Subscribes to the notification topic, fetches the new
  capture from S3, renders the point cloud, draws the warning region, runs the
  proximity check, and highlights points inside the region. *Stories 4 and 5.*
- **ReplayClient (Java/Swing).** Takes a run ID entered by the user, computes the S3
  key, fetches the same capture, and renders it with the same warning-region
  configuration. *Story 6.*
- **AWS IAM.** Policies granting: the uploader `s3:PutObject`, the Lambda
  `s3:GetObject` + `iot:Publish`, and clients `s3:GetObject` on the captures prefix.

## 4. Component view (client side)

The `ProximityAnalyzer` is written behind a plain interface so it is testable without a
GUI or the network, and reused identically by the dashboard and the replay client.

```mermaid
graph TB
    subgraph shared["Shared client library"]
        model["CaptureMeta<br/>runId, timestamp, s3Key"]
        pc["PointCloud<br/>List&lt;Point3D&gt;"]
        region["WarningRegion<br/>bounds + contains(Point3D)"]
        analyzer["ProximityAnalyzer<br/>Story 5: analyze(cloud, region)"]
        result["ProximityResult<br/>flaggedPoints, status"]
        loader["S3CaptureLoader<br/>load(runId) -> PointCloud"]
    end

    subgraph dashApp["Dashboard"]
        sub["CaptureSubscriber<br/>MQTT listener"]
        dview["PointCloudView<br/>renders cloud + region + highlights"]
    end

    subgraph replayApp["ReplayClient"]
        input["RunIdInput"]
        rview["PointCloudView"]
    end

    sub -->|runId, key| loader
    input -->|runId| loader
    loader --> pc
    pc --> analyzer
    region --> analyzer
    analyzer --> result
    result --> dview
    result --> rview
    pc --> dview
    pc --> rview
```

## 5. Key scenarios

### 5.1 Live capture and display (stories 1–5)

```mermaid
sequenceDiagram
    participant Cam as RGB camera
    participant Cap as CaptureService
    participant S3 as Amazon S3
    participant Lam as NotifyLambda
    participant IoT as IoT Core (MQTT)
    participant Dash as Dashboard

    Cam->>Cap: RGB image sequence
    Cap->>Cap: reconstruct point cloud (OpenCV), assign runId + timestamp (story 1)
    Cap->>S3: PutObject captures/<runId>.ply (story 2)
    S3-->>Lam: ObjectCreated event
    Lam->>IoT: publish {runId, key} to captures/new (story 3)
    IoT-->>Dash: notification
    Dash->>S3: GetObject captures/<runId>.ply
    S3-->>Dash: point-cloud file
    Dash->>Dash: render cloud + warning region (story 4)
    Dash->>Dash: analyze proximity, highlight inside points (story 5)
```

### 5.2 Retrieve a past capture by run ID (story 6)

```mermaid
sequenceDiagram
    participant User
    participant Replay as ReplayClient
    participant S3 as Amazon S3

    User->>Replay: enter runId
    Replay->>Replay: key = captures/<runId>.ply
    Replay->>S3: GetObject key
    S3-->>Replay: point-cloud file
    Replay->>Replay: render + analyze with same warning region
```

## 6. Capture artifact contract (the shared seam)

This is the single interface the two work slices meet at. Confirm concrete values
together before implementation starts.

- **Run ID.** String, URL- and key-safe. Proposed: `yyyyMMddTHHmmssZ-<shortRand>`
  (e.g. `20261129T101532Z-a1b2`). Carries the capture time and stays unique.
- **S3 key.** `captures/<runId>.ply` in a single bucket. Deriving the key from the run
  ID is what lets story 6 retrieve without a database.
- **Point-cloud file format.** Proposed: ASCII PLY (`.ply`) with XYZ points, or a
  documented CSV of `x,y,z` per line as a fallback. Pick one and document the exact
  header in [`capture-format.md`](./capture-format.md) once agreed.
- **Notification payload.** JSON `{"runId": "...", "key": "captures/<runId>.ply",
  "capturedAt": "<iso8601>"}`. Small by design: it names the capture, it does not carry
  the points.
- **Warning region config.** An axis-aligned box relative to the camera:
  `{xMin,xMax,yMin,yMax,zMin,zMax}`. Shared by both clients so a capture produces the
  same verdict everywhere.

## 7. Technology choices

| Concern | Choice | Reason |
|---|---|---|
| Depth capture | Standard RGB camera + OpenCV | No depth camera available; reconstruct from an image sequence (Section 1). |
| Point-cloud store | Amazon S3 | Large unstructured payload; one source both clients read. |
| Capture notification | S3 event → Lambda → IoT Core | Decouples capture from notification; event-driven. |
| Client transport in | MQTT (IoT Core) | Asynchronous push of "new capture" fits a live dashboard. |
| Retrieval | S3 GetObject by key | No database needed for the MVP; key encodes the run ID. |
| Client UI | Java 17 + Swing | Consistent with the shared app's existing display panels. |
| Build | Maven (shared `pom.xml`) | Reuses the course project's AWS SDK v2, Jackson, JFreeChart. |

## 8. Decisions and assumptions

- **No database for the MVP.** The S3 key is derived from the run ID, so retrieval by
  run ID needs only S3. A DynamoDB index is a later extension, not MVP scope.
- **Notifications carry references, not data.** The MQTT message names the capture; the
  bytes stay in S3. This keeps the broker light and the two read paths identical.
- **Analysis is a pure function.** `ProximityAnalyzer.analyze(cloud, region)` has no
  GUI or network dependency, so it is unit-testable and shared by both clients.
- **Clients render surfaces visible to the camera only.** A capture describes what the
  camera could see; occluded geometry is out of scope.
- **Degraded mode.** If the cloud is unavailable, a client can load a point-cloud file
  from local disk through the same `S3CaptureLoader` interface, so the render and
  analysis still demonstrate end to end.

## 9. Testing strategy

- **Story 1:** given a bundled sequence of images of a stationary scene, the
  reconstruction produces a nonempty PLY file in the agreed format, loadable by the
  dashboard. The documented capture procedure (how many images, camera motion) lives in
  [`capture-format.md`](./capture-format.md). Because reconstruction quality is
  uncertain, the pipeline is also validated independently with a committed **sample
  cloud** (see build order in Section 1), so stories 2–6 are testable before story 1 is
  finished.
- **Story 2:** an uploaded capture appears in S3 under the key derived from its run ID.
- **Story 3:** an `ObjectCreated` event produces exactly one notification naming that
  run ID and key.
- **Story 5 (the testable core):** `ProximityAnalyzer` returns `WARNING` with the
  expected flagged points for a cloud with points inside the region, and `SAFE` for a
  cloud clear of it, including a boundary point exactly on the region edge.
- **Story 6:** entering a run ID retrieves the same bytes and reproduces the same
  verdict the dashboard showed.
- **End to end:** capture with an object inside the region yields a warning on the
  dashboard and the same warning on the replay client; an object outside yields no
  warning.

## 10. Open items to confirm (from the proposal)

- AWS account: course-provided or team-owned.
- Exact point-cloud file format and PLY vs CSV (Section 6).
- Capture technique confirmed: image-based OpenCV reconstruction from a standard
  camera (Section 1), since no depth camera is available. Reconstruction scale is
  ambiguous without a reference object; decide whether the demo needs metric scale or
  only relative geometry.
- Capture language confirmed C++ (Section 1): OpenCV's SfM module is C++ only.
- Camera/robot coordinate alignment — only relevant to the robot-arm extension, out of
  MVP scope.
