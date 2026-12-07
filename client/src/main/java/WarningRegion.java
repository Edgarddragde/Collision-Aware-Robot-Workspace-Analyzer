public class WarningRegion {
    private final double xMin;
    private final double xMax;
    private final double yMin;
    private final double yMax;
    private final double zMin;
    private final double zMax;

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
    }

    public boolean contains(Point3D point) {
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
}
