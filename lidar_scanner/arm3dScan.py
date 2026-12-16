import serial
import math
import time
import boto3

from datetime import datetime, timezone
from gpiozero import AngularServo
from botocore.exceptions import BotoCoreError, ClientError
from boto3.exceptions import S3UploadFailedError

SERVO_GPIO = 18
SERIAL_PORT = "/dev/serial0"
BAUD_RATE = 115200

START_ANGLE = -90
END_ANGLE = 90
STEP = 5
SETTLE_TIME = 0.3
SAMPLES = 15

AWS_REGION = ""
BUCKET_NAME = ""
S3_PREFIX = ""

TIMESTAMP = datetime.now(timezone.utc).strftime(
    "%Y%m%dT%H%M%SZ"
)

OUTPUT_FILE = f"{TIMESTAMP}.ply"

points = []

def read_distance(ser):

    deadline = time.monotonic() + 2

    while time.monotonic() < deadline:

        if ser.read(1) != b'\x59':
            continue

        if ser.read(1) != b'\x59':
            continue

        data = ser.read(7)

        if len(data) != 7:
            continue

        checksum = (
            0x59 + 0x59 + sum(data[:6])
        ) & 0xFF

        if checksum != data[6]:
            continue

        distance = int.from_bytes(
            data[:2], "little"
        )

        if 20 <= distance <= 800:
            return distance / 100.0

    return None

def save_ply(filename, points):

    with open(filename, "w", encoding="ascii") as file:

        file.write("ply\n")
        file.write("format ascii 1.0\n")
        file.write(f"comment timestamp {TIMESTAMP}\n")
        file.write("comment units meters\n")
        file.write(f"element vertex {len(points)}\n")
        file.write("property float x\n")
        file.write("property float y\n")
        file.write("property float z\n")
        file.write("end_header\n")

        for x, y, z in points:
            file.write(
                f"{x:.6f} {y:.6f} {z:.6f}\n"
            )

    print(f"Saved {len(points)} points to {filename}")


def upload_to_s3(filename):

    object_key = f"{S3_PREFIX}/{TIMESTAMP}.ply"

    try:

        s3 = boto3.client(
            "s3",
            region_name=AWS_REGION
        )

        print("Uploading point cloud to AWS...")

        s3.upload_file(
            filename,
            BUCKET_NAME,
            object_key,
            ExtraArgs={
                "ContentType": "application/octet-stream",
                "Metadata": {
                    "timestamp": TIMESTAMP,
                    "point-count": str(len(points))
                }
            }
        )

        print("Upload successful!")
        print(f"s3://{BUCKET_NAME}/{object_key}")

        return True

    except (
        BotoCoreError,
        ClientError,
        S3UploadFailedError,
        OSError
    ) as error:

        print(f"Upload failed: {error}")
        print(f"Local file preserved: {filename}")

        return False


def scan():

    with AngularServo(
        SERVO_GPIO,
        initial_angle=None
    ) as servo, serial.Serial(
        SERIAL_PORT,
        BAUD_RATE,
        timeout=0.1
    ) as ser:

        try:

            print("Starting automatic LiDAR scan...")
            print(f"Timestamp: {TIMESTAMP}")

            servo.angle = 0
            time.sleep(1)

            for angle in range(
                START_ANGLE,
                END_ANGLE + 1,
                STEP
            ):

                servo.angle = angle

                time.sleep(SETTLE_TIME)

                ser.reset_input_buffer()

                theta = math.radians(angle)

                for sample in range(SAMPLES):

                    distance = read_distance(ser)

                    if distance is None:
                        print("Invalid measurement. Skipping.")
                        continue

                    x = distance * math.cos(theta)
                    y = distance * math.sin(theta)
                    z = 0.0

                    points.append((x, y, z))

                    print(
                        f"Angle: {angle:4}° | "
                        f"Sample: {sample + 1}/{SAMPLES} | "
                        f"Distance: {distance:.2f} m | "
                        f"Points: {len(points)}"
                    )

            print("Scan complete.")

            servo.angle = 0
            time.sleep(1)

        finally:
            servo.detach()


def main():

    try:
        scan()

    except KeyboardInterrupt:
        print("\nScan interrupted.")

    finally:

        if points:

            save_ply(OUTPUT_FILE, points)

            upload_to_s3(OUTPUT_FILE)

        else:
            print("No points captured. Skipping upload.")

        print("Scanner stopped.")


if __name__ == "__main__":
    main()
