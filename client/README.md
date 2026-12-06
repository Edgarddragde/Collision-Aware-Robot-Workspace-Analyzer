# Client warning region

The local dashboard configures an axis-aligned box in `DashBoard.java` using
`WarningRegion(xMin, xMax, yMin, yMax, zMin, zMax)`. The current sample bounds
are x = -1.5 to 1.0, y = 0.8 to 2.2, and z = -0.75 to -0.15 for the cow sample.
Boundary points count as inside.
Change these values to match the capture and the region being monitored.

Bounds use the same coordinate system and units as the point cloud. The bundled
iPhone reconstruction uses relative-scale coordinates, not calibrated meters.
Use metric bounds only with a capture whose scale is known to be metric.
The orange box marks the region; red points are inside it and blue points are outside.

From the repository root, compile the client and run the proximity tests:

```powershell
javac client/Point3D.java client/PointCloud.java client/WarningRegion.java client/ProximityAnalyzer.java client/ProximityResult.java client/ProximityTest.java
java -cp client ProximityTest
```
