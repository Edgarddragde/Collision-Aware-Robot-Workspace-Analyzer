import java.util.List;

public class ProximityResult {
    private final List<Point3D> flaggedPoints;

    public ProximityResult(List<Point3D> flaggedPoints) {
        this.flaggedPoints = List.copyOf(flaggedPoints);
    }

    public List<Point3D> getFlaggedPoints() {
        return flaggedPoints;
    }

    public boolean hasWarning() {
        return !flaggedPoints.isEmpty();
    }

    public int getFlaggedCount() {
        return flaggedPoints.size();
    }
}