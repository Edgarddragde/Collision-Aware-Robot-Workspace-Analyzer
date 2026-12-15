/** Maps camera coordinates in metres to dashboard coordinates in metres. */
public final class CameraTransform {
    private final double x, y, z;
    private final double cx, sx, cy, sy, cz, sz;
    private final boolean flipY;

    public CameraTransform(double x, double y, double z,
            double rotationX, double rotationY, double rotationZ, boolean flipY) {
        for (double value : new double[] {x, y, z, rotationX, rotationY, rotationZ}) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Transform values must be finite");
        }
        this.x = x; this.y = y; this.z = z;
        this.flipY = flipY;
        double ax = Math.toRadians(rotationX), ay = Math.toRadians(rotationY), az = Math.toRadians(rotationZ);
        cx = Math.cos(ax); sx = Math.sin(ax);
        cy = Math.cos(ay); sy = Math.sin(ay);
        cz = Math.cos(az); sz = Math.sin(az);
    }

    public static CameraTransform identity() { return new CameraTransform(0, 0, 0, 0, 0, 0, false); }

    public Point3D apply(Point3D point) {
        double px = point.getX(), py = flipY ? -point.getY() : point.getY(), pz = point.getZ();
        double nextY = cx * py - sx * pz, nextZ = sx * py + cx * pz;
        py = nextY; pz = nextZ;
        double nextX = cy * px + sy * pz;
        pz = -sy * px + cy * pz; px = nextX;
        nextX = cz * px - sz * py;
        py = sz * px + cz * py; px = nextX;
        px += x; py += y; pz += z;
        if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz))
            throw new IllegalArgumentException("Transformed coordinates are too large");
        return new Point3D(px, py, pz);
    }
}
