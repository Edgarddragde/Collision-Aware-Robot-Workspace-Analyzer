import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JFileChooser;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.BorderFactory;
import javax.swing.JToggleButton;
import javax.swing.JCheckBox;
import software.amazon.awssdk.services.s3.S3Client;

/** Displays captures, robot state, and proximity warnings in a Swing dashboard. */
public class DashBoard {
    private static final String DEFAULT_ROBOT_SESSION_ID = "611204bfe5";
    private final JFrame window = new JFrame("Point Cloud");
    private final JLabel status = new JLabel("Pick a saved capture or enter a run ID.");
    private final PointCloudView view = new PointCloudView();
    private final ReplayClient replay = new ReplayClient(runId -> {
        try (S3Client s3 = S3Client.create()) {
            return new S3CaptureLoader(s3, ClientConfig.require("CAPTURE_BUCKET")).load(runId);
        }
    });
    private WarningRegion cameraRegion = ClientConfig.warningRegion().toMillimetres();
    private PointCloud currentCloud;
    private PointCloud sourceCloud;
    private CameraTransform cameraTransform = CameraTransform.identity();
    private boolean robotPoseReceived;
    private static final int REPLAY_SOURCE = 2;
    private final JComboBox<String> source = new JComboBox<>(new String[] {"AWS S3", "Live AWS", "Replay recording"});
    private final JComboBox<CaptureSummary> savedCaptures = new JComboBox<>();
    private final JLabel savedCapturesStatus = new JLabel("Saved captures: not loaded");
    private final JButton refreshCaptures = new JButton("Refresh list");
    private boolean updatingSavedCaptures;
    private boolean listingCaptures;
    private FrameRecording recording;
    private String recordingName;
    private int replayIndex;
    private boolean replayPlaying;
    private final javax.swing.Timer replayTimer = new javax.swing.Timer(100, event -> advanceReplay());
    private final JLabel replayStatus = new JLabel("No recording loaded");
    private final JButton playPause = new JButton("Play");
    private final JButton stepFrame = new JButton("Step");
    private final JCheckBox loopReplay = new JCheckBox("Loop", true);
    private FrameRecorder recorder;
    private String latestRobotPose;
    private final JToggleButton recordToggle = new JToggleButton("Record frames");
    private final JLabel recordStatus = new JLabel("Not recording");
    private long latestRequest;
    private CaptureSubscriber subscriber;
    private RobotStateSubscriber robotSubscriber;
    private final JLabel robotStatus = new JLabel("Robot: disconnected; waiting for pose");
    private final JLabel captureDetails = new JLabel("No capture loaded");
    private final JLabel viewTitle = new JLabel("Workspace view");
    private final JLabel robotJoints = new JLabel("Waiting for joint data");
    private boolean robotConnecting;
    private boolean liveMode;
    private boolean connecting;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                DashBoard dashboard = new DashBoard();
                dashboard.window.setVisible(true);
                if (args.length > 0 && args[0].equals("--aws")) dashboard.enableLive();
                else if (args.length > 1 && args[0].equals("--replay")) dashboard.startReplay(Path.of(args[1]));
            } catch (Exception e) {
                javax.swing.JOptionPane.showMessageDialog(null, e.getMessage(), "Dashboard error", javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private DashBoard() {
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        JTextField input = new JTextField(20);
        JButton retrieve = new JButton("Retrieve");
        JLabel inputLabel = new JLabel("Run ID:");
        Color background = new Color(25, 31, 37);
        Color panelColor = new Color(34, 41, 48);
        Color textColor = new Color(226, 232, 238);
        Color muted = new Color(168, 180, 192);
        window.getContentPane().setBackground(background);
        JPanel root = new JPanel(new BorderLayout(16, 16));
        root.setBackground(background);
        root.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        JScrollPane windowScroll = new JScrollPane(root);
        windowScroll.setBorder(null);
        windowScroll.getViewport().setBackground(background);
        windowScroll.getVerticalScrollBar().setUnitIncrement(20);
        windowScroll.getHorizontalScrollBar().setUnitIncrement(20);
        window.setContentPane(windowScroll);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("Workspace monitor");
        title.setForeground(textColor);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        JLabel subtitle = new JLabel("Latest capture with the live robot arm overlaid");
        subtitle.setForeground(muted);
        JPanel heading = new JPanel(new BorderLayout(0, 4));
        heading.setOpaque(false);
        heading.add(title, BorderLayout.NORTH);
        heading.add(subtitle, BorderLayout.SOUTH);
        header.add(heading, BorderLayout.WEST);
        root.add(header, BorderLayout.NORTH);

        JPanel scene = new JPanel(new BorderLayout());
        scene.setBackground(new Color(17, 22, 27));
        scene.setPreferredSize(new Dimension(600, 560));
        JPanel sceneTools = new JPanel(new BorderLayout());
        sceneTools.setOpaque(false);
        sceneTools.setBorder(BorderFactory.createEmptyBorder(14, 16, 8, 16));
        viewTitle.setForeground(textColor);
        viewTitle.setFont(viewTitle.getFont().deriveFont(Font.BOLD, 14f));
        sceneTools.add(viewTitle, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton reset = new JButton("Reset view");
        JToggleButton armToggle = new JToggleButton("Hide arm", true);
        JToggleButton regionToggle = new JToggleButton("Hide region", true);
        styleButton(reset); styleButton(armToggle); styleButton(regionToggle);
        reset.addActionListener(event -> view.resetView());
        armToggle.addActionListener(event -> { view.setArmVisible(armToggle.isSelected()); armToggle.setText(armToggle.isSelected() ? "Hide arm" : "Show arm"); });
        regionToggle.addActionListener(event -> { view.setRegionVisible(regionToggle.isSelected()); regionToggle.setText(regionToggle.isSelected() ? "Hide region" : "Show region"); });
        buttons.add(reset); buttons.add(armToggle); buttons.add(regionToggle);
        sceneTools.add(buttons, BorderLayout.EAST);
        scene.add(sceneTools, BorderLayout.NORTH);
        scene.add(view, BorderLayout.CENTER);
        JLabel legend = new JLabel("● Observed surface     ● In warning region     ● Robot arm");
        legend.setForeground(muted);
        legend.setBorder(BorderFactory.createEmptyBorder(12, 16, 16, 16));
        scene.add(legend, BorderLayout.SOUTH);
        root.add(scene, BorderLayout.CENTER);

        JPanel sidebar = new JPanel() {
            @Override public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                return new Dimension(310, size.height);
            }
        };
        sidebar.setOpaque(false);
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        status.setForeground(textColor);
        status.setFont(status.getFont().deriveFont(Font.BOLD, 13f));
        robotStatus.setForeground(muted);
        robotJoints.setForeground(textColor);
        captureDetails.setForeground(textColor);
        sidebar.add(card("Proximity", panelColor, status));
        sidebar.add(Box.createVerticalStrut(12));
        JButton connectRobot = new JButton("Retry robot connection");
        styleButton(connectRobot);
        styleButton(retrieve);
        retrieve.setBackground(new Color(250, 193, 48));
        retrieve.setForeground(new Color(28, 32, 35));
        source.setBackground(new Color(43, 51, 59));
        source.setForeground(textColor);
        input.setBackground(new Color(24, 30, 36));
        input.setForeground(textColor);
        input.setCaretColor(textColor);
        connectRobot.addActionListener(event -> connectRobot());
        sidebar.add(card("Robot arm", panelColor, robotStatus, robotJoints, connectRobot));
        sidebar.add(Box.createVerticalStrut(12));
        recordStatus.setForeground(muted);
        styleButton(recordToggle);
        recordToggle.addActionListener(event -> { if (recordToggle.isSelected()) startRecording(); else stopRecording(); });
        sidebar.add(card("Capture", panelColor, captureDetails, recordToggle, recordStatus));
        sidebar.add(Box.createVerticalStrut(12));
        replayStatus.setForeground(textColor);
        loopReplay.setOpaque(false);
        loopReplay.setForeground(textColor);
        styleButton(playPause); styleButton(stepFrame);
        playPause.addActionListener(event -> { if (replayPlaying) pauseReplay(); else playReplay(); });
        stepFrame.addActionListener(event -> stepReplay());
        JPanel replayButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        replayButtons.setOpaque(false);
        replayButtons.add(playPause); replayButtons.add(stepFrame); replayButtons.add(loopReplay);
        updateReplayControls();
        sidebar.add(card("Replay", panelColor, replayStatus, replayButtons));
        sidebar.add(Box.createVerticalStrut(12));
        JTextField[] regionInputs = new JTextField[6];
        double[] bounds = {cameraRegion.getXMin(), cameraRegion.getXMax(), cameraRegion.getYMin(),
            cameraRegion.getYMax(), cameraRegion.getZMin(), cameraRegion.getZMax()};
        JPanel regionFields = new JPanel(new java.awt.GridLayout(4, 3, 6, 6));
        regionFields.setOpaque(false);
        for (String label : new String[] {"Axis (m)", "Min", "Max"}) {
            JLabel headingLabel = new JLabel(label);
            headingLabel.setForeground(muted);
            regionFields.add(headingLabel);
        }
        for (int axis = 0; axis < 3; axis++) {
            JLabel axisLabel = new JLabel(new String[] {"X (side)", "Y (up)", "Z (depth)"}[axis]);
            axisLabel.setForeground(textColor);
            regionFields.add(axisLabel);
            for (int side = 0; side < 2; side++) {
                int index = axis * 2 + side;
                regionInputs[index] = new JTextField(Double.toString(bounds[index] / 1000.0), 6);
                regionInputs[index].setBackground(new Color(24, 30, 36));
                regionInputs[index].setForeground(textColor);
                regionInputs[index].setCaretColor(textColor);
                regionFields.add(regionInputs[index]);
            }
        }
        JLabel regionFeedback = new JLabel(" ");
        regionFeedback.setForeground(muted);
        JButton applyRegion = new JButton("Apply region");
        styleButton(applyRegion);
        applyRegion.addActionListener(event -> {
            try {
                String[] values = new String[regionInputs.length];
                for (int i = 0; i < values.length; i++) values[i] = regionInputs[i].getText();
                WarningRegion updated = ClientConfig.parseWarningRegion(String.join(",", values)).toMillimetres();
                cameraRegion = updated;
                regionFeedback.setForeground(new Color(123, 213, 150));
                regionFeedback.setText("Workspace updated");
                updateWarning();
            } catch (IllegalArgumentException e) {
                regionFeedback.setForeground(new Color(255, 130, 115));
                regionFeedback.setText("<html>Enter finite numbers with min ≤ max.</html>");
            }
        });
        for (JTextField field : regionInputs) field.addActionListener(event -> applyRegion.doClick());
        sidebar.add(card("Warning region", panelColor, regionFields, applyRegion, regionFeedback));
        sidebar.add(Box.createVerticalStrut(12));
        JPanel transformFields = new JPanel(new java.awt.GridLayout(4, 3, 6, 6));
        transformFields.setOpaque(false);
        for (String headingText : new String[] {"Axis", "Position m", "Rotation °"}) {
            JLabel headingLabel = new JLabel(headingText);
            headingLabel.setForeground(muted);
            transformFields.add(headingLabel);
        }
        JTextField[] transformInputs = new JTextField[6];
        for (int axis = 0; axis < 3; axis++) {
            JLabel axisLabel = new JLabel(new String[] {"X", "Y", "Z"}[axis]);
            axisLabel.setForeground(textColor);
            transformFields.add(axisLabel);
            for (int kind = 0; kind < 2; kind++) {
                int index = kind * 3 + axis;
                JTextField field = new JTextField("0", 6);
                field.setBackground(new Color(24, 30, 36));
                field.setForeground(textColor);
                field.setCaretColor(textColor);
                transformInputs[index] = field;
                transformFields.add(field);
            }
        }
        JCheckBox flipCameraY = new JCheckBox("Camera uses Y down (RealSense)");
        flipCameraY.setOpaque(false);
        flipCameraY.setForeground(textColor);
        JLabel transformFeedback = new JLabel("Identity transform; calibration needed");
        transformFeedback.setForeground(muted);
        JButton applyTransform = new JButton("Apply camera transform");
        styleButton(applyTransform);
        applyTransform.addActionListener(event -> {
            try {
                double[] values = new double[6];
                for (int i = 0; i < values.length; i++) values[i] = Double.parseDouble(transformInputs[i].getText().trim());
                CameraTransform updated = new CameraTransform(values[0], values[1], values[2],
                    values[3], values[4], values[5], flipCameraY.isSelected());
                PointCloud transformed = sourceCloud == null ? null : sourceCloud.transform(updated).toMillimetres();
                cameraTransform = updated;
                view.setCameraTransform(updated);
                if (transformed != null) {
                    currentCloud = transformed;
                    view.setPointCloud(currentCloud);
                    updateWarning();
                }
                transformFeedback.setForeground(new Color(123, 213, 150));
                transformFeedback.setText("Transform applied");
            } catch (IllegalArgumentException e) {
                transformFeedback.setForeground(new Color(255, 130, 115));
                transformFeedback.setText("<html>Enter finite values within range.</html>");
            }
        });
        for (JTextField field : transformInputs) field.addActionListener(event -> applyTransform.doClick());
        sidebar.add(card("Camera alignment", panelColor, transformFields, flipCameraY, applyTransform, transformFeedback));
        sidebar.add(Box.createVerticalStrut(12));
        inputLabel.setForeground(muted);
        savedCapturesStatus.setForeground(muted);
        savedCaptures.setBackground(new Color(43, 51, 59));
        savedCaptures.setForeground(textColor);
        styleButton(refreshCaptures);
        refreshCaptures.addActionListener(event -> refreshSavedCaptures());
        savedCaptures.addActionListener(event -> {
            if (updatingSavedCaptures || source.getSelectedIndex() != 0) return;
            CaptureSummary selected = (CaptureSummary) savedCaptures.getSelectedItem();
            if (selected == null) return;
            input.setText(selected.runId());
            loadAws(selected.runId());
        });
        sidebar.add(card("Load a capture", panelColor, source, savedCapturesStatus, savedCaptures, refreshCaptures, inputLabel, input, retrieve));
        sidebar.add(Box.createVerticalGlue());
        root.add(sidebar, BorderLayout.EAST);
        source.addActionListener(event -> {
            boolean live = source.getSelectedIndex() == 1;
            boolean replaySource = source.getSelectedIndex() == REPLAY_SOURCE;
            input.setEnabled(!live && !replaySource);
            retrieve.setEnabled(!live);
            inputLabel.setVisible(!replaySource);
            input.setVisible(!replaySource);
            savedCapturesStatus.setVisible(!replaySource);
            savedCaptures.setVisible(!replaySource);
            refreshCaptures.setVisible(!replaySource);
            savedCaptures.setEnabled(!live && !replaySource);
            retrieve.setText(replaySource ? "Open recording..." : "Retrieve");
            if (!replaySource) pauseReplay();
            if (live) enableLive();
            else {
                liveMode = false;
                latestRequest++;
                status.setText(replaySource ? "Choose a .jsonl frame recording to replay." : "Pick a saved capture or enter a run ID.");
                if (!replaySource) refreshSavedCaptures();
            }
        });
        retrieve.addActionListener(event -> {
            if (source.getSelectedIndex() == REPLAY_SOURCE) {
                chooseRecording();
                return;
            }
            String id = input.getText().trim();
            if (id.isEmpty()) {
                status.setText("Enter a run ID.");
            } else loadAws(id);
        });
        input.addActionListener(event -> retrieve.doClick());
        updateWarning();
        window.setSize(1200, 800);
        window.setMinimumSize(new Dimension(760, 560));
        window.setLocationRelativeTo(null);
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (subscriber != null) {
                    try { subscriber.close(); } catch (Exception ignored) { }
                }
                if (robotSubscriber != null) {
                    try { robotSubscriber.close(); } catch (Exception ignored) { }
                }
                if (recorder != null) {
                    try { recorder.close(); } catch (Exception ignored) { }
                }
            }
        });
        connectRobot();
        refreshSavedCaptures();
    }

    // ---- Saved captures list (S3 listing + live notifications) ----

    /** Lists the captures in S3 in the background and fills the saved-captures box, newest first. */
    private void refreshSavedCaptures() {
        if (listingCaptures) return;
        listingCaptures = true;
        refreshCaptures.setEnabled(false);
        savedCapturesStatus.setText("Saved captures: loading...");
        new SwingWorker<java.util.List<CaptureSummary>, Void>() {
            protected java.util.List<CaptureSummary> doInBackground() throws Exception {
                try (S3Client s3 = S3Client.create()) {
                    return new S3CaptureLoader(s3, ClientConfig.require("CAPTURE_BUCKET")).listCaptures();
                }
            }
            protected void done() {
                listingCaptures = false;
                refreshCaptures.setEnabled(true);
                try { showSavedCaptures(get()); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                catch (Exception e) { savedCapturesStatus.setText("<html>Could not list captures:<br>" + escapeHtml(String.valueOf(causeMessage(e))) + "</html>"); }
            }
        }.execute();
    }

    private void showSavedCaptures(java.util.List<CaptureSummary> captures) {
        CaptureSummary previous = (CaptureSummary) savedCaptures.getSelectedItem();
        updatingSavedCaptures = true;
        try {
            savedCaptures.removeAllItems();
            for (CaptureSummary capture : captures) savedCaptures.addItem(capture);
            savedCaptures.setSelectedIndex(-1);
            if (previous != null) {
                for (CaptureSummary capture : captures) {
                    if (capture.runId().equals(previous.runId())) { savedCaptures.setSelectedItem(capture); break; }
                }
            }
        } finally {
            updatingSavedCaptures = false;
        }
        updateSavedCapturesStatus();
    }

    /** Puts a capture announced over MQTT at the top of the list without another S3 listing. */
    private void addSavedCapture(String runId, String capturedAt) {
        java.time.Instant savedAt;
        try { savedAt = java.time.Instant.parse(capturedAt); }
        catch (Exception e) { savedAt = java.time.Instant.now(); }
        CaptureSummary capture = new CaptureSummary(runId, savedAt);
        updatingSavedCaptures = true;
        try {
            for (int i = savedCaptures.getItemCount() - 1; i >= 0; i--) {
                if (savedCaptures.getItemAt(i).runId().equals(runId)) savedCaptures.removeItemAt(i);
            }
            savedCaptures.insertItemAt(capture, 0);
            savedCaptures.setSelectedIndex(0);
        } finally {
            updatingSavedCaptures = false;
        }
        updateSavedCapturesStatus();
    }

    private void updateSavedCapturesStatus() {
        int count = savedCaptures.getItemCount();
        savedCapturesStatus.setText(count == 0 ? "Saved captures: none yet"
            : "Saved captures: " + count + " (newest first)");
    }

    private void connectRobot() {
        if (robotSubscriber != null || robotConnecting) return;
        robotConnecting = true;
        robotStatus.setText("Robot: connecting; waiting for pose");
        new SwingWorker<RobotStateSubscriber, Void>() {
            protected RobotStateSubscriber doInBackground() throws Exception {
                String broker = System.getenv().getOrDefault("ROBOT_MQTT_BROKER", "wss://broker.hivemq.com:8884/mqtt");
                String sessionId = ClientConfig.require("ROBOT_SESSION_ID");
                String topic = "rover/play/" + sessionId + "/pose/state";
                RobotStateSubscriber created = new RobotStateSubscriber(broker, topic,
                    message -> SwingUtilities.invokeLater(() -> updateRobotPose(message)),
                    message -> SwingUtilities.invokeLater(() -> robotStatus.setText("Robot: " + message
                        + (robotPoseReceived ? "; last pose may be stale" : "; waiting for pose"))));
                try { created.start(); return created; }
                catch (Exception e) { created.close(); throw e; }
            }
            protected void done() {
                robotConnecting = false;
                try { robotSubscriber = get(); }
                catch (Exception e) { robotStatus.setText("Robot connection failed: " + causeMessage(e) + "; waiting for pose"); }
            }
        }.execute();
    }

    private void updateRobotPose(String message) {
        try {
            RobotPose pose = RobotPose.fromJson(message);
            view.setRobotOverlay(pose.warningRegion(0.1).toMillimetres());
            String[] names = {"Base", "Shoulder", "Elbow", "Wrist 1", "Wrist 2", "Wrist 3"};
            StringBuilder joints = new StringBuilder("<html>");
            for (int i = 0; i < names.length; i++) {
                joints.append(names[i]).append(": ").append(String.format(java.util.Locale.ROOT, "%.1f°", Math.toDegrees(pose.joints()[i]))).append("<br>");
            }
            robotJoints.setText(joints.append("</html>").toString());
            robotPoseReceived = true;
            latestRobotPose = message;
            robotStatus.setText("Robot: arm tracking (shared axes assumed)");
            updateWarning();
        } catch (Exception e) {
            robotStatus.setText("Robot: invalid pose: " + e.getMessage()
                + (robotPoseReceived ? "; last pose may be stale" : "; waiting for pose"));
        }
    }

    private void updateWarning() {
        WarningRegion region = cameraRegion;
        if (currentCloud == null) {
            view.setWarningResult(region, new ProximityResult(java.util.List.of()));
            return;
        }
        ProximityResult result = replay.analyze(currentCloud, region);
        view.setWarningResult(region, result);
        status.setForeground(result.hasWarning() ? new Color(255, 130, 115) : new Color(123, 213, 150));
        status.setText(result.hasWarning()
            ? "WARNING: " + result.getFlaggedCount() + " points in region" : "No points in warning region");
    }

    private void enableLive() {
        if (source.getSelectedIndex() != 1) {
            source.setSelectedIndex(1);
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
                    notification -> SwingUtilities.invokeLater(() -> {
                        addSavedCapture(notification.runId(), notification.capturedAt());
                        if (liveMode) loadAws(notification.runId());
                    }),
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
        load(runId, () -> replay.retrieve(runId));
    }

    /** Supplies a point cloud to a background capture-loading task. */
    private interface CloudSource { PointCloud read() throws Exception; }

    private void load(String runId, CloudSource source) {
        long request = ++latestRequest;
        status.setText("Loading " + runId + "...");
        new SwingWorker<PointCloud, Void>() {
            protected PointCloud doInBackground() throws Exception { return source.read(); }
            protected void done() {
                if (request != latestRequest) return;
                try {
                    showCloud("Run " + runId, "Run: " + escapeHtml(runId), get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); status.setText("Loading was interrupted");
                } catch (Exception e) { status.setText("Could not load or display capture: " + causeMessage(e)); }
            }
        }.execute();
    }

    /** Displays a metre-based camera cloud, re-runs the proximity check and records it if recording. */
    private void showCloud(String title, String detailsHtml, PointCloud cloud) {
        if (cloud.size() == 0) throw new IllegalArgumentException("The point cloud is empty");
        PointCloud transformed = cloud.transform(cameraTransform).toMillimetres();
        sourceCloud = cloud;
        currentCloud = transformed;
        viewTitle.setText(title);
        captureDetails.setText("<html>" + detailsHtml + "<br>Points: " + cloud.size() + "</html>");
        view.setPointCloud(currentCloud);
        updateWarning();
        recordFrame(cloud);
    }

    // ---- Replay of JSON Lines frame recordings ----

    private void chooseRecording() {
        Path recordings = Path.of("recordings");
        JFileChooser chooser = new JFileChooser(Files.isDirectory(recordings) ? recordings.toFile() : Path.of("").toAbsolutePath().toFile());
        chooser.setFileFilter(new FileNameExtensionFilter("Frame recordings (JSON Lines)", "jsonl"));
        if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) startReplay(chooser.getSelectedFile().toPath());
    }

    private void startReplay(Path path) {
        if (source.getSelectedIndex() != REPLAY_SOURCE) source.setSelectedIndex(REPLAY_SOURCE);
        pauseReplay();
        long request = ++latestRequest;
        String name = path.getFileName().toString();
        status.setText("Loading recording " + name + "...");
        new SwingWorker<FrameRecording, Void>() {
            protected FrameRecording doInBackground() throws Exception { return FrameRecording.read(path); }
            protected void done() {
                if (request != latestRequest) return;
                try {
                    recording = get();
                    recordingName = name;
                    replayIndex = 0;
                    showReplayFrame();
                    playReplay();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); status.setText("Loading was interrupted");
                } catch (Exception e) {
                    status.setText("Could not load recording: " + causeMessage(e));
                } finally { updateReplayControls(); }
            }
        }.execute();
    }

    private void playReplay() {
        if (recording == null) return;
        if (!loopReplay.isSelected() && replayIndex >= recording.size() - 1 && recording.size() > 1) {
            replayIndex = 0; // finished: start over from the first frame
            showReplayFrame();
        }
        replayPlaying = true;
        scheduleNextFrame();
        updateReplayControls();
    }

    private void pauseReplay() {
        replayPlaying = false;
        replayTimer.stop();
        updateReplayControls();
    }

    private void stepReplay() {
        if (recording == null) return;
        pauseReplay();
        replayIndex = (replayIndex + 1) % recording.size();
        showReplayFrame();
    }

    /** Timer tick while playing: show the next frame, wrapping or stopping at the end. */
    private void advanceReplay() {
        if (recording == null || !replayPlaying) return;
        if (replayIndex + 1 < recording.size()) replayIndex++;
        else if (loopReplay.isSelected()) replayIndex = 0;
        else { pauseReplay(); return; }
        showReplayFrame();
        scheduleNextFrame();
    }

    /** Waits the recorded gap between this frame and the next, so playback runs at capture speed. */
    private void scheduleNextFrame() {
        if (!replayPlaying || recording == null) return;
        long gap = replayIndex + 1 < recording.size()
            ? recording.get(replayIndex + 1).timestampMs() - recording.get(replayIndex).timestampMs() : 100;
        replayTimer.setRepeats(false);
        replayTimer.setInitialDelay((int) Math.max(1, Math.min(5000, gap)));
        replayTimer.restart();
    }

    private void showReplayFrame() {
        FrameRecording.Frame frame = recording.get(replayIndex);
        try {
            if (frame.robotPose() != null) updateRobotPose(frame.robotPose());
            showCloud(recordingName + " · frame " + frame.index(), "Recording: " + escapeHtml(recordingName), frame.cloud());
        } catch (Exception e) {
            status.setText("Frame " + frame.index() + " could not be shown: " + e.getMessage());
        }
        long start = recording.get(0).timestampMs();
        replayStatus.setText(String.format(java.util.Locale.ROOT, "Frame %d / %d  ·  %.1f s / %.1f s",
            replayIndex + 1, recording.size(), (frame.timestampMs() - start) / 1000.0, recording.durationMs() / 1000.0));
    }

    private void updateReplayControls() {
        playPause.setEnabled(recording != null);
        stepFrame.setEnabled(recording != null);
        playPause.setText(replayPlaying ? "Pause" : "Play");
    }

    // ---- Recording displayed frames to JSON Lines ----

    private void startRecording() {
        Path dir = Path.of("recordings");
        String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        JFileChooser chooser = new JFileChooser(Files.isDirectory(dir) ? dir.toFile() : Path.of("").toAbsolutePath().toFile());
        chooser.setFileFilter(new FileNameExtensionFilter("Frame recordings (JSON Lines)", "jsonl"));
        chooser.setSelectedFile(new java.io.File("session-" + stamp + ".jsonl"));
        if (chooser.showSaveDialog(window) != JFileChooser.APPROVE_OPTION) { recordToggle.setSelected(false); return; }
        Path path = chooser.getSelectedFile().toPath();
        if (!path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jsonl"))
            path = path.resolveSibling(path.getFileName() + ".jsonl");
        if (Files.exists(path) && javax.swing.JOptionPane.showConfirmDialog(window, "Overwrite " + path.getFileName() + "?",
                "Record frames", javax.swing.JOptionPane.YES_NO_OPTION) != javax.swing.JOptionPane.YES_OPTION) {
            recordToggle.setSelected(false);
            return;
        }
        try {
            recorder = new FrameRecorder(path);
            recordToggle.setText("Stop recording");
            recordStatus.setForeground(new Color(255, 130, 115));
            recordStatus.setText("<html>● Recording to " + escapeHtml(path.getFileName().toString()) + "<br>0 frames</html>");
        } catch (Exception e) {
            recordToggle.setSelected(false);
            recordStatus.setText("Could not start recording: " + e.getMessage());
        }
    }

    private void stopRecording() {
        recordToggle.setSelected(false);
        recordToggle.setText("Record frames");
        recordStatus.setForeground(new Color(168, 180, 192));
        if (recorder == null) return;
        int frames = recorder.frameCount();
        try { recorder.close(); recordStatus.setText("Saved " + frames + " frames"); }
        catch (Exception e) { recordStatus.setText("Recording may be incomplete: " + e.getMessage()); }
        recorder = null;
    }

    private void recordFrame(PointCloud cloud) {
        if (recorder == null) return;
        try {
            recorder.append(cloud, latestRobotPose);
            String text = recordStatus.getText();
            recordStatus.setText(text.substring(0, text.lastIndexOf("<br>") + 4) + recorder.frameCount() + " frames</html>");
        } catch (Exception e) {
            String message = e.getMessage();
            stopRecording();
            recordStatus.setText("Recording stopped: " + message);
        }
    }

    private static JPanel card(String title, Color color, java.awt.Component... components) {
        JPanel panel = new JPanel() {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        panel.setBackground(color);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        panel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        JLabel heading = new JLabel(title);
        heading.setForeground(new Color(168, 180, 192));
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 13f));
        panel.add(heading);
        panel.add(Box.createVerticalStrut(10));
        for (java.awt.Component component : components) {
            if (component instanceof javax.swing.JComponent c) c.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
            panel.add(component);
            panel.add(Box.createVerticalStrut(8));
        }
        return panel;
    }

    private static void styleButton(javax.swing.AbstractButton button) {
        button.setBackground(new Color(47, 56, 65));
        button.setForeground(new Color(226, 232, 238));
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(62, 72, 82)),
            BorderFactory.createEmptyBorder(8, 12, 8, 12)));
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String causeMessage(Exception e) {
        Throwable cause = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
        return cause.getMessage();
    }
}
