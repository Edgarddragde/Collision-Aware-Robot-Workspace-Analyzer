import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.LongSupplier;

/** Appends point-cloud frames to a JSON Lines file that {@link FrameRecording} can replay. */
public final class FrameRecorder implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Writer writer;
    private final LongSupplier clock;
    private long startMs = -1;
    private int frames;

    public FrameRecorder(Path path) throws IOException {
        this(openFile(path), System::currentTimeMillis);
    }

    FrameRecorder(Writer writer, LongSupplier clock) {
        if (writer == null || clock == null) throw new IllegalArgumentException("Writer and clock are required");
        this.writer = writer;
        this.clock = clock;
    }

    private static Writer openFile(Path path) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        return Files.newBufferedWriter(path, StandardCharsets.UTF_8);
    }

    /** Records a frame in metres (camera coordinates), optionally with the latest robot pose message. */
    public synchronized void append(PointCloud cloud, String robotPose) throws IOException {
        if (cloud == null) throw new IllegalArgumentException("Cloud is required");
        long now = clock.getAsLong();
        if (startMs < 0) startMs = now;
        JsonGenerator out = JSON.getFactory().createGenerator(writer);
        out.disable(JsonGenerator.Feature.AUTO_CLOSE_TARGET);
        out.writeStartObject();
        out.writeNumberField("frame", frames);
        out.writeNumberField("timestamp_ms", now - startMs);
        out.writeArrayFieldStart("points");
        for (Point3D point : cloud.getPoints()) {
            out.writeStartArray();
            out.writeNumber(point.getX());
            out.writeNumber(point.getY());
            out.writeNumber(point.getZ());
            out.writeEndArray();
        }
        out.writeEndArray();
        if (robotPose != null) {
            out.writeFieldName("robot_pose");
            JsonNode pose = parseOrNull(robotPose);
            if (pose != null) out.writeTree(pose); else out.writeString(robotPose);
        }
        out.writeEndObject();
        out.flush();
        writer.write('\n');
        writer.flush();
        frames++;
    }

    public synchronized int frameCount() { return frames; }

    private static JsonNode parseOrNull(String text) {
        try { return JSON.readTree(text); } catch (IOException e) { return null; }
    }

    @Override public synchronized void close() throws IOException { writer.close(); }
}
