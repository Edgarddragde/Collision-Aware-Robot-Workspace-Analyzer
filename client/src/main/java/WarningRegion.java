import java.util.List;

/** Defines a box or a radius around a path for detecting nearby points. */
public class WarningRegion {
    private final double xMin;
    private final double xMax;
    private final double yMin;
    private final double yMax;
    private final double zMin;
    private final double zMax;
    private final List<Point3D> path;
    private final double radius;

    public WarningRegion(
            double xMin, double xMax,
            double yMin, double yMax,
            double zMin, double zMax) {

        if (!Double.isFinite(xMin) || !Double.isFinite(xMax)
                || !Double.isFinite(yMin) || !Double.isFinite(yMax)
                || !Double.isFinite(zMin) || !Double.isFinite(zMax)
                || xMin > xMax || yMin > yMax || zMin > zMax) {
            throw new IllegalArgumentException("Invalid warning region bounds");
        }

        this.xMin = xMin;
        this.xMax = xMax;
        this.yMin = yMin;
        this.yMax = yMax;
        this.zMin = zMin;
        this.zMax = zMax;
        this.path = List.of();
        this.radius = 0;
    }

    public WarningRegion(List<Point3D> path, double radius) {
        if (path == null || path.size() < 2 || !Double.isFinite(radius) || radius <= 0)
            throw new IllegalArgumentException("A robot path and positive radius are required");
        this.path = List.copyOf(path);
        this.radius = radius;
        xMin = path.stream().mapToDouble(Point3D::getX).min().orElseThrow() - radius;
        xMax = path.stream().mapToDouble(Point3D::getX).max().orElseThrow() + radius;
        yMin = path.stream().mapToDouble(Point3D::getY).min().orElseThrow() - radius;
        yMax = path.stream().mapToDouble(Point3D::getY).max().orElseThrow() + radius;
        zMin = path.stream().mapToDouble(Point3D::getZ).min().orElseThrow() - radius;
        zMax = path.stream().mapToDouble(Point3D::getZ).max().orElseThrow() + radius;
    }

    public boolean contains(Point3D point) {
        if (!path.isEmpty()) {
            for (int i = 1; i < path.size(); i++) {
                Point3D a = path.get(i - 1), b = path.get(i);
                double dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), dz = b.getZ() - a.getZ();
                double lengthSquared = dx * dx + dy * dy + dz * dz;
                double t = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1,
                    ((point.getX() - a.getX()) * dx + (point.getY() - a.getY()) * dy
                        + (point.getZ() - a.getZ()) * dz) / lengthSquared));
                double x = point.getX() - a.getX() - t * dx;
                double y = point.getY() - a.getY() - t * dy;
                double z = point.getZ() - a.getZ() - t * dz;
                if (x * x + y * y + z * z <= radius * radius) return true;
            }
            return false;
        }
        return point.getX() >= xMin && point.getX() <= xMax
            && point.getY() >= yMin && point.getY() <= yMax
            && point.getZ() >= zMin && point.getZ() <= zMax;
    }

    public double getXMin() { return xMin; }
    public double getXMax() { return xMax; }
    public double getYMin() { return yMin; }
    public double getYMax() { return yMax; }
    public double getZMin() { return zMin; }
    public double getZMax() { return zMax; }
    public List<Point3D> getPath() { return path; }
    public double getRadius() { return radius; }

    /** Convert a metre-based warning region to millimetres. */
    public WarningRegion toMillimetres() {
        if (path.isEmpty()) return new WarningRegion(xMin * 1000, xMax * 1000,
            yMin * 1000, yMax * 1000, zMin * 1000, zMax * 1000);
        return new WarningRegion(path.stream().map(p -> new Point3D(
            p.getX() * 1000, p.getY() * 1000, p.getZ() * 1000)).toList(), radius * 1000);
    }
}
