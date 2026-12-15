import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;
import org.eclipse.paho.client.mqttv3.*;

/** Receives robot state independently of the capture notification connection. */
public class RobotStateSubscriber implements AutoCloseable {
    private final MqttAsyncClient client;
    private final String topic;
    private final String requestTopic;
    private final Consumer<String> state;
    private final Consumer<String> status;

    public RobotStateSubscriber(String broker, String topic, Consumer<String> state,
            Consumer<String> status) throws MqttException {
        this.topic = topic;
        this.requestTopic = topic.endsWith("/pose/state")
            ? topic.substring(0, topic.length() - "/state".length()) + "/get" : null;
        this.state = state;
        this.status = status;
        client = new MqttAsyncClient(broker, "dashboard-robot-" + UUID.randomUUID(), new org.eclipse.paho.client.mqttv3.persist.MemoryPersistence());
        client.setCallback(new MqttCallbackExtended() {
            public void connectComplete(boolean reconnect, String serverURI) {
                try {
                    client.subscribe(RobotStateSubscriber.this.topic, 0, null, new IMqttActionListener() {
                        public void onSuccess(IMqttToken token) {
                            status.accept("Connected; waiting for robot state");
                            if (requestTopic != null) {
                                try {
                                    String payload = "{\"requestId\":\"dashboard-" + UUID.randomUUID() + "\"}";
                                    client.publish(requestTopic, payload.getBytes(StandardCharsets.UTF_8), 0, false);
                                } catch (MqttException e) { status.accept("Robot pose request failed: " + e.getMessage()); }
                            }
                        }
                        public void onFailure(IMqttToken token, Throwable error) { status.accept("Robot subscription failed: " + error.getMessage()); }
                    });
                } catch (MqttException e) { status.accept("Robot subscription failed: " + e.getMessage()); }
            }
            public void connectionLost(Throwable cause) { status.accept("Robot disconnected; reconnecting: " + cause.getMessage()); }
            public void deliveryComplete(IMqttDeliveryToken token) { }
            public void messageArrived(String receivedTopic, MqttMessage message) {
                state.accept(new String(message.getPayload(), StandardCharsets.UTF_8));
            }
        });
    }

    public void start() throws MqttException {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        client.connect(options).waitForCompletion(10000);
    }

    public void close() throws MqttException {
        if (client.isConnected()) client.disconnect().waitForCompletion(5000);
        client.close();
    }
}
