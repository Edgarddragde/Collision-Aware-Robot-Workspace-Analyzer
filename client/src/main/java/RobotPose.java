import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Flange position reported in robot-base millimetres. */
public record RobotPose(double x, double y, double z, double[] joints) {
    private static final ObjectMapper JSON = new ObjectMapper();

    public static RobotPose fromJson(String payload) throws IOException {
        JsonNode root = JSON.readTree(payload);
        if (root == null || !root.isObject()) throw new IOException("Expected a pose object");
        JsonNode xyz = root.path("xyz");
        double[] joints = new double[6];
        for (int i = 0; i < joints.length; i++) joints[i] = number(root, "j" + (i + 1));
        return new RobotPose(coordinate(xyz, "x"), coordinate(xyz, "y"), coordinate(xyz, "z"), joints);
    }

    private static double coordinate(JsonNode xyz, String axis) throws IOException {
        return number(xyz, axis) / 1000.0;
    }

    private static double number(JsonNode object, String field) throws IOException {
        JsonNode value = object.path(field);
        if (!value.isNumber() || !Double.isFinite(value.doubleValue())) {
            throw new IOException("Missing or invalid " + field);
        }
        return value.doubleValue();
    }

    public WarningRegion warningRegion(double radius) throws IOException {
        // UR3e nominal Denavit-Hartenberg parameters, in metres and radians.
        double[] a = {0, -0.24355, -0.2132, 0, 0, 0};
        double[] d = {0.15185, 0, 0, 0.13105, 0.08535, 0.0921};
        double[] alpha = {Math.PI / 2, 0, 0, Math.PI / 2, -Math.PI / 2, 0};
        double[][] transform = {{1, 0, 0, 0}, {0, 1, 0, 0}, {0, 0, 1, 0}, {0, 0, 0, 1}};
        List<Point3D> path = new ArrayList<>();
        path.add(new Point3D(0, 0, 0));
        for (int i = 0; i < 6; i++) {
            double c = Math.cos(joints[i]), s = Math.sin(joints[i]);
            double ca = Math.cos(alpha[i]), sa = Math.sin(alpha[i]);
            double[][] step = {{c, -s * ca, s * sa, a[i] * c},
                {s, c * ca, -c * sa, a[i] * s}, {0, sa, ca, d[i]}, {0, 0, 0, 1}};
            double[][] next = new double[4][4];
            for (int row = 0; row < 4; row++) for (int col = 0; col < 4; col++)
                for (int k = 0; k < 4; k++) next[row][col] += transform[row][k] * step[k][col];
            transform = next;
            path.add(new Point3D(transform[0][3], transform[1][3], transform[2][3]));
        }
        Point3D flange = path.get(path.size() - 1);
        double error = Math.sqrt(Math.pow(flange.getX() - x, 2) + Math.pow(flange.getY() - y, 2)
            + Math.pow(flange.getZ() - z, 2));
        if (error > 0.005) throw new IOException("Joint angles do not match reported flange position");
        return new WarningRegion(path, radius);
    }
}
