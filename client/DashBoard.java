import java.awt.BorderLayout;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

public class DashBoard {
    public static void main(String[] args) {
        Path sample = Path.of("capture/samples/cow.ply");

        try (InputStream input = Files.newInputStream(sample)) {
            PointCloud cloud = PointCloud.fromPly(input);
            String runId = cloud.getRunId() != null ? cloud.getRunId() : "Unknown";

            if (cloud.size() == 0) {
                throw new IOException("The point cloud contains no points.");
            }

            WarningRegion region = new WarningRegion(-0.8, 0.8, -0.8, 0.8, 0.0, 1.2);
            ProximityResult result = new ProximityAnalyzer().analyze(cloud, region);
            System.out.println("Warning: " + result.hasWarning());
            System.out.println("Points inside region: " + result.getFlaggedCount());

            SwingUtilities.invokeLater(() -> showCapture(runId, cloud, region, result));
        } catch (IOException e) {
            SwingUtilities.invokeLater(() ->
                JOptionPane.showMessageDialog(
                    null,
                    "Could not load the point cloud: " + e.getMessage(),
                    "Capture error",
                    JOptionPane.ERROR_MESSAGE
                )
            );
        }
    }

    private static void showCapture(String runId, PointCloud cloud, WarningRegion region, ProximityResult result) {
        try {
            PointCloudView view = new PointCloudView();
            view.setPointCloud(cloud);
            view.setWarningResult(region, result);

            JFrame window = new JFrame("Point Cloud");
            window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            window.setLayout(new BorderLayout());
            String status = result.hasWarning()
                ? "WARNING: " + result.getFlaggedCount() + " points in region"
                : "SAFE: no points in region";
            window.add(new JLabel("Run ID: " + runId + " | " + status), BorderLayout.NORTH);
            window.add(view, BorderLayout.CENTER);
            window.setSize(800, 600);
            window.setLocationRelativeTo(null);
            window.setVisible(true);
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(
                null,
                "Could not display the point cloud: " + e.getMessage(),
                "Display error",
                JOptionPane.ERROR_MESSAGE
            );
        }
    }
}
