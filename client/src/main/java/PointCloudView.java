import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.HashSet;
import java.util.Set;
import javax.swing.JPanel;

/** Renders the point cloud, robot overlay, camera, and warning region. */
public class PointCloudView extends JPanel {
    private PointCloud cloud;
    private WarningRegion region;
    private WarningRegion robotOverlay;
    private CameraTransform cameraTransform = CameraTransform.identity();
    private Set<Point3D> flaggedPoints = Set.of();
    private double angleY = Math.toRadians(35);
    private double angleX = Math.toRadians(20);
    private double zoom = 1.0;
    private int lastX;
    private int lastY;
    private boolean showArm = true;
    private boolean showRegion = true;

    public PointCloudView() {
        setBackground(new Color(17, 22, 27));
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

    public void resetView() { angleY = Math.toRadians(35); angleX = Math.toRadians(20); zoom = 1.0; repaint(); }
    public void setArmVisible(boolean visible) { showArm = visible; repaint(); }
    public void setRegionVisible(boolean visible) { showRegion = visible; repaint(); }

    public void setCameraTransform(CameraTransform transform) {
        cameraTransform = transform;
        repaint();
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

    public void setRobotOverlay(WarningRegion robotOverlay) {
        // Robot kinematics use Z as up; map the overlay into the viewer's Y-up axes.
        this.robotOverlay = robotOverlay == null ? null : new WarningRegion(
            robotOverlay.getPath().stream().map(p -> new Point3D(p.getX(), p.getZ(), p.getY())).toList(),
            robotOverlay.getRadius());
        repaint();
    }

    private Point project(double x, double y, double z,
            double centerX, double centerY, double centerZ, double scale) {
        x -= centerX;
        y -= centerY;
        z -= centerZ;
        // Yaw around vertical Y, then tilt the view using Z as depth.
        double rotatedX = x * Math.cos(angleY) - z * Math.sin(angleY);
        double depth = x * Math.sin(angleY) + z * Math.cos(angleY);
        double rotatedY = y * Math.cos(angleX) - depth * Math.sin(angleX);
        return new Point((int) (getWidth() / 2.0 + rotatedX * scale),
            (int) (getHeight() / 2.0 - rotatedY * scale));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);

        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.BLUE);

            // Center and scale the cloud to fit the panel.
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;

            for (Point3D p : cloud == null ? java.util.List.<Point3D>of() : cloud.getPoints()) {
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
                if (!region.getPath().isEmpty()) {
                    Point3D base = region.getPath().get(0);
                    minX = Math.min(minX, base.getX() - 600); maxX = Math.max(maxX, base.getX() + 600);
                    minY = Math.min(minY, base.getY() - 600); maxY = Math.max(maxY, base.getY() + 600);
                }
            }
            if (robotOverlay != null) {
                minX = Math.min(minX, robotOverlay.getXMin()); maxX = Math.max(maxX, robotOverlay.getXMax());
                minY = Math.min(minY, robotOverlay.getYMin()); maxY = Math.max(maxY, robotOverlay.getYMax());
                minZ = Math.min(minZ, robotOverlay.getZMin()); maxZ = Math.max(maxZ, robotOverlay.getZMax());
            }

            // A 100 mm camera body, centered at the camera origin.
            Point3D[] cameraCorners = new Point3D[8];
            for (int i = 0; i < cameraCorners.length; i++) {
                Point3D corner = cameraTransform.apply(new Point3D(
                    (i & 1) == 0 ? -0.05 : 0.05,
                    (i & 2) == 0 ? -0.05 : 0.05,
                    (i & 4) == 0 ? -0.05 : 0.05));
                cameraCorners[i] = new Point3D(corner.getX() * 1000, corner.getY() * 1000, corner.getZ() * 1000);
                Point3D p = cameraCorners[i];
                minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
                minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
                minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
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

            if (showArm && robotOverlay != null && robotOverlay != region && !robotOverlay.getPath().isEmpty()) {
                drawFloor(g, robotOverlay.getPath().get(0), centerX, centerY, centerZ, scale);
            }
            if (showRegion && region != null && !region.getPath().isEmpty()) {
                java.util.List<Point3D> path = region.getPath();
                drawFloor(g, path.get(0), centerX, centerY, centerZ, scale);
                g.setColor(new Color(220, 120, 0, 70));
                g.setStroke(new BasicStroke((float) Math.max(1, 2 * region.getRadius() * scale),
                    BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 1; i < path.size(); i++) {
                    Point3D a = path.get(i - 1), b = path.get(i);
                    Point pa = project(a.getX(), a.getY(), a.getZ(), centerX, centerY, centerZ, scale);
                    Point pb = project(b.getX(), b.getY(), b.getZ(), centerX, centerY, centerZ, scale);
                    g.drawLine(pa.x, pa.y, pb.x, pb.y);
                }
                g.setStroke(new BasicStroke(2));
                g.setColor(new Color(150, 75, 0));
                for (int i = 1; i < path.size(); i++) {
                    Point3D a = path.get(i - 1), b = path.get(i);
                    Point pa = project(a.getX(), a.getY(), a.getZ(), centerX, centerY, centerZ, scale);
                    Point pb = project(b.getX(), b.getY(), b.getZ(), centerX, centerY, centerZ, scale);
                    g.drawLine(pa.x, pa.y, pb.x, pb.y);
                }
            } else if (showRegion && region != null) {
                Point[] corners = new Point[8];
                for (int i = 0; i < 8; i++) {
                    corners[i] = project((i & 1) == 0 ? region.getXMin() : region.getXMax(),
                        (i & 2) == 0 ? region.getYMin() : region.getYMax(),
                        (i & 4) == 0 ? region.getZMin() : region.getZMax(),
                        centerX, centerY, centerZ, scale);
                }
                g.setColor(new Color(249, 190, 46));
                for (int i = 0; i < 8; i++) {
                    for (int bit = 1; bit <= 4; bit <<= 1) {
                        if ((i & bit) == 0) {
                            Point a = corners[i], b = corners[i | bit];
                            g.drawLine(a.x, a.y, b.x, b.y);
                        }
                    }
                }
            }
            if (showArm && robotOverlay != null && robotOverlay != region) {
                java.util.List<Point3D> path = robotOverlay.getPath();
                if (!path.isEmpty()) {
                    g.setStroke(new BasicStroke(10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.setColor(new Color(210, 218, 226));
                    for (int i = 1; i < path.size(); i++) {
                        Point3D a = path.get(i - 1), b = path.get(i);
                        Point pa = project(a.getX(), a.getY(), a.getZ(), centerX, centerY, centerZ, scale);
                        Point pb = project(b.getX(), b.getY(), b.getZ(), centerX, centerY, centerZ, scale);
                        g.drawLine(pa.x, pa.y, pb.x, pb.y);
                    }
                    g.setColor(new Color(250, 193, 48));
                    for (Point3D joint : path) {
                        Point p = project(joint.getX(), joint.getY(), joint.getZ(), centerX, centerY, centerZ, scale);
                        g.fillOval(p.x - 5, p.y - 5, 10, 10);
                    }
                }
            }
            for (Point3D p : cloud == null ? java.util.List.<Point3D>of() : cloud.getPoints()) {
                Point screen = project(p.getX(), p.getY(), p.getZ(), centerX, centerY, centerZ, scale);
                g.setColor(flaggedPoints.contains(p) ? new Color(255, 164, 65) : new Color(134, 153, 178));
                g.fillOval(screen.x - 2, screen.y - 2, 4, 4);
            }
            Point[] cameraScreen = new Point[8];
            for (int i = 0; i < cameraCorners.length; i++) {
                Point3D p = cameraCorners[i];
                cameraScreen[i] = project(p.getX(), p.getY(), p.getZ(), centerX, centerY, centerZ, scale);
            }
            g.setColor(new Color(170, 175, 180));
            g.setStroke(new BasicStroke(2));
            for (int i = 0; i < cameraScreen.length; i++) {
                for (int bit = 1; bit <= 4; bit <<= 1) {
                    if ((i & bit) == 0) {
                        Point a = cameraScreen[i], b = cameraScreen[i | bit];
                        g.drawLine(a.x, a.y, b.x, b.y);
                    }
                }
            }
            g.drawString("Camera", cameraScreen[7].x + 5, cameraScreen[7].y - 5);
        } finally {
            g.dispose();
        }
    }

    private void drawFloor(Graphics2D g, Point3D base,
            double centerX, double centerY, double centerZ, double scale) {
        // A 1200 mm square reference grid centered on the robot base.
        double halfSize = 600;
        int[] xs = new int[4], ys = new int[4];
        double[][] corners = {{-halfSize, -halfSize}, {halfSize, -halfSize},
            {halfSize, halfSize}, {-halfSize, halfSize}};
        for (int i = 0; i < corners.length; i++) {
            Point p = project(base.getX() + corners[i][0], base.getY(), base.getZ() + corners[i][1],
                centerX, centerY, centerZ, scale);
            xs[i] = p.x;
            ys[i] = p.y;
        }
        g.setColor(new Color(26, 34, 40));
        g.fillPolygon(xs, ys, 4);
        g.setColor(new Color(48, 61, 69));
        g.setStroke(new BasicStroke(1));
        for (int i = 0; i <= 6; i++) {
            double offset = -halfSize + i * 200;
            Point a = project(base.getX() + offset, base.getY(), base.getZ() - halfSize, centerX, centerY, centerZ, scale);
            Point b = project(base.getX() + offset, base.getY(), base.getZ() + halfSize, centerX, centerY, centerZ, scale);
            g.drawLine(a.x, a.y, b.x, b.y);
            a = project(base.getX() - halfSize, base.getY(), base.getZ() + offset, centerX, centerY, centerZ, scale);
            b = project(base.getX() + halfSize, base.getY(), base.getZ() + offset, centerX, centerY, centerZ, scale);
            g.drawLine(a.x, a.y, b.x, b.y);
        }
    }
}
