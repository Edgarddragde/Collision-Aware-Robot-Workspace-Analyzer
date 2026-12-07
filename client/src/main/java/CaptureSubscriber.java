import com.fasterxml.jackson.databind.ObjectMapper;
import edu.calpoly.analyzer.capture.CaptureKey;
import edu.calpoly.analyzer.capture.CaptureNotification;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Consumer;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.eclipse.paho.client.mqttv3.*;

public class CaptureSubscriber implements AutoCloseable {
    private final MqttAsyncClient client;
    private final String topic;
    private final Consumer<CaptureNotification> handler;
    private final Consumer<String> status;
    private final MqttConnectOptions options;
    private static final ObjectMapper JSON = new ObjectMapper();

    public CaptureSubscriber(String endpoint, String topic, Path cert, Path key,
            Consumer<CaptureNotification> handler, Consumer<String> status) throws Exception {
        this.topic = topic;
        this.handler = handler;
        this.status = status;
        client = new MqttAsyncClient("ssl://" + endpoint + ":8883", "dashboard-" + UUID.randomUUID());
        options = new MqttConnectOptions();
        options.setSocketFactory(socketFactory(cert, key));
        options.setHttpsHostnameVerificationEnabled(true);
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        client.setCallback(new MqttCallbackExtended() {
            public void connectComplete(boolean reconnect, String serverURI) {
                try {
                    client.subscribe(topic, 1, null, new IMqttActionListener() {
                        public void onSuccess(IMqttToken token) { status.accept("Listening for captures"); }
                        public void onFailure(IMqttToken token, Throwable error) { status.accept("MQTT subscription failed: " + error.getMessage()); }
                    });
                } catch (MqttException e) { status.accept("MQTT subscription failed: " + e.getMessage()); }
            }
            public void connectionLost(Throwable cause) { status.accept("MQTT disconnected; reconnecting: " + cause.getMessage()); }
            public void deliveryComplete(IMqttDeliveryToken token) { }
            public void messageArrived(String receivedTopic, MqttMessage message) {
                try {
                    CaptureNotification notification = JSON.readValue(message.getPayload(), CaptureNotification.class);
                    if (!CaptureKey.forRunId(notification.runId()).equals(notification.key())) throw new IllegalArgumentException("Notification key does not match run ID");
                    handler.accept(notification);
                } catch (Exception e) { status.accept("Invalid capture notification: " + e.getMessage()); }
            }
        });
    }

    public void start() throws MqttException {
        client.connect(options, null, new IMqttActionListener() {
            public void onSuccess(IMqttToken token) { }
            public void onFailure(IMqttToken token, Throwable error) { status.accept("MQTT connection failed: " + error.getMessage()); }
        });
    }

    private static javax.net.ssl.SSLSocketFactory socketFactory(Path certificatePath, Path keyPath) throws Exception {
        Certificate certificate;
        try (InputStream input = Files.newInputStream(certificatePath)) {
            certificate = CertificateFactory.getInstance("X.509").generateCertificate(input);
        }
        String pem = Files.readString(keyPath);
        if (!pem.contains("-----BEGIN PRIVATE KEY-----")) throw new IllegalArgumentException("IoT key must be an unencrypted PKCS#8 PEM private key");
        byte[] encoded = Base64.getMimeDecoder().decode(pem.replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", ""));
        PrivateKey key = KeyFactory.getInstance(certificate.getPublicKey().getAlgorithm()).generatePrivate(new PKCS8EncodedKeySpec(encoded));
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        store.setKeyEntry("client", key, new char[0], new Certificate[] {certificate});
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(store, new char[0]);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(managers.getKeyManagers(), null, null);
        return context.getSocketFactory();
    }

    public void close() throws MqttException {
        if (client.isConnected()) client.disconnect().waitForCompletion(5000);
        client.close();
    }
}
