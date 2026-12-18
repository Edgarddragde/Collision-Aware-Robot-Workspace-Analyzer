import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A recorded sequence of point-cloud frames stored as JSON Lines, one frame per line:
 * {"frame":0,"timestamp_ms":0,"points":[[x,y,z(,r,g,b)],...],"robot_pose":{...}}.
 * Coordinates are metres in the camera frame. Extra values after x,y,z (such as RGB)
 * are ignored. "robot_pose" is optional and holds the robot state message seen at that frame.
 */
public final class FrameRecording {
    public record Frame(int index, long timestampMs, PointCloud cloud, String robotPose) {
        public Frame {
            if (cloud == null) throw new IllegalArgumentException("Frame cloud is required");
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private final List<Frame> frames;

    public FrameRecording(List<Frame> frames) {
        if (frames == null || frames.isEmpty()) throw new IllegalArgumentException("A recording needs at least one frame");
        this.frames = List.copyOf(frames);
    }

    public List<Frame> frames() { return frames; }
    public int size() { return frames.size(); }
    public Frame get(int index) { return frames.get(index); }

    /** Time from the first frame to the last one. */
    public long durationMs() { return frames.get(frames.size() - 1).timestampMs() - frames.get(0).timestampMs(); }

    public static FrameRecording read(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) { return read(input); }
    }

    public static FrameRecording read(InputStream input) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        List<Frame> frames = new ArrayList<>();
        String line;
        int lineNumber = 0;
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            if (line.isBlank()) continue;
            frames.add(parseFrame(line, lineNumber, frames.size()));
        }
        if (frames.isEmpty()) throw new IOException("The recording contains no frames");
        return new FrameRecording(frames);
    }

    static Frame parseFrame(String line, int lineNumber, int defaultIndex) throws IOException {
        JsonNode root;
        try { root = JSON.readTree(line); }
        catch (IOException e) { throw new IOException("Invalid JSON on line " + lineNumber, e); }
        if (root == null || !root.isObject()) throw new IOException("Line " + lineNumber + " is not a JSON object");
        JsonNode points = root.get("points");
        if (points == null || !points.isArray()) throw new IOException("Line " + lineNumber + " has no points array");
        List<Point3D> cloud = new ArrayList<>(points.size());
        for (int i = 0; i < points.size(); i++) {
            JsonNode point = points.get(i);
            if (!point.isArray() || point.size() < 3
                || !point.get(0).isNumber() || !point.get(1).isNumber() || !point.get(2).isNumber())
                throw new IOException("Invalid point " + i + " on line " + lineNumber);
            double x = point.get(0).asDouble(), y = point.get(1).asDouble(), z = point.get(2).asDouble();
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
                throw new IOException("Non-finite point " + i + " on line " + lineNumber);
            cloud.add(new Point3D(x, y, z));
        }
        int index = root.path("frame").canConvertToInt() ? root.get("frame").asInt() : defaultIndex;
        JsonNode timestamp = root.get("timestamp_ms");
        long timestampMs = timestamp != null && timestamp.isNumber() ? timestamp.asLong() : defaultIndex * 100L;
        JsonNode pose = root.get("robot_pose");
        String robotPose = pose == null || pose.isNull() ? null : pose.isTextual() ? pose.asText() : pose.toString();
        return new Frame(index, timestampMs, new PointCloud(cloud), robotPose);
    }
}
