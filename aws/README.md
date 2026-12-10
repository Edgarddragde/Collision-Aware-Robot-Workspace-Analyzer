# AWS pipeline (stories 2 & 3)

Java module for the storage and notification half of the system:

- **Story 2 — save a capture to S3:** `CaptureUploader` / `UploadCli` push a
  point-cloud file to the captures bucket under `captures/<runId>.ply`.
- **Story 3 — announce a saved capture:** `NotifyLambda` is triggered by the S3
  `ObjectCreated` event and publishes an MQTT notification to AWS IoT Core naming
  the new capture.

The clients (stories 4-6, Juan) subscribe to IoT Core and read from S3. They are not
in this module.

> **Status: code and config only, not deployed.** Account ID, region, bucket, and IoT
> endpoint are placeholders to fill in at deploy time (pending the instructor's answer
> on which AWS account to use). No credentials are stored in this repo.
> The Java modules currently compile for Java 25, while the Lambda example below
> specifies Java 17. Resolve this runtime mismatch before deploying the Lambda.

## Layout

```
aws/
├── pom.xml
├── src/main/java/edu/calpoly/analyzer/
│   ├── capture/   CaptureKey, CaptureNotification, CaptureUploader, UploadCli
│   └── notify/    CaptureNotifier, NotifyLambda
├── src/test/java/...   contract + handler tests (no AWS calls)
└── deploy/        IAM policies and S3 notification config (templates)
```

## Build and test

```bash
cd aws
mvn test        # runs the unit tests (no AWS needed)
mvn package     # builds target/analyzer-aws-1.0.jar (shaded, for Lambda)
```

## The contract (shared with the C++ capture and the Java clients)

- Run ID -> key: `captures/<runId>.ply` (`CaptureKey.forRunId`), the inverse is
  `CaptureKey.runIdFromKey`. This matches `keyForRunId` in the C++ component.
- Notification payload (`CaptureNotification`), published to IoT topic `captures/new`:

  ```json
  { "runId": "...", "key": "captures/<runId>.ply", "capturedAt": "<iso8601>" }
  ```

See [`../docs/architecture/capture-format.md`](../docs/architecture/capture-format.md).

## Upload a capture (story 2)

With AWS credentials available via the usual chain (env vars, profile, or role):

```bash
java -cp target/analyzer-aws-1.0.jar edu.calpoly.analyzer.capture.UploadCli \
    --bucket <BUCKET> --region <REGION> \
    --run-id <runId> --file /path/to/out.ply
```

`<runId>` and the `.ply` come straight from the C++ capture program's output.

## Deploy the notifier (story 3) — to run tomorrow with real values

Fill in `<BUCKET>`, `<REGION>`, `<ACCOUNT_ID>`, `<LAMBDA_NAME>`, and the IoT endpoint.

1. **Create the bucket** (or use the course-provided one) and an **IoT topic**
   `captures/new`.

2. **Package and create the Lambda** (Java 17 runtime), handler
   `edu.calpoly.analyzer.notify.NotifyLambda::handleRequest`:

   ```bash
   mvn package
   aws lambda create-function \
     --function-name <LAMBDA_NAME> \
     --runtime java17 --handler edu.calpoly.analyzer.notify.NotifyLambda \
     --role arn:aws:iam::<ACCOUNT_ID>:role/<LAMBDA_ROLE> \
     --timeout 30 --memory-size 256 \
     --zip-file fileb://target/analyzer-aws-1.0.jar \
     --environment "Variables={IOT_TOPIC=captures/new,IOT_ENDPOINT=<iot-endpoint-host>}"
   ```

   Get the IoT endpoint host with
   `aws iot describe-endpoint --endpoint-type iot:Data-ATS`.

3. **Attach the IAM policies** from `deploy/`:
   - `iam-lambda-policy.json` to the Lambda execution role.
   - `iam-uploader-policy.json` to the uploading identity.
   - `iam-client-read-policy.json` to the client identity.

4. **Let S3 invoke the Lambda, then wire the event:**

   ```bash
   aws lambda add-permission --function-name <LAMBDA_NAME> \
     --statement-id s3invoke --action lambda:InvokeFunction \
     --principal s3.amazonaws.com \
     --source-arn arn:aws:s3:::<BUCKET>

   aws s3api put-bucket-notification-configuration \
     --bucket <BUCKET> \
     --notification-configuration file://deploy/s3-notification.json
   ```

5. **Verify end to end:** upload a capture (step above or the sample cloud) and
   confirm a message arrives on `captures/new` (e.g. the AWS IoT MQTT test client).

## Validate the pipeline before real reconstruction (advisor guidance)

Use the sample cloud from the C++ component so the whole path is testable now:

```bash
../capture/build/capture --sample --out /tmp/sample.ply   # story 1 stand-in
# then upload /tmp/sample.ply with its printed runId (step: Upload a capture)
```
