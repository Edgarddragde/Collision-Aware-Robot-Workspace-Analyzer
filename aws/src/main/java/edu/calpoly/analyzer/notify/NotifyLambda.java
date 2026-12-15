package edu.calpoly.analyzer.notify;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.S3EventNotificationRecord;

import edu.calpoly.analyzer.capture.CaptureKey;
import edu.calpoly.analyzer.capture.CaptureNotification;
import software.amazon.awssdk.services.iotdataplane.IotDataPlaneClient;
import software.amazon.awssdk.services.iotdataplane.IotDataPlaneClientBuilder;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Story 3: announce a saved capture. Triggered by an S3 {@code ObjectCreated}
 * event on the captures bucket. For each new {@code captures/<runId>.ply} object,
 * it derives the run ID from the key and publishes a small MQTT notification to
 * AWS IoT Core. The notification names the capture; it never carries the
 * point-cloud data.
 *
 * <p>Configuration comes from environment variables so nothing is hard-coded:
 * <ul>
 *   <li>{@code IOT_TOPIC} - the MQTT topic, default {@code captures/new}.</li>
 *   <li>{@code IOT_ENDPOINT} - the account's IoT data endpoint host (set at deploy).</li>
 * </ul>
 */
public class NotifyLambda implements RequestHandler<S3Event, String> {

    private static final String DEFAULT_TOPIC = "captures/new";

    private final CaptureNotifier notifier;

    /** Production constructor: builds the IoT client from environment configuration. */
    public NotifyLambda() {
        this(buildNotifierFromEnv());
    }

    /** Test constructor: inject a notifier backed by a stub IoT client. */
    public NotifyLambda(CaptureNotifier notifier) {
        this.notifier = notifier;
    }

    @Override
    public String handleRequest(S3Event event, Context context) {
        int published = 0;
        for (S3EventNotificationRecord record : event.getRecords()) {
            String rawKey = record.getS3().getObject().getKey();
            String key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8);

            String runId = CaptureKey.runIdFromKey(key);
            if (runId == null) {
                // Not a capture object (wrong prefix/extension); ignore it.
                if (context != null) {
                    context.getLogger().log("skipping non-capture key: " + key);
                }
                continue;
            }

            CaptureNotification notification =
                    CaptureNotification.forRunId(runId, Instant.now().toString());
            notifier.publish(notification);
            published++;
        }
        return "published " + published + " notification(s)";
    }

    private static CaptureNotifier buildNotifierFromEnv() {
        String topic = envOrDefault("IOT_TOPIC", DEFAULT_TOPIC);
        String endpoint = System.getenv("IOT_ENDPOINT");

        IotDataPlaneClientBuilder builder = IotDataPlaneClient.builder();
        if (endpoint != null && !endpoint.isBlank()) {
            builder = builder.endpointOverride(
                    java.net.URI.create("https://" + endpoint));
        }
        return new CaptureNotifier(builder.build(), topic);
    }

    private static String envOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
