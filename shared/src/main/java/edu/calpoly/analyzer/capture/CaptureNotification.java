package edu.calpoly.analyzer.capture;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The MQTT notification published after a capture is saved (story 3). Small by
 * design: it names the capture, it does not carry the point-cloud data. The
 * dashboard (story 4) consumes this to know which object to fetch from S3.
 * See docs/architecture/capture-format.md.
 */
public record CaptureNotification(
        @JsonProperty("runId") String runId,
        @JsonProperty("key") String key,
        @JsonProperty("capturedAt") String capturedAt) {

    /** Builds a notification for a run ID, deriving the key from the shared rule. */
    public static CaptureNotification forRunId(String runId, String capturedAt) {
        return new CaptureNotification(runId, CaptureKey.forRunId(runId), capturedAt);
    }
}
