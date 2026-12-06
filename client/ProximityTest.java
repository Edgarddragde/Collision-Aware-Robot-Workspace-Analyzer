import java.util.List;

public class ProximityTest {
    public static void main(String[] args) {
        WarningRegion region = new WarningRegion(0, 1, 0, 1, 0, 1);
        Point3D inside = new Point3D(0.5, 0.5, 0.5);
        Point3D boundary = new Point3D(1, 0.5, 0.5);
        Point3D outside = new Point3D(2, 0.5, 0.5);
        ProximityAnalyzer analyzer = new ProximityAnalyzer();

        ProximityResult warning = analyzer.analyze(new PointCloud(List.of(inside, boundary, outside)), region);
        check(warning.hasWarning(), "Inside points should cause a warning");
        check(warning.getFlaggedCount() == 2, "Expected inside and boundary points");
        check(warning.getFlaggedPoints().contains(inside), "Inside point missing");
        check(warning.getFlaggedPoints().contains(boundary), "Boundary point missing");
        check(!warning.getFlaggedPoints().contains(outside), "Outside point flagged");

        ProximityResult safe = analyzer.analyze(new PointCloud(List.of(outside)), region);
        check(!safe.hasWarning() && safe.getFlaggedCount() == 0, "Outside points should be safe");
        System.out.println("Proximity tests passed.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
