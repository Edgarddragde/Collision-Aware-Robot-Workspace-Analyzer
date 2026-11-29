#!/usr/bin/env bash
# Capture a sequence of still images from a macOS camera for point-cloud reconstruction.
#
# Move the camera slowly in an arc around a stationary, textured object while this runs
# (or rotate the object on a turntable against a plain background). See the capture
# procedure in docs/architecture/capture-format.md.
#
# Usage:
#   tools/capture_images.sh <output_dir> [num_images] [camera_index] [seconds_between]
#
# Defaults: 30 images from camera 0, one every 1s. Requires ffmpeg (brew install ffmpeg).
# List cameras with:
#   ffmpeg -f avfoundation -list_devices true -i ""
set -euo pipefail

OUT="${1:?output dir required}"
COUNT="${2:-30}"
CAM="${3:-0}"
GAP="${4:-1}"

mkdir -p "$OUT"
echo "Capturing $COUNT images from camera $CAM into $OUT (one every ${GAP}s)."
echo "Move the camera slowly around the object now. Ctrl-C to stop early."

for i in $(seq 0 $((COUNT - 1))); do
    n=$(printf "%03d" "$i")
    # -frames:v 1 grabs a single frame; a short warm-up avoids a black first frame.
    ffmpeg -hide_banner -loglevel error \
        -f avfoundation -framerate 30 -video_size 1280x720 -i "${CAM}" \
        -frames:v 1 -update 1 "$OUT/img_${n}.png"
    echo "  captured img_${n}.png"
    sleep "$GAP"
done

echo "Done. $COUNT images in $OUT"
echo "Reconstruct with: ./build/capture --images \"$OUT\" --out /tmp/recon.ply"
