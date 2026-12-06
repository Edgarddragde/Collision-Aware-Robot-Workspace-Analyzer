import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.HashSet;
import java.util.Set;
import javax.swing.JPanel;

public class PointCloudView extends JPanel {
    private PointCloud cloud;
    private WarningRegion region;
    private Set<Point3D> flaggedPoints = Set.of();
    private double angleY = Math.toRadians(35);
    private double angleX = Math.toRadians(20);
    private double zoom = 1.0;
    private int lastX;
    private int lastY;

    public PointCloudView() {
        MouseAdapter controls = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                lastX = event.getX();
                lastY = event.getY();
            }

            @Override
            public void mouseDragged(MouseEvent event) {
                angleY += (event.getX() - lastX) * 0.01;
                angleX += (event.getY() - lastY) * 0.01;
                lastX = event.getX();
                lastY = event.getY();
                repaint();
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent event) {
                zoom = Math.max(0.1, Math.min(10.0,
                    zoom * Math.pow(1.1, -event.getPreciseWheelRotation())));
                repaint();
            }
        };
        addMouseListener(controls);
        addMouseMotionListener(controls);
        addMouseWheelListener(controls);
    }

    public void setPointCloud(PointCloud cloud) {
        this.cloud = cloud;
        repaint(); // Ask Swing to redraw the panel.
    }

    public void setWarningResult(WarningRegion region, ProximityResult result) {
        this.region = region;
        this.flaggedPoints = new HashSet<>(result.getFlaggedPoints());
        repaint();
    }

    private Point project(double x, double y, double z,
            double centerX, double centerY, double centerZ, double scale) {
        x -= centerX;
        y -= centerY;
        z -= centerZ;
        double rotatedX = x * Math.cos(angleY) + z * Math.sin(angleY);
        double rotatedZ = -x * Math.sin(angleY) + z * Math.cos(angleY);
        double rotatedY = y * Math.cos(angleX) - rotatedZ * Math.sin(angleX);
        return new Point((int) (getWidth() / 2.0 + rotatedX * scale),
            (int) (getHeight() / 2.0 - rotatedY * scale));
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

            if (region != null) {
                minX = Math.min(minX, region.getXMin()); maxX = Math.max(maxX, region.getXMax());
                minY = Math.min(minY, region.getYMin()); maxY = Math.max(maxY, region.getYMax());
                minZ = Math.min(minZ, region.getZMin()); maxZ = Math.max(maxZ, region.getZMax());
            }

            double centerX = (minX + maxX) / 2;
            double centerY = (minY + maxY) / 2;
            double centerZ = (minZ + maxZ) / 2;
            double extent = Math.max(maxX - minX,
                Math.max(maxY - minY, maxZ - minZ));

            // Prevent division by zero for a cloud containing one location.
            double scale = extent == 0 ? 1
                : 0.6 * Math.min(getWidth(), getHeight()) / extent;
            scale *= zoom;

            if (region != null) {
                Point[] corners = new Point[8];
                for (int i = 0; i < 8; i++) {
                    corners[i] = project((i & 1) == 0 ? region.getXMin() : region.getXMax(),
                        (i & 2) == 0 ? region.getYMin() : region.getYMax(),
                        (i & 4) == 0 ? region.getZMin() : region.getZMax(),
                        centerX, centerY, centerZ, scale);
                }
                g.setColor(new Color(220, 120, 0));
                for (int i = 0; i < 8; i++) {
                    for (int bit = 1; bit <= 4; bit <<= 1) {
                        if ((i & bit) == 0) {
                            Point a = corners[i], b = corners[i | bit];
                            g.drawLine(a.x, a.y, b.x, b.y);
                        }
                    }
                }
            }
            for (Point3D p : cloud.getPoints()) {
                Point screen = project(p.getX(), p.getY(), p.getZ(), centerX, centerY, centerZ, scale);
                g.setColor(flaggedPoints.contains(p) ? Color.RED : Color.BLUE);
                g.fillOval(screen.x - 3, screen.y - 3, 6, 6);
            }
        } finally {
            g.dispose();
        }
    }
}
