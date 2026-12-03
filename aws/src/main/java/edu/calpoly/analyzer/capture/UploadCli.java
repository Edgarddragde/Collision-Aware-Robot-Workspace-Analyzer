package edu.calpoly.analyzer.capture;

import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

import java.nio.file.Path;

/**
 * Command-line entry point for story 2, so a capture produced by the C++ tool can
 * be pushed to S3 without extra tooling:
 *
 * <pre>
 *   AWS credentials via the usual chain (env vars, profile, or role).
 *   java -cp analyzer-aws.jar edu.calpoly.analyzer.capture.UploadCli \
 *       --bucket my-bucket --region us-west-2 --run-id &lt;runId&gt; --file out.ply
 * </pre>
 *
 * Reads the bucket and region from flags or the ANALYZER_BUCKET / AWS_REGION
 * environment variables. No credentials are read or stored by this class; the SDK
 * default credentials provider chain supplies them at runtime.
 */
public final class UploadCli {

    private UploadCli() {
    }

    public static void main(String[] args) {
        String bucket = System.getenv("ANALYZER_BUCKET");
        String region = System.getenv("AWS_REGION");
        String runId = null;
        String file = null;

        for (int i = 0; i < args.length - 1; i++) {
            switch (args[i]) {
                case "--bucket" -> bucket = args[++i];
                case "--region" -> region = args[++i];
                case "--run-id" -> runId = args[++i];
                case "--file" -> file = args[++i];
                default -> { }
            }
        }

        if (bucket == null || runId == null || file == null) {
            System.err.println("Usage: UploadCli --bucket <b> [--region <r>] "
                    + "--run-id <runId> --file <out.ply>");
            System.err.println("  (bucket/region may also come from ANALYZER_BUCKET / AWS_REGION)");
            System.exit(2);
        }

        S3ClientBuilder builder = S3Client.builder();
        if (region != null && !region.isBlank()) {
            builder = builder.region(Region.of(region));
        }
        try (S3Client s3 = builder.build()) {
            String key = new CaptureUploader(s3, bucket).upload(runId, Path.of(file));
            System.out.println("uploaded s3://" + bucket + "/" + key);
        }
    }
}
