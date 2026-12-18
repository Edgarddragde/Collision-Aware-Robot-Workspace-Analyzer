import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** A capture stored in S3: its run ID and when it was saved. Shown in the dashboard's capture list. */
public record CaptureSummary(String runId, Instant savedAt) {
    private static final DateTimeFormatter LABEL_TIME =
        DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ROOT).withZone(ZoneId.systemDefault());

    public CaptureSummary {
        if (runId == null || runId.isBlank()) throw new IllegalArgumentException("runId is required");
    }

    /** Combo box label: the run ID followed by the local save time, when known. */
    @Override public String toString() {
        return savedAt == null ? runId : runId + "  ·  " + LABEL_TIME.format(savedAt);
    }
}
