# AWS pipeline (stories 2 & 3)

Java module for the storage and notification half of the system:

- **Story 2 — save a capture to S3:** `CaptureUploader` / `UploadCli` push a
  point-cloud file to the captures bucket under `captures/<runId>.ply`.
- **Story 3 — announce a saved capture:** `NotifyLambda` is triggered by the S3
  `ObjectCreated` event and publishes an MQTT notification to AWS IoT Core naming
  the new capture.

The clients (stories 4-6, Juan) subscribe to IoT Core and read from S3. They are not
in this module.

> **Status: deployed and verified end to end** (upload → S3 → Lambda → IoT Core →
> dashboard) in `us-east-2`, with the Lambda `capture-notifier` and its role
> `capture-notifier-role`. No credentials are stored in this repo; see
> [Configure AWS credentials](../README.md#configure-aws-credentials).
> Both Java modules compile for Java 21, the newest Lambda Java runtime.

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
mvn test              # runs the unit tests (no AWS needed)
mvn clean package     # builds target/analyzer-aws-1.0.jar (shaded, for Lambda)
```

Always use `clean` after changing `maven.compiler.release`. Maven's incremental build
does not recompile unchanged sources, so classes built for a newer Java can stay in the
jar and fail on Lambda with `UnsupportedClassVersionError`.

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

## Deploy the notifier (story 3)

Fill in `<BUCKET>`, `<REGION>`, and `<ACCOUNT_ID>`. The commands below use the names
of the deployed resources: Lambda `capture-notifier` and role `capture-notifier-role`.
Run them from `aws/` with credentials loaded (`set -a; source ../.env; set +a`).

### Policy and config templates (`deploy/`)

Fill in the `<...>` placeholders in a copy of each file, then apply the copy. The
`fill` helper below writes the filled-in copies to `/tmp`:

| File | Used for | Placeholders |
|---|---|---|
| `iam-lambda-policy.json` | Story 3: least-privilege execution policy for `NotifyLambda`. The Lambda reads nothing from S3 (the event carries the key); it only publishes to IoT and writes logs. | `<REGION>`, `<ACCOUNT_ID>` |
| `iam-uploader-policy.json` | Story 2: least-privilege policy for whatever identity uploads captures (`s3:PutObject` on `captures/*`). | `<BUCKET>` |
| `iam-client-read-policy.json` | Stories 4-6: read-only access for the dashboard and replay client to fetch captures (`s3:GetObject`) and list them for the Saved captures box (`s3:ListBucket`, limited to the `captures/` prefix). IoT `Connect`/`Subscribe`/`Receive` is granted separately, by the IoT policy on the dashboard's certificate. | `<BUCKET>` |
| `s3-notification.json` | Story 3: triggers the `capture-notifier` Lambda on new `.ply` objects under `captures/`. S3 must first be allowed to invoke the Lambda (step 5). | `<REGION>`, `<ACCOUNT_ID>` |

```bash
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
fill() { sed -e "s/<REGION>/$AWS_REGION/g" -e "s/<ACCOUNT_ID>/$ACCOUNT_ID/g" \
             -e "s/<BUCKET>/$CAPTURE_BUCKET/g" "deploy/$1" > "/tmp/$1"; }
fill iam-lambda-policy.json; fill s3-notification.json
```

1. **Create the bucket** (or use the course-provided one). The IoT topic
   `captures/new` needs no setup; it exists once something publishes to it.

2. **Create the Lambda execution role** and attach the filled-in
   `deploy/iam-lambda-policy.json`:

   ```bash
   aws iam create-role --role-name capture-notifier-role \
     --assume-role-policy-document '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"lambda.amazonaws.com"},"Action":"sts:AssumeRole"}]}'

   aws iam put-role-policy --role-name capture-notifier-role \
     --policy-name capture-notifier-policy \
     --policy-document file:///tmp/iam-lambda-policy.json
   ```

3. **Package and create the Lambda** (Java 21 runtime). If this fails with "role
   cannot be assumed", wait about 10 seconds for the new role to propagate and retry.

   ```bash
   mvn clean package
   aws lambda create-function \
     --function-name capture-notifier \
     --runtime java21 --handler edu.calpoly.analyzer.notify.NotifyLambda::handleRequest \
     --role arn:aws:iam::<ACCOUNT_ID>:role/capture-notifier-role \
     --timeout 30 --memory-size 512 \
     --zip-file fileb://target/analyzer-aws-1.0.jar \
     --environment "Variables={IOT_TOPIC=captures/new,IOT_ENDPOINT=<iot-endpoint-host>}"
   ```

   512 MB gives Java a faster cold start than 256 MB. Get the IoT endpoint host with
   `aws iot describe-endpoint --endpoint-type iot:Data-ATS`. To redeploy after a code
   change:

   ```bash
   mvn clean package
   aws lambda update-function-code --function-name capture-notifier \
     --zip-file fileb://target/analyzer-aws-1.0.jar
   ```

4. **Attach the other IAM policies** from `deploy/` (filled in with `fill`):
   - `iam-uploader-policy.json` to the uploading identity.
   - `iam-client-read-policy.json` to the client identity.

5. **Let S3 invoke the Lambda, then wire the event.** Note that
   `put-bucket-notification-configuration` replaces the bucket's whole notification
   config, so check `get-bucket-notification-configuration` first if the bucket is shared.

   ```bash
   aws lambda add-permission --function-name capture-notifier \
     --statement-id s3invoke --action lambda:InvokeFunction \
     --principal s3.amazonaws.com \
     --source-arn arn:aws:s3:::<BUCKET> --source-account <ACCOUNT_ID>

   aws s3api put-bucket-notification-configuration \
     --bucket <BUCKET> \
     --notification-configuration file:///tmp/s3-notification.json
   ```

6. **Verify end to end:** start the dashboard in Live AWS mode (`DashBoard --aws`),
   wait for "Listening for captures", then upload a sample such as
   `../capture/samples/ant_in_warning.ply`. The dashboard should load it automatically
   and show a warning. If nothing arrives, check the Lambda's logs:

   ```bash
   aws logs filter-log-events --log-group-name /aws/lambda/capture-notifier \
     --start-time $(( ($(date +%s) - 300) * 1000 )) --query 'events[].message' --output text
   ```

## Validate the pipeline before real reconstruction (advisor guidance)

Use the sample cloud from the C++ component so the whole path is testable now:

```bash
../capture/build/capture --sample --out /tmp/sample.ply   # story 1 stand-in
# then upload /tmp/sample.ply with its printed runId (step: Upload a capture)
```
