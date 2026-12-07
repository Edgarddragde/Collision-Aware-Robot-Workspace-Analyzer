import java.awt.BorderLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import software.amazon.awssdk.services.s3.S3Client;

public class DashBoard {
    private final JFrame window = new JFrame("Point Cloud");
    private final JLabel status = new JLabel("Starting...");
    private final PointCloudView view = new PointCloudView();
    private final WarningRegion region = ClientConfig.warningRegion();
    private final JComboBox<String> source = new JComboBox<>(new String[] {"Local sample", "AWS S3", "Live AWS"});
    private long latestRequest;
    private CaptureSubscriber subscriber;
    private boolean liveMode;
    private boolean connecting;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                DashBoard dashboard = new DashBoard();
                dashboard.window.setVisible(true);
                if (args.length > 0 && args[0].equals("--aws")) dashboard.enableLive();
                else dashboard.loadLocal(args.length > 0 ? Path.of(args[0]) : Path.of("capture/samples/cow.ply"));
            } catch (Exception e) {
                javax.swing.JOptionPane.showMessageDialog(null, e.getMessage(), "Dashboard error", javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private DashBoard() {
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        JTextField input = new JTextField(20);
        JButton retrieve = new JButton("Retrieve");
        JPanel controls = new JPanel();
        controls.add(source);
        controls.add(new JLabel("Run ID / filename:"));
        controls.add(input);
        controls.add(retrieve);
        window.add(controls, BorderLayout.NORTH);
        window.add(status, BorderLayout.SOUTH);
        window.add(view, BorderLayout.CENTER);
        source.addActionListener(event -> {
            boolean live = source.getSelectedIndex() == 2;
            input.setEnabled(!live);
            retrieve.setEnabled(!live);
            if (live) enableLive();
            else {
                liveMode = false;
                latestRequest++;
                status.setText("Enter a run ID or sample filename to retrieve a capture.");
            }
        });
        retrieve.addActionListener(event -> {
            String id = input.getText().trim();
            if (id.isEmpty()) {
                status.setText("Enter a run ID or sample filename.");
            } else if (source.getSelectedIndex() == 0) {
                if (!id.matches("[a-zA-Z0-9_-]+")) {
                    status.setText("Use letters, numbers, underscores, or hyphens for sample filenames.");
                } else loadLocal(Path.of("capture/samples", id + ".ply"));
            } else loadAws(id);
        });
        input.addActionListener(event -> retrieve.doClick());
        window.setSize(800, 600);
        window.setLocationRelativeTo(null);
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (subscriber != null) {
                    try { subscriber.close(); } catch (Exception ignored) { }
                }
            }
        });
    }

    private void enableLive() {
        if (source.getSelectedIndex() != 2) {
            source.setSelectedIndex(2);
            return;
        }
        liveMode = true;
        latestRequest++;
        if (subscriber != null) status.setText("Waiting for live captures...");
        else if (!connecting) startAws();
        else status.setText("Connecting to AWS IoT...");
    }

    private void startAws() {
        connecting = true;
        status.setText("Connecting to AWS IoT...");
        new SwingWorker<CaptureSubscriber, Void>() {
            protected CaptureSubscriber doInBackground() throws Exception {
                String endpoint = ClientConfig.require("IOT_ENDPOINT");
                String topic = System.getenv().getOrDefault("IOT_TOPIC", "captures/new");
                CaptureSubscriber created = new CaptureSubscriber(endpoint, topic,
                    Path.of(ClientConfig.require("IOT_CERTIFICATE")), Path.of(ClientConfig.require("IOT_PRIVATE_KEY")),
                    notification -> SwingUtilities.invokeLater(() -> { if (liveMode) loadAws(notification.runId()); }),
                    message -> SwingUtilities.invokeLater(() -> { if (liveMode) status.setText(message); }));
                try { created.start(); return created; }
                catch (Exception e) { created.close(); throw e; }
            }
            protected void done() {
                connecting = false;
                try { subscriber = get(); }
                catch (Exception e) { if (liveMode) status.setText("Could not start MQTT: " + causeMessage(e)); }
            }
        }.execute();
    }

    private void loadAws(String runId) {
        load(runId, () -> {
            try (S3Client s3 = S3Client.create()) {
                return new S3CaptureLoader(s3, ClientConfig.require("CAPTURE_BUCKET")).load(runId);
            }
        });
    }

    private void loadLocal(Path path) {
        load(null, () -> {
            try (InputStream input = Files.newInputStream(path)) { return PointCloud.fromPly(input); }
        });
    }

    private interface CloudSource { PointCloud read() throws Exception; }

    private void load(String runId, CloudSource source) {
        long request = ++latestRequest;
        status.setText("Loading " + (runId == null ? "local capture" : runId) + "...");
        new SwingWorker<PointCloud, Void>() {
            protected PointCloud doInBackground() throws Exception { return source.read(); }
            protected void done() {
                if (request != latestRequest) return;
                try {
                    PointCloud cloud = get();
                    if (cloud.size() == 0) throw new IllegalArgumentException("The point cloud is empty");
                    ProximityResult result = new ProximityAnalyzer().analyze(cloud, region);
                    view.setPointCloud(cloud);
                    view.setWarningResult(region, result);
                    String id = runId != null ? runId : cloud.getRunId() != null ? cloud.getRunId() : "Unknown";
                    status.setText("Run ID: " + id + " | " + (result.hasWarning()
                        ? "WARNING: " + result.getFlaggedCount() + " points in region" : "SAFE: no points in region"));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); status.setText("Loading was interrupted");
                } catch (Exception e) { status.setText("Could not load or display capture: " + causeMessage(e)); }
            }
        }.execute();
    }

    private static String causeMessage(Exception e) {
        Throwable cause = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
        return cause.getMessage();
    }
}
