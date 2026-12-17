## Lidar scanner
Using a lidar scanner mounted on a Raspberry Pi 4, we tested uploading an ASCII .ply file to the configured S3 bucket. 
This python script configures the servo motors' movement, receives the data from the lidar scanner, and uploads the .ply file to the S3 bucket. 

To run:
```bash
python3 arm3dScan
```
