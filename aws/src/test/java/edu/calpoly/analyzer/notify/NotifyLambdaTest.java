package edu.calpoly.analyzer.notify;

import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.S3BucketEntity;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.S3Entity;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.S3EventNotificationRecord;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.S3ObjectEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.iotdataplane.IotDataPlaneClient;
import software.amazon.awssdk.services.iotdataplane.model.PublishRequest;
import software.amazon.awssdk.services.iotdataplane.model.PublishResponse;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotifyLambdaTest {

    /** Minimal stub IoT client that records what the Lambda tried to publish. */
    private static final class RecordingIot implements IotDataPlaneClient {
        final List<PublishRequest> published = new ArrayList<>();

        @Override
        public PublishResponse publish(PublishRequest request) {
            published.add(request);
            return PublishResponse.builder().build();
        }

        @Override
        public String serviceName() {
            return "iot-data-stub";
        }

        @Override
        public void close() {
        }
    }

    private static S3Event s3EventForKey(String key) {
        S3ObjectEntity object = new S3ObjectEntity(key, 10L, "etag", "version", "seq");
        S3BucketEntity bucket = new S3BucketEntity("bucket", null, "arn");
        S3Entity entity = new S3Entity("config", bucket, object, "1.0");
        S3EventNotificationRecord record = new S3EventNotificationRecord(
                "us-west-2", "ObjectCreated:Put", "aws:s3", "2026-11-29T10:15:32.000Z",
                "2.1", null, null, entity, null);
        return new S3Event(List.of(record));
    }

    @Test
    void publishesNotificationForCaptureObject() throws Exception {
        RecordingIot iot = new RecordingIot();
        CaptureNotifier notifier = new CaptureNotifier(iot, "captures/new");
        NotifyLambda lambda = new NotifyLambda(notifier);

        String result = lambda.handleRequest(
                s3EventForKey("captures/20261129T101532Z-a1b2.ply"), null);

        assertEquals("published 1 notification(s)", result);
        assertEquals(1, iot.published.size());

        PublishRequest req = iot.published.get(0);
        assertEquals("captures/new", req.topic());

        ObjectMapper mapper = new ObjectMapper();
        var node = mapper.readTree(req.payload().asUtf8String());
        assertEquals("20261129T101532Z-a1b2", node.get("runId").asText());
        assertEquals("captures/20261129T101532Z-a1b2.ply", node.get("key").asText());
        assertTrue(node.has("capturedAt"));
    }

    @Test
    void ignoresNonCaptureObjects() {
        RecordingIot iot = new RecordingIot();
        NotifyLambda lambda = new NotifyLambda(new CaptureNotifier(iot, "captures/new"));

        String result = lambda.handleRequest(s3EventForKey("logs/other.txt"), null);

        assertEquals("published 0 notification(s)", result);
        assertTrue(iot.published.isEmpty());
    }
}
