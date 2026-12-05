import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import javax.swing.JPanel;

public class PointCloudView extends JPanel {
    private PointCloud cloud;

    public void setPointCloud(PointCloud cloud) {
        this.cloud = cloud;
        repaint(); // Ask Swing to redraw the panel.
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);

        if (cloud == null || cloud.size() == 0) {
            return;
        }

        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setColor(Color.BLUE);

            // Fixed viewing angles, in radians.
            double angleY = Math.toRadians(35);
            double angleX = Math.toRadians(20);

            // Center and scale the cloud to fit the panel.
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;

            for (Point3D p : cloud.getPoints()) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
                minZ = Math.min(minZ, p.getZ());
                maxX = Math.max(maxX, p.getX());
                maxY = Math.max(maxY, p.getY());
                maxZ = Math.max(maxZ, p.getZ());
            }

            double centerX = (minX + maxX) / 2;
            double centerY = (minY + maxY) / 2;
            double centerZ = (minZ + maxZ) / 2;
            double extent = Math.max(maxX - minX,
                Math.max(maxY - minY, maxZ - minZ));

            // Prevent division by zero for a cloud containing one location.
            double scale = extent == 0 ? 1
                : 0.6 * Math.min(getWidth(), getHeight()) / extent;

            for (Point3D p : cloud.getPoints()) {
                double x = p.getX() - centerX;
                double y = p.getY() - centerY;
                double z = p.getZ() - centerZ;

                // Rotate around the Y axis.
                double rotatedX = x * Math.cos(angleY) + z * Math.sin(angleY);
                double rotatedZ = -x * Math.sin(angleY) + z * Math.cos(angleY);

                // Rotate around the X axis.
                double rotatedY = y * Math.cos(angleX) - rotatedZ * Math.sin(angleX);

                int screenX = (int) (getWidth() / 2.0 + rotatedX * scale);
                int screenY = (int) (getHeight() / 2.0 - rotatedY * scale);

                g.fillOval(screenX - 3, screenY - 3, 6, 6);
            }
        } finally {
            g.dispose();
        }
    }
}