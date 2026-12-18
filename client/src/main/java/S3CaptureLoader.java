import edu.calpoly.analyzer.capture.CaptureKey;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** Retrieves and parses a capture from S3 by run ID, and lists the saved captures. */
public class S3CaptureLoader {
    private final S3Client s3;
    private final String bucket;

    public S3CaptureLoader(S3Client s3, String bucket) {
        if (s3 == null || bucket == null || bucket.isBlank()) throw new IllegalArgumentException("S3 client and bucket are required");
        this.s3 = s3;
        this.bucket = bucket;
    }

    public PointCloud load(String runId) throws IOException {
        String key = CaptureKey.forRunId(runId);
        try (InputStream input = s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build())) {
            PointCloud cloud = PointCloud.fromPly(input);
            if (cloud.size() == 0) throw new IOException("The point cloud is empty");
            return cloud;
        } catch (NoSuchKeyException e) {
            throw new IOException("Unknown run ID: " + runId, e);
        } catch (S3Exception e) {
            if (e.statusCode() == 404) throw new IOException("Unknown run ID: " + runId, e);
            throw e;
        }
    }

    /**
     * Lists the captures saved under {@code captures/}, newest first. Keys that do not follow the
     * {@code captures/<runId>.ply} rule (other files, nested folders) are skipped. Needs
     * {@code s3:ListBucket} on the bucket for the {@code captures/} prefix.
     */
    public List<CaptureSummary> listCaptures() {
        List<CaptureSummary> captures = new ArrayList<>();
        String token = null;
        do {
            ListObjectsV2Response page = s3.listObjectsV2(ListObjectsV2Request.builder()
                .bucket(bucket).prefix(CaptureKey.PREFIX).continuationToken(token).build());
            for (S3Object object : page.contents()) {
                String runId = CaptureKey.runIdFromKey(object.key());
                if (runId != null && !runId.isBlank() && !runId.contains("/")) captures.add(new CaptureSummary(runId, object.lastModified()));
            }
            token = Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
        } while (token != null);
        captures.sort(Comparator.comparing(CaptureSummary::savedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return captures;
    }
}
