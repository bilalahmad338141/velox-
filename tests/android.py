"""Exercise the downloadable universal APK on a booted Android emulator."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    result = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=40, check=True)
    return result.stdout


def wait_for(label):
    deadline = time.monotonic() + 80
    labels = []
    while time.monotonic() < deadline:
        try:
            path = "/data/local/tmp/velox-window.xml"
            adb("shell", "uiautomator", "dump", path)
            nodes = ET.fromstring(adb("shell", "cat", path)).iter("node")
            labels = []
            for node in nodes:
                value = node.get("text") or node.get("content-desc") or ""
                labels.append(value)
                if label.lower() in value.lower():
                    return [int(n) for n in re.findall(r"\d+", node.get("bounds"))]
        except (ET.ParseError, subprocess.SubprocessError):
            pass
        time.sleep(1)
    raise AssertionError(f"Missing {label!r} on Android. Last screen: {labels}")


def tap(label):
    left, top, right, bottom = wait_for(label)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


package = "com.hassanahmad.velox.preview"
adb("install", "--no-incremental", "-r", os.getenv("VELOX_APK", "build/android/velox-universal.apk"))
adb("shell", "pm", "grant", package, "android.permission.ACCESS_COARSE_LOCATION")
adb("shell", "pm", "grant", package, "android.permission.ACCESS_FINE_LOCATION")
adb("shell", "wm", "size", "412x850")
adb("shell", "wm", "density", "160")
adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
adb("shell", "wm", "dismiss-keyguard")
adb("shell", "am", "start", "-W", "-n", package + "/com.hassanahmad.velox.MainActivity")
tap("Start")
wait_for("Hold to stop")
for longitude in ["74.01", "74.0101", "74.0102"]:
    adb("emu", "geo", "fix", longitude, "31.5", "130", "12", "15")
    time.sleep(2)
wait_for("GPS")
left, top, right, bottom = wait_for("Hold to stop")
x, y = str((left + right) // 2), str((top + bottom) // 2)
adb("shell", "input", "swipe", x, y, x, y, "1500")
wait_for("Trip stopped")
print("Verified APK cold launch, WebView GPS permission, live fixes and hold to stop.")
