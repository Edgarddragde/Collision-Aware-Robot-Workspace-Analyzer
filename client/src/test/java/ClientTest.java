import static org.junit.jupiter.api.Assertions.*;

import edu.calpoly.analyzer.capture.CaptureNotification;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

class ClientTest {
    @Test void loadsTheSharedS3KeyAndParsesPly() throws Exception {
        String ply = "ply\nformat ascii 1.0\nelement vertex 1\nproperty float x\nproperty float y\nproperty float z\nend_header\n1 2 3\n";
        AtomicReference<GetObjectRequest> request = new AtomicReference<>();
        S3Client stub = (S3Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {S3Client.class}, (proxy, method, args) -> {
            if (method.getName().equals("getObject")) {
                request.set((GetObjectRequest) args[0]);
                return new ResponseInputStream<>(GetObjectResponse.builder().build(), AbortableInputStream.create(new ByteArrayInputStream(ply.getBytes(StandardCharsets.US_ASCII))));
            }
            return null;
        });
        PointCloud cloud = new S3CaptureLoader(stub, "bucket").load("run-1");
        assertEquals("captures/run-1.ply", request.get().key());
        assertEquals("bucket", request.get().bucket());
        assertEquals(1, cloud.size());
        assertEquals(2, cloud.getPoints().get(0).getY());
    }

    @Test void missingRunIdHasClearError() {
        S3Client stub = (S3Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {S3Client.class}, (proxy, method, args) -> {
            throw NoSuchKeyException.builder().message("missing").build();
        });
        IOException error = assertThrows(IOException.class, () -> new S3CaptureLoader(stub, "bucket").load("missing"));
        assertTrue(error.getMessage().contains("Unknown run ID"));
    }

    @Test void notificationMatchesAwsContract() throws Exception {
        CaptureNotification notification = new ObjectMapper().readValue("{\"runId\":\"run-1\",\"key\":\"captures/run-1.ply\",\"capturedAt\":\"2026-01-01T00:00:00Z\"}", CaptureNotification.class);
        assertEquals("run-1", notification.runId());
        assertEquals("captures/run-1.ply", notification.key());
    }

    @Test void regionIncludesBoundaryAndExcludesOutsidePoints() {
        WarningRegion region = new WarningRegion(0, 1, 0, 1, 0, 1);
        Point3D inside = new Point3D(0.5, 0.5, 0.5), boundary = new Point3D(1, 0, 0), outside = new Point3D(2, 0, 0);
        ProximityAnalyzer analyzer = new ProximityAnalyzer();
        ProximityResult warning = analyzer.analyze(new PointCloud(List.of(inside, boundary, outside)), region);
        assertTrue(warning.hasWarning());
        assertEquals(List.of(inside, boundary), warning.getFlaggedPoints());
        assertFalse(analyzer.analyze(new PointCloud(List.of(outside)), region).hasWarning());
    }
}
