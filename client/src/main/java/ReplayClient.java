import java.io.IOException;

/** Dashboard helper for retrieving saved captures and analyzing their points. */
public final class ReplayClient {
    /** Provides a saved point cloud for a run ID. */
    @FunctionalInterface
    public interface CaptureSource {
        PointCloud load(String runId) throws IOException;
    }

    private final CaptureSource source;
    private final ProximityAnalyzer analyzer = new ProximityAnalyzer();

    public ReplayClient(S3CaptureLoader loader) {
        if (loader == null) throw new IllegalArgumentException("Capture loader is required");
        this.source = loader::load;
    }

    public ReplayClient(CaptureSource source) {
        if (source == null) throw new IllegalArgumentException("Capture source is required");
        this.source = source;
    }

    public PointCloud retrieve(String runId) throws IOException {
        return source.load(runId);
    }

    public ProximityResult analyze(PointCloud cloud, WarningRegion region) {
        if (cloud == null || region == null) throw new IllegalArgumentException("Cloud and warning region are required");
        return analyzer.analyze(cloud, region);
    }
}
