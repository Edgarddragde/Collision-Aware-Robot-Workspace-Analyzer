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
Here are the directories that were created and who worked on what. 
### Edgar:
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

[Story 2](#2) — **IMPLEMENTED**

[Story 3](#3) — **IMPLEMENTED**

[Story 4](#4) — **IMPLEMENTED**

[Story 5](#5) — **IMPLEMENTED**

[Story 6](#6) — **IMPLEMENTED**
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

[Video Link]()