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
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;
import java.time.Instant;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** Tests capture retrieval, coordinate handling, and proximity analysis. */
class ClientTest {
    @Test void cameraAlignmentTransformsOriginalPointsAndUpdatesWarnings() {
        PointCloud original = new PointCloud(List.of(new Point3D(1, 1, 0)));
        CameraTransform transform = new CameraTransform(0.5, 0, 0, 0, 0, 90, true);
        Point3D point = original.transform(transform).getPoints().get(0);
        assertEquals(1.5, point.getX(), 1e-9);
        assertEquals(1, point.getY(), 1e-9);
        assertEquals(0, point.getZ(), 1e-9);
        assertEquals(1, original.getPoints().get(0).getX(), 1e-9);
        assertTrue(new WarningRegion(1.4, 1.6, 0.9, 1.1, -0.1, 0.1).contains(point));
        assertThrows(IllegalArgumentException.class, () -> new CameraTransform(Double.NaN, 0, 0, 0, 0, 0, false));
    }

    @Test void independentReplayInstancesReproduceInsideAndOutsideResults() throws Exception {
        WarningRegion region = ClientConfig.parseWarningRegion("-0.5,0.5,-0.5,0.5,0.2,1.0");
        ReplayClient.CaptureSource savedCaptures = runId -> {
            String point = runId.equals("inside") ? "0 0 0.5" : "1 0 0.5";
            String ply = "ply\nformat ascii 1.0\nelement vertex 1\nproperty float x\nproperty float y\nproperty float z\nend_header\n" + point + "\n";
            return PointCloud.fromPly(new ByteArrayInputStream(ply.getBytes(StandardCharsets.US_ASCII)));
        };
        ReplayClient live = new ReplayClient(savedCaptures);
        ReplayClient replay = new ReplayClient(savedCaptures);
        for (String id : List.of("inside", "outside")) {
            boolean expected = id.equals("inside");
            assertEquals(expected, live.analyze(live.retrieve(id), region).hasWarning());
            assertEquals(expected, replay.analyze(replay.retrieve(id), region).hasWarning());
        }
    }

    @Test void configuredCameraRegionWorksWithConvertedCaptureCoordinates() {
        WarningRegion region = ClientConfig.parseWarningRegion("-0.5,0.5,-0.5,0.5,0.2,1.0").toMillimetres();
        PointCloud cloud = new PointCloud(List.of(new Point3D(0, 0, 0.2), new Point3D(0, 0, 1.1))).toMillimetres();
        assertEquals(List.of(cloud.getPoints().get(0)), new ProximityAnalyzer().analyze(cloud, region).getFlaggedPoints());
        assertThrows(IllegalArgumentException.class, () -> ClientConfig.parseWarningRegion("1,0,0,1,0,1"));
    }

    @Test void convertingCloudAndArmToMillimetresPreservesProximity() {
        PointCloud metres = new PointCloud(List.of(new Point3D(0.05, 0, 0.2), new Point3D(0.3, 0, 0.2)));
        WarningRegion arm = new WarningRegion(List.of(new Point3D(0, 0, 0), new Point3D(0, 0, 0.4)), 0.1);
        PointCloud millimetres = metres.toMillimetres();
        WarningRegion armMillimetres = arm.toMillimetres();
        assertEquals(50, millimetres.getPoints().get(0).getX(), 1e-9);
        assertEquals(100, armMillimetres.getRadius(), 1e-9);
        assertEquals(1, new ProximityAnalyzer().analyze(millimetres, armMillimetres).getFlaggedCount());
        assertEquals(new ProximityAnalyzer().analyze(metres, arm).getFlaggedCount(),
            new ProximityAnalyzer().analyze(millimetres, armMillimetres).getFlaggedCount());
    }

    @Test void robotPoseTracksArmAndChecksReportedFlange() throws Exception {
        RobotPose pose = RobotPose.fromJson("{\"j1\":0,\"j2\":-1.5707963267948966,\"j3\":1.6580627893946132,\"j4\":-1.6580627893946132,\"j5\":-1.5707963267948966,\"j6\":0,\"xyz\":{\"x\":-297.7387,\"y\":-131.05,\"z\":284.7184}}");
        WarningRegion region = pose.warningRegion(0.1);
        assertTrue(region.contains(new Point3D(-0.2977387, -0.13105, 0.2847184)));
        assertTrue(region.contains(new Point3D(0, 0, 0.25)));
        assertFalse(region.contains(new Point3D(1, 1, 1)));
        assertThrows(IOException.class, () -> RobotPose.fromJson("{\"xyz\":{\"x\":0,\"y\":0}}"));
        assertThrows(IOException.class, () -> new RobotPose(1, 1, 1, pose.joints()).warningRegion(0.1));
    }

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

    @Test void invalidRunIdNeverReachesS3() {
        S3Client stub = (S3Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {S3Client.class}, (proxy, method, args) -> {
            throw new AssertionError("S3 must not be called for invalid IDs");
        });
        ReplayClient replay = new ReplayClient(new S3CaptureLoader(stub, "bucket"));
        assertThrows(IllegalArgumentException.class, () -> replay.retrieve(""));
        assertThrows(IllegalArgumentException.class, () -> replay.retrieve("invalid/id"));
    }

