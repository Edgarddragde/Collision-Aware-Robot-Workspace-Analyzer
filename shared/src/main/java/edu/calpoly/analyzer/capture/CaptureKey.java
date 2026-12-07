package edu.calpoly.analyzer.capture;

/**
 * The single rule mapping a run ID to its S3 object key, shared by the capture
 * uploader (story 2), the notification Lambda (story 3), and the clients
 * (stories 4-6). Mirrors keyForRunId in the C++ capture component so the two
 * languages cannot drift apart. See docs/architecture/capture-format.md.
 */
public final class CaptureKey {

    /** Prefix under which all point-cloud objects live. */
    public static final String PREFIX = "captures/";

    /** File extension for the point-cloud artifact. */
    public static final String EXTENSION = ".ply";

    private CaptureKey() {
    }

    /** Returns the S3 key for a run ID, e.g. {@code captures/<runId>.ply}. */
    public static String forRunId(String runId) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId must not be blank");
        }
        if (runId.contains("/")) {
            throw new IllegalArgumentException("runId must not contain '/': " + runId);
        }
        return PREFIX + runId + EXTENSION;
    }

    /**
     * Extracts the run ID from an S3 key, the inverse of {@link #forRunId}.
     * Returns null if the key does not match the expected layout.
     */
    public static String runIdFromKey(String key) {
        if (key == null || !key.startsWith(PREFIX) || !key.endsWith(EXTENSION)) {
            return null;
        }
        return key.substring(PREFIX.length(), key.length() - EXTENSION.length());
    }
}
