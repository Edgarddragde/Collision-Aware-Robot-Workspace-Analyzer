package edu.calpoly.analyzer.capture;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Story 2: save a capture to S3. Uploads a point-cloud file to the bucket under
 * the key derived from its run ID ({@code captures/<runId>.ply}). The uploaded
 * object is what triggers the notification Lambda (story 3) and what the clients
 * later read (stories 4-6).
 *
 * <p>Deliberately thin: it takes an {@link S3Client} so the caller controls
 * region and credentials, and so tests can pass a stub. No credentials are
 * embedded here.
 */
public class CaptureUploader {

    private final S3Client s3;
    private final String bucket;

    public CaptureUploader(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    /**
     * Uploads the point-cloud file for a run ID and returns the S3 key it was
     * stored under.
     */
    public String upload(String runId, Path plyFile) {
        if (!Files.isRegularFile(plyFile)) {
            throw new IllegalArgumentException("not a file: " + plyFile);
        }
        String key = CaptureKey.forRunId(runId);
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType("application/octet-stream")
                .build();
        s3.putObject(request, RequestBody.fromFile(plyFile));
        return key;
    }
}
