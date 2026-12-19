## Collision-Aware-Robot-Workspace-Analyzer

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
Here are the directories that were created and who worked on what. 
### Edgard:
- [`capture/`](capture/README.md) — C++ / OpenCV camera capture and point-cloud
  reconstruction (story 1), with calibration and outlier removal.
- [`aws/`](aws/README.md) — Java module for S3 upload (story 2) and the IoT Core
  notification Lambda (story 3). Code and config only; deployed.
### Juan:  
- [`client/`](client/README.md) — Java module for displaying the live stream (story 4) from AWS and retriving any point cloud from an S3 bucket (story 6). Includes configurable warning display (story 5). 
- [`lidar_scanner`](lidar_scanner/README.md) — Python script to run a lidar scanner and upload captures to the S3 bucket. 

The original proposal this architecture follows is
[`final-project/UPDATED.md`](../5100-requirements/docs/final-project/UPDATED.md).

## Accomplishments and Stories
[Story 1](#1) — **IMPLEMENTED**
Edgard built the C++/OpenCV capture pipeline, which turns a sequence of camera images into a 3D point cloud saved as a PLY file. 
It also does camera calibration and removes outlier points, and it comes with tests, a sample cloud, 
and a real iPhone capture used as a test fixture.

[Story 2](#2) — **IMPLEMENTED**
Edgard wrote and deployed the Java S3 uploader, 
which saves each capture to S3 under its run ID. 
I also set up the IAM policies and the .env secrets template it needs.

[Story 3](#3) — **IMPLEMENTED**
Edgard built and deployed the Lambda that runs when a new capture lands in S3. 
It sends an MQTT message through AWS IoT Core so the dashboard knows a  new capture is ready.

[Story 4](#4) — **IMPLEMENTED**
Juan built the Java/Swing dashboard. It listens for new-capture messages from AWS IoT Core (MQTT), 
downloads the capture from S3, and draws the point cloud in 3D. 
He also wrote the Python LiDAR scanner script, which takes scans and uploads them to the S3 bucket.

[Story 5](#5) — **IMPLEMENTED**
Juan built the warning-region feature, which finds points inside a set region and highlights them on the dashboard. 
Users can change the warning area and the camera position from the dashboard, so the point cloud lines up correctly with the robot arm.

[Story 6](#6) — **IMPLEMENTED**
Juan built the replay client, which loads any past capture from S3 by its run ID. It shows the capture using the same warning-region settings as the live view.

## Build/Configure/Deploy
Clone the repo. If using VS code create a .vscode directory that has launch.json. 

```JSON
{ "version": "0.2.0",
  "configurations": [
    {
      "type": "java",
      "name": "DashBoard",
      "request": "launch",
      "mainClass": "DashBoard",
      "projectName": "edu.calpoly.analyzer-analyzer-client",
      "envFile": "${workspaceFolder}/.env"
    }
  ]
}
```
Refer to [Configure AWS credentials](#configure-aws-credentials) to set up the .env for the environment variables required. 

In the .env file create `ROBOT_SESSION_ID` and set it to the session id. refer to [MQTT Topics](#mqtt-topics) on how to connect. 

In the root directory on the terminal run:
```bash
mvn install
```
To run test do:
```bash
mvn test
```
Then run:
```bash
mvn -q -f client/pom.xml dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt
```
To fully display a working Dashboard run: 
```bash
java -cp "client/target/analyzer-client-1.0.jar:$(cat /tmp/cp.txt)" DashBoard
```

## MQTT Topics
To simulate the robot arm in the dashboard, we use [ROVER](https://javiergs.github.io/rover-web/). To connect to ROVER press connect, and get the session id from the session topic prefix.

**Broker:** `wss://broker.hivemq.com:8884/mqtt`

**Subscribe to:** `rover/play/[your_session_id]/pose/state`



## Configure AWS credentials

Credentials are never stored in the repo. Copy the template and fill it in locally:

```bash
cp .env.example .env          # .env is gitignored
# edit .env with your keys, region, bucket, and IoT endpoint
set -a; source .env; set +a   # load into the current shell
```
| Service | Responsibility |
|---|---|
| S3 | Stores point-cloud captures keyed by run ID |
| Lambda | Publishes notification after upload |
| IoT Core (MQTT) | Delivers capture notifications to the dashboard |
- **S3 (upload and retrieval):** `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`
  (plus `AWS_SESSION_TOKEN` for temporary credentials), `AWS_REGION`, and the bucket name.
  The AWS SDK's default credential chain picks these up; an `~/.aws` profile also works.
- **IoT Core (dashboard live mode):** `IOT_ENDPOINT`, plus `IOT_CERTIFICATE` and
  `IOT_PRIVATE_KEY` pointing to the Thing's certificate and key. Put those files in
  `certs/` (gitignored) or outside the repo. The key must be unencrypted PKCS#8; convert
  an RSA key downloaded from IoT Core with:

  ```bash
  openssl pkcs8 -topk8 -nocrypt -in private.pem.key -out certs/private.pkcs8.key
  ```

Check before committing: `git status` should never list `.env`, `*.pem`, `*.key`, or `certs/`.

## Record and replay frame streams

The dashboard can replay a recorded stream of point-cloud frames instead of a live camera,
and record what it shows so a session can be replayed later. Neither needs AWS.

**Format:** JSON Lines, one frame per line, coordinates in metres in the camera frame:

```json
{"frame":0,"timestamp_ms":0,"points":[[x,y,z,r,g,b], ...],"robot_pose":{...}}
```

Values after `x,y,z` (such as RGB) are ignored. `robot_pose` is optional; when it is present,
replay drives the arm overlay with it. The synthetic RealSense dataset
(`realsense_stream.jsonl`: 60 frames at 10 Hz, a yellow box moving past two static boxes)
uses this format.

- **Replay:** choose **Replay recording** under *Load a capture* and open a `.jsonl` file, or
  start the dashboard with `--replay path/to/stream.jsonl`. Frames play at their recorded
  timing. Use Play/Pause, Step, and Loop in the *Replay* card. Each frame goes through the
  camera transform and warning-region check just like a live capture.
- **Record:** press **Record frames** in the *Capture* card and choose a file (the default
  name is `session-<date>.jsonl`). Every cloud the dashboard displays after that is appended,
  with the latest robot pose, until you press **Stop recording**. Captures from S3,
  live AWS or a replay can all be recorded. Recordings store the raw camera-frame points,
  so a different camera transform or warning region can be applied when you replay one.
  Put them in `recordings/` (gitignored), which the file choosers open by default.

The RealSense dataset uses camera axes with Y pointing down. With the default identity
transform, a warning region of `X 0.4–0.9, Y 0.3–0.75, Z 1.2–1.7` flags the yellow box while
it is on the right of the frame and clears when it moves away. If you tick *Camera uses Y down*,
use `Y −0.75 to −0.3` instead.

## Backlog

Stories are tracked in [GitHub Issues](../../issues):

1. Reconstruct a point cloud from camera images
2. Save a capture to S3
3. Announce a saved capture
4. Display a new capture
5. Detect and display points in a warning region
6. Retrieve a capture by run ID

Here is a link to the [Github Project](https://github.com/users/Edgarddragde/projects/1/views/1)

## Demo
Here is the link to the youtube video demostrating how it all works.

[Video Link](https://drive.google.com/file/d/1XGMgMI-Fh4S0YVmjGNQJXnMYD2u0iTBh/view?usp=drivesdk)
