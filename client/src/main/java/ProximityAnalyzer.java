import java.util.ArrayList;
import java.util.List;

/** Identifies point-cloud points contained in a warning region. */
public class ProximityAnalyzer {
    public ProximityResult analyze(PointCloud cloud, WarningRegion region) {
        List<Point3D> flaggedPoints = new ArrayList<>();

        for (Point3D point : cloud.getPoints()) {
            if (region.contains(point)) {
                flaggedPoints.add(point);
            }
        }

        return new ProximityResult(flaggedPoints);
    }
}
