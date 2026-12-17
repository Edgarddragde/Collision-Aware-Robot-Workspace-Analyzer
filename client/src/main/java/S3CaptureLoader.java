import edu.calpoly.analyzer.capture.CaptureKey;
import java.io.IOException;
import java.io.InputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** Retrieves and parses a capture from S3 by run ID. */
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
}
