package edu.calpoly.analyzer.notify;

import com.fasterxml.jackson.databind.ObjectMapper;

import edu.calpoly.analyzer.capture.CaptureNotification;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.iotdataplane.IotDataPlaneClient;
import software.amazon.awssdk.services.iotdataplane.model.PublishRequest;

/**
 * Publishes the "new capture" notification to an AWS IoT Core MQTT topic. Pulled
 * out of the Lambda handler so the publish logic is unit-testable with a stub
 * client and reusable. See docs/architecture/capture-format.md for the payload.
 */
public class CaptureNotifier {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final IotDataPlaneClient iot;
    private final String topic;

    public CaptureNotifier(IotDataPlaneClient iot, String topic) {
        this.iot = iot;
        this.topic = topic;
    }

    /** Serializes the notification and publishes it to the configured topic. */
    public void publish(CaptureNotification notification) {
        try {
            String json = MAPPER.writeValueAsString(notification);
            PublishRequest request = PublishRequest.builder()
                    .topic(topic)
                    .qos(1)
                    .payload(SdkBytes.fromUtf8String(json))
                    .build();
            iot.publish(request);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("failed to serialize notification", e);
        }
    }
}
