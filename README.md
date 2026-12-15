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

## Configure AWS credentials

Credentials are never stored in the repo. Copy the template and fill it in locally:

```bash
cp .env.example .env          # .env is gitignored
# edit .env with your keys, region, bucket, and IoT endpoint
set -a; source .env; set +a   # load into the current shell
```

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
