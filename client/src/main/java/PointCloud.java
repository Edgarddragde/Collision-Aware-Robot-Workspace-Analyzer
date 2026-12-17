import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Holds capture points and supports PLY parsing and coordinate transformations. */
public class PointCloud {
    private final List<Point3D> points;
    private final String runId;

    public PointCloud(List<Point3D> points) {
        this(points, null);
    }

    private PointCloud(List<Point3D> points, String runId) {
        this.points = List.copyOf(points);
        this.runId = runId;
    }

    // Returns null when the PLY header does not contain a run ID.
    public String getRunId() {
        return runId;
    }

    public List<Point3D> getPoints() {
        return points;
    }

    public int size() {
        return points.size();
    }

    public PointCloud transform(CameraTransform transform) {
        List<Point3D> transformed = new ArrayList<>(points.size());
        for (Point3D point : points) transformed.add(transform.apply(point));
        return new PointCloud(transformed, runId);
    }

    /** Convert metre-based PLY coordinates to dashboard millimetres. */
    public PointCloud toMillimetres() {
        List<Point3D> converted = new ArrayList<>(points.size());
        for (Point3D point : points) {
            double x = point.getX() * 1000, y = point.getY() * 1000, z = point.getZ() * 1000;
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
                throw new IllegalArgumentException("Point coordinates are too large to convert to millimetres");
            converted.add(new Point3D(x, y, z));
        }
        return new PointCloud(converted, runId);
    }

    public static PointCloud fromPly(InputStream input) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.US_ASCII));
        if (!"ply".equals(reader.readLine())) {
            throw new IOException("Not a PLY file");
        }

        boolean ascii = false;
        boolean inVertices = false;
        boolean endHeader = false;
        int vertexCount = -1;
        String runId = null;
        List<String> properties = new ArrayList<>();
        String line;
        while ((line = reader.readLine()) != null) {
            String[] parts = line.trim().split("\\s+");
            if (parts[0].equals("end_header")) {
                endHeader = true;
                break;
            } else if (parts.length == 3 && parts[0].equals("comment") && parts[1].equals("runId")) {
                runId = parts[2];
            } else if (parts[0].equals("format")) {
                ascii = parts.length == 3 && parts[1].equals("ascii") && parts[2].equals("1.0");
            } else if (parts[0].equals("element")) {
                if (parts.length != 3) throw new IOException("Invalid PLY element");
                inVertices = parts[1].equals("vertex");
                if (inVertices) {
                    if (vertexCount != -1) throw new IOException("Duplicate vertex element");
                    try {
                        vertexCount = Integer.parseInt(parts[2]);
                    } catch (NumberFormatException e) {
                        throw new IOException("Invalid vertex count", e);
                    }
                } else if (vertexCount == -1) {
                    throw new IOException("Vertex element must come first");
                }
            } else if (parts[0].equals("property") && inVertices) {
                if (parts.length != 3) throw new IOException("Unsupported vertex property");
                properties.add(parts[2]);
            }
        }
        int x = properties.indexOf("x"), y = properties.indexOf("y"), z = properties.indexOf("z");
        if (!endHeader || !ascii || vertexCount < 0 || x < 0 || y < 0 || z < 0) {
            throw new IOException("Invalid or unsupported ASCII PLY header");
        }

        List<Point3D> points = new ArrayList<>();
        for (int i = 0; i < vertexCount; i++) {
            line = reader.readLine();
            if (line == null) throw new IOException("PLY file ended before all vertices were read");
            String[] values = line.trim().split("\\s+");
            if (values.length != properties.size()) throw new IOException("Invalid vertex at index " + i);
            try {
                double px = Double.parseDouble(values[x]);
                double py = Double.parseDouble(values[y]);
                double pz = Double.parseDouble(values[z]);
                if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)) {
                    throw new IOException("Non-finite coordinate at vertex " + i);
                }
                points.add(new Point3D(px, py, pz));
            } catch (NumberFormatException e) {
                throw new IOException("Invalid coordinate at vertex " + i, e);
            }
        }
        return new PointCloud(points, runId);
    }
}
