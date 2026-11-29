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
