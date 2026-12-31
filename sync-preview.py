"""Exercise the real parent form and a read-only debug display on the tablet emulator."""
import os
import re
import subprocess
import time
import urllib.parse
import urllib.request
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parent
NAS = Path(os.environ.get("NAS_ROOT", ROOT.parent / "nas-search-mcp")).resolve()
SERIAL = "emulator-5580"
ADB = Path(os.environ.get("ANDROID_HOME", Path.home() / "Library/Android/sdk")) / "platform-tools/adb"
PREVIEW = ROOT / "build" / "routine-preview"
HTTP = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def main():
    if tablet("emu", "avd", "name").splitlines()[0] != "RoutineClockTablet":
        raise RuntimeError("Expected RoutineClockTablet on " + SERIAL)
    subprocess.run(["go", "build", "-tags", "sqlite_fts5", "-o", PREVIEW, "./cmd/routine-clock"],
                   cwd=NAS, check=True)
    run_demo(verify_planner)
    run_demo(verify_sync)


def run_demo(check):
    with subprocess.Popen([PREVIEW, "-demo"], stdout=subprocess.PIPE, text=True) as service:
        try:
            origin = service.stdout.readline().strip().split()[-1].rstrip("/")
            if not re.fullmatch(r"http://127\.0\.0\.1:[0-9]+", origin):
                raise RuntimeError("Expected a loopback preview")
            check(origin)
        finally:
            service.terminate()


def verify_planner(origin):
    # Cover every civil minute so the test also works across Hong Kong midnight.
    with HTTP.open(origin + "/planner", timeout=5) as response:
        if "Local preview" not in response.read().decode():
            raise RuntimeError("Only disposable planners can be tested")
    save_plan(origin, action="template", revision=0, template="Daily", step="Breakfast", minutes=1440)
    save_plan(origin, action="rule", revision=1, index=-1, template="Daily",
              time="00:00", day=[1, 2, 4, 8, 16, 32, 64])
    port = str(urllib.parse.urlparse(origin).port)
    forward = "tcp:" + port
    tablet("reverse", "--no-rebind", forward, forward)
    try:
        launch(port)
        expect_display("Breakfast, ")
        tablet("reverse", "--remove", forward)
        launch(port)
        expect_display("Breakfast, ")
        print("Weekly breakfast survived a disconnected app restart")
    finally:
        tablet("reverse", "--remove", forward, check=False)


def save_plan(origin, **fields):
    body = urllib.parse.urlencode(fields, doseq=True).encode()
    request = urllib.request.Request(origin + "/planner", body, headers={"Origin": origin})
    with HTTP.open(request, timeout=5) as response:
        if "Daily" not in response.read().decode():
            raise RuntimeError("Planner save failed")


def verify_sync(origin):
    port = str(urllib.parse.urlparse(origin).port)
    forward = "tcp:" + port
    tablet("reverse", "--no-rebind", forward, forward)
    try:
        submit(origin, "Get dressed", "start", 0)
        launch(port)
        expect_display("Get dressed, 15, minutes left")
        tablet("reverse", "--remove", forward)
        submit(origin, "Breakfast", "queue", 1)
        expect_display("Get dressed, 15, minutes left", exclude="Next Breakfast")
        tablet("reverse", "--no-rebind", forward, forward)
        expect_display("Get dressed, 15, minutes left, Next Breakfast")
        print("Read-only display recovered the queued breakfast after reconnect")
    finally:
        tablet("reverse", "--remove", forward, check=False)
        tablet("shell", "am", "start", "-S", "-W", "-n", "clock.probe/.ReferenceActivity", check=False)


def launch(port):
    output = tablet("shell", "am", "start", "-W", "-S", "-n", "clock.probe/.MirrorActivity",
                    "--ei", "port", port)
    if "Status: ok" not in output:
        raise RuntimeError(output)


def submit(origin, name, choice, revision):
    with HTTP.open(origin + "/", timeout=5) as response:
        page = response.read().decode()
    if "Local preview" not in page:
        raise RuntimeError("Only disposable previews can be tested")
    identity = re.search(r'name="id" value="([A-Z2-7]+)"', page).group(1)
    fields = dict(id=identity, name=name, minutes=15, revision=revision, choice=choice)
    request = urllib.request.Request(origin + "/", urllib.parse.urlencode(fields).encode(),
                                     headers={"Origin": origin})
    with HTTP.open(request, timeout=5) as response:
        if name not in response.read().decode():
            raise RuntimeError("Parent command failed")


def expect_display(expected, exclude=None):
    path = "/data/local/tmp/routine-mirror.xml"
    for _ in range(8):
        tablet("shell", "rm", "-f", path)
        tablet("shell", "uiautomator", "dump", path, check=False)
        xml = tablet("exec-out", "cat", path, check=False)
        if xml.startswith("<?xml"):
            for node in ElementTree.fromstring(xml).iter("node"):
                label = node.get("content-desc", "")
                if expected in label and (not exclude or exclude not in label):
                    return
        time.sleep(1)
    raise AssertionError("Clock did not show " + expected)


def tablet(*args, check=True):
    return subprocess.run([ADB, "-s", SERIAL, *args], check=check, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, timeout=40, text=True).stdout


if __name__ == "__main__":
    main()