    @Test void listingCapturesReadsEveryPageSkipsOtherKeysAndSortsNewestFirst() {
        List<ListObjectsV2Request> requests = new java.util.ArrayList<>();
        S3Client stub = (S3Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {S3Client.class}, (proxy, method, args) -> {
            if (!method.getName().equals("listObjectsV2")) throw new AssertionError("unexpected call " + method.getName());
            ListObjectsV2Request request = (ListObjectsV2Request) args[0];
            requests.add(request);
            if (request.continuationToken() == null) {
                return ListObjectsV2Response.builder().isTruncated(true).nextContinuationToken("page-2").contents(
                    S3Object.builder().key("captures/old-run.ply").lastModified(Instant.parse("2026-12-14T10:00:00Z")).build(),
                    S3Object.builder().key("captures/notes.txt").lastModified(Instant.parse("2026-12-17T10:00:00Z")).build()).build();
            }
            return ListObjectsV2Response.builder().isTruncated(false).contents(
                S3Object.builder().key("captures/new-run.ply").lastModified(Instant.parse("2026-12-18T10:00:00Z")).build(),
                S3Object.builder().key("captures/nested/run.ply").lastModified(Instant.parse("2026-12-18T11:00:00Z")).build()).build();
        });
        List<CaptureSummary> captures = new S3CaptureLoader(stub, "bucket").listCaptures();
        assertEquals(List.of("new-run", "old-run"), captures.stream().map(CaptureSummary::runId).toList());
        assertEquals(2, requests.size());
        assertEquals("bucket", requests.get(0).bucket());
        assertEquals("captures/", requests.get(0).prefix());
        assertEquals("page-2", requests.get(1).continuationToken());
        assertTrue(captures.get(0).toString().startsWith("new-run"));
    }

    @Test void retrievalFailureIsNotReportedAsAValidCapture() {
        S3Client stub = (S3Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {S3Client.class}, (proxy, method, args) -> {
            throw S3Exception.builder().statusCode(403).message("Access denied").build();
        });
        ReplayClient replay = new ReplayClient(new S3CaptureLoader(stub, "bucket"));
        S3Exception error = assertThrows(S3Exception.class, () -> replay.retrieve("run-1"));
        assertEquals(403, error.statusCode());
    }

    @Test void replayHelperAnalyzesRetrievedCloudWithUpdatedRegions() throws Exception {
        Point3D point = new Point3D(1, 2, 3);
        ReplayClient replay = new ReplayClient(runId -> new PointCloud(List.of(point)));
        PointCloud cloud = replay.retrieve("run-1");
        assertTrue(replay.analyze(cloud, new WarningRegion(0, 2, 1, 3, 2, 4)).hasWarning());
        assertFalse(replay.analyze(cloud, new WarningRegion(4, 5, 4, 5, 4, 5)).hasWarning());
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

    @Test void recorderOutputReplaysWithTimingAndRobotPose() throws Exception {
        java.io.StringWriter out = new java.io.StringWriter();
        long[] now = {1_000};
        try (FrameRecorder recorder = new FrameRecorder(out, () -> now[0])) {
            recorder.append(new PointCloud(List.of(new Point3D(0, 0, 0.5))), null);
            now[0] += 100;
            recorder.append(new PointCloud(List.of(new Point3D(1, 0, 0.5), new Point3D(0, 0, 0.6))), "{\"joints\":[0,1]}");
            assertEquals(2, recorder.frameCount());
        }
        FrameRecording replay = FrameRecording.read(new ByteArrayInputStream(out.toString().getBytes(StandardCharsets.UTF_8)));
        assertEquals(2, replay.size());
        assertEquals(100, replay.durationMs());
        assertNull(replay.get(0).robotPose());
        assertEquals("{\"joints\":[0,1]}", replay.get(1).robotPose());
        assertEquals(1, replay.get(1).cloud().getPoints().get(0).getX(), 1e-9);
        WarningRegion region = ClientConfig.parseWarningRegion("-0.5,0.5,-0.5,0.5,0.2,1.0");
        ReplayClient analyzer = new ReplayClient(runId -> { throw new IOException("unused"); });
        assertTrue(analyzer.analyze(replay.get(0).cloud(), region).hasWarning());
        assertEquals(1, analyzer.analyze(replay.get(1).cloud(), region).getFlaggedCount());
    }

    @Test void recordingReadsRealSenseStyleFramesAndRejectsBadPoints() throws Exception {
        String jsonl = "{\"frame\":7,\"timestamp_ms\":700,\"points\":[[0.1,-0.2,1.5,255,220,40]]}\n\n"
            + "{\"frame\":8,\"timestamp_ms\":800,\"points\":[[0.2,-0.2,1.5,255,220,40]]}\n";
        FrameRecording recording = FrameRecording.read(new ByteArrayInputStream(jsonl.getBytes(StandardCharsets.UTF_8)));
        assertEquals(2, recording.size());
        assertEquals(7, recording.get(0).index());
        assertEquals(1.5, recording.get(0).cloud().getPoints().get(0).getZ(), 1e-9);
        for (String bad : new String[] {"", "{\"points\":[[1,2]]}", "{\"points\":[[1,\"a\",3]]}", "not json", "{\"frame\":0}"}) {
            assertThrows(IOException.class, () -> FrameRecording.read(new ByteArrayInputStream(bad.getBytes(StandardCharsets.UTF_8))), bad);
        }
    }
}
