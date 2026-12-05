import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

public class DashBoard {
    public static void main(String[] args) {
        Path sample = Path.of("capture/samples/iphone_capture_273.ply");

        try (InputStream input = Files.newInputStream(sample)) {
            PointCloud cloud = PointCloud.fromPly(input);

            System.out.println("Loaded " + cloud.size() + " points:");
            for (Point3D point : cloud.getPoints()) {
                System.out.println(
                    point.getX() + ", " + point.getY() + ", " + point.getZ()
                );
            }
            SwingUtilities.invokeLater(() -> {
                PointCloudView view = new PointCloudView();
                view.setPointCloud(cloud);

                JFrame window = new JFrame("Point Cloud");
                window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
                window.add(view);
                window.setSize(800, 600);
                window.setVisible(true);
            });
        } catch (IOException e) {
            System.err.println("Could not load point cloud: " + e.getMessage());
        }
    }
}
