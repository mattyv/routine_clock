import getpass
import os
from pathlib import Path
import re
import subprocess
import sys
import warnings

ADB = Path.home() / "Library/Android/sdk/platform-tools/adb"

SUPPORTED_MODELS = {"SM-T865", "TB330FU"}


def pair():
    warnings.simplefilter("error", getpass.GetPassWarning)
    line = getpass.getpass("Paste the NAS line here and press Return (hidden): ")
    config = configuration(line, os.getenv("CLOCK_ORIGIN"))
    input("Tap the empty Configuration field on the tablet, then press Return on the Mac: ")
    ensure_clock_focused()
    type_over_usb(config)
    print("USB input sent. Tap Link on the tablet.")

# NAS record and Android input details
def configuration(line, local_origin=None):
    name, read, command = line.split()
    origin = local_origin if name == "tablet" else name
    if not valid_origin(origin) or not all(valid_token(token) for token in (read, command)):
        raise ValueError
    return f"{origin} {read} {command}"


def valid_origin(origin):
    match = re.fullmatch(r"https://[a-zA-Z0-9.-]+(?::([0-9]{1,5}))?", origin or "")
    return bool(match and 1 <= int(match.group(1) or "443") <= 65535)


def valid_token(token):
    return bool(re.fullmatch(r"[A-Za-z0-9_-]{43}", token))


def tablet(command, data=""):
    return subprocess.run([ADB, "-d", "shell", command], input=data, text=True,
                          capture_output=True, check=True, timeout=15).stdout.strip()

def ensure_clock_focused():
    if tablet("getprop ro.product.model") not in SUPPORTED_MODELS:
        sys.exit("Connect just the Tab S6 or Lenovo TB330FU by USB.")
    if "clock.probe/clock.probe.ClockActivity" not in tablet("dumpsys window | grep mCurrentFocus"):
        sys.exit("Open Routine Clock on the tablet first.")

def type_over_usb(config):
    tablet('IFS= read -r line && input text "$line"', config.replace(" ", "%s") + "\n")

if __name__ == "__main__":
    try:
        pair()
    except ValueError:
        sys.exit("Copy the whole single pairing line, including the HTTPS URL, or set CLOCK_ORIGIN for a tablet record.")
    except (OSError, subprocess.SubprocessError, EOFError, getpass.GetPassWarning):
        sys.exit("Check the USB connection and run from a Mac Terminal tab.")
