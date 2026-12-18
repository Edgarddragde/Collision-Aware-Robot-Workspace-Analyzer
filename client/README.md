# Dashboard client

The Java Swing client retrieves PLY point-cloud captures from S3, displays a robot
arm from MQTT pose updates, and highlights points inside a warning region. It
can also listen for AWS IoT notifications and load new captures automatically.

## Requirements

- JDK 21 and Maven; check the Java version Maven uses with `mvn -version`.
- A graphical desktop (or GUI support in WSL).
- An S3 bucket containing captures and AWS credentials with permission to read
  them. The AWS SDK can use environment credentials or an AWS profile.
- A running robot simulator or pose publisher for the arm overlay.
- For Live AWS mode, an AWS IoT endpoint, device certificate, and private key.

## Configuration

Set these environment variables before starting the dashboard:

| Variable | Purpose |
| --- | --- |
| `CAPTURE_BUCKET` | S3 bucket containing captures. |
| `AWS_REGION` | Region of the S3 bucket. |
| `ROBOT_SESSION_ID` | Simulator session ID used for robot pose updates. |
| `ROBOT_MQTT_BROKER` | Optional robot broker; defaults to `wss://broker.hivemq.com:8884/mqtt`. |
| `WARNING_REGION` | Optional bounds in metres: `xmin,xmax,ymin,ymax,zmin,zmax`. |
| `IOT_ENDPOINT` | AWS IoT data endpoint host, required for Live AWS. |
| `IOT_TOPIC` | Capture notification topic; defaults to `captures/new`. |
| `IOT_CERTIFICATE` | Path to the IoT device certificate, required for Live AWS. |
| `IOT_PRIVATE_KEY` | Path to the unencrypted PKCS#8 private key, required for Live AWS. |

The robot topic is `rover/play/<session-id>/pose/state`. Connect the simulator
to its MQTT broker and copy the ID from its session topic prefix into
`ROBOT_SESSION_ID`.

For environment-based AWS credentials, provide `AWS_ACCESS_KEY_ID` and
`AWS_SECRET_ACCESS_KEY`, plus `AWS_SESSION_TOKEN` for temporary credentials.
Keep credentials and keys out of version control. A local `.env` file can hold
these values, but Java does not load it automatically.

## Build and run

Run the commands from the repository root. Build both Maven modules first:

```bash
mvn install
```

In WSL or another Bash shell, load your `.env` file and start the client:

```bash
set -a
source .env
set +a
mvn -q -f client/pom.xml dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt
java -cp "client/target/analyzer-client-1.0.jar:$(cat /tmp/cp.txt)" DashBoard
```

Alternatively, use the repository's VS Code Java launch configuration with
`envFile` set to `${workspaceFolder}/.env`. Start the dashboard from **Run and
Debug**. The environment file must exist on the machine or WSL instance running
the Java process.

Run the project tests from the repository root with `mvn test`.

## Using the dashboard

- Select **AWS S3** and pick a run from **Saved captures** to load it. The list
  shows every capture under `captures/` in the bucket, newest first, with its save
  time; click **Refresh list** after uploading. You can also type a run ID and click
  **Retrieve**. In Live AWS mode, each new capture is added to the top of the list
  as its notification arrives. See the [capture format](../docs/architecture/capture-format.md) for
  the S3 key and PLY contract.
- Select **Live AWS** to listen for capture notifications and fetch each new
  capture from S3. Starting with `--aws` also selects this mode.
- The **Robot arm** panel shows connection and pose status. The simulator must
  be connected and publishing on the configured session before the arm appears.
- Set warning bounds and camera position and rotation in the sidebar. Apply the
  camera transform to align the capture with the robot coordinate system.
  Proximity messages also appear in the console.

If a capture cannot be retrieved, check the displayed error, bucket, region,
credentials, and run ID. If the arm says it is waiting for state, check the
simulator connection and session ID, then retry the robot connection.
