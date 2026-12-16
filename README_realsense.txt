Synthetic RealSense-style RGB-D point cloud, not hardware capture or native SDK format.
60 frames, 10 Hz, 6 seconds nominal duration, 160x120 rays per frame before missing samples.
JSON Lines: one frame per line; points are arrays [x,y,z,r,g,b]. XYZ in meters, RGB integers 0–255. Camera coordinates: X right, Y down, Z forward (axial depth). Fixed camera, moving yellow box, static red and blue boxes, floor and back wall. Approximate noise 3 mm standard deviation and 0.5% random missing points (omitted). Intrinsics fx=fy=135 px, cx=79.5, cy=59.5.
Replay: read one line, parse JSON, publish or process, wait 100 ms, repeat. For MQTT use a local broker and check maximum message size; alternatively split frames into chunks.
scene_rgb.png and scene_preview.png correspond to frame 0 (RGB includes pixels whose depth is missing). No physical sensor calibration, SDK emulation, or hardware validation.
