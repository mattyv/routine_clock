"""Check publication policy without building or publishing an APK."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


class ReleaseTest(unittest.TestCase):
    def run_release(self, visibility):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "tools").mkdir()
            shutil.copy(Path(__file__).with_name("release-tablets.sh"), root / "tools")
            self.fixture(root / "git", 'if [ "$1" = rev-parse ]; then echo reviewed; fi')
            self.fixture(root / "gh", '''case "$*" in
  "repo view mattyv/routine_clock "*) echo "$VISIBILITY" ;;
  "api repos/mattyv/routine_clock/commits/main "*) echo reviewed ;;
  *) exit 1 ;;
esac''')
            self.fixture(root / "check.sh", "echo checked; exit 42")
            environment = dict(os.environ, VISIBILITY=visibility, PATH=f"{root}:/bin:/usr/bin")
            return subprocess.run(["bash", "tools/release-tablets.sh", "Test"], cwd=root,
                                  env=environment, capture_output=True, text=True)

    def fixture(self, path, command):
        path.write_text("#!/bin/sh\n" + command + "\n")
        path.chmod(0o700)

    def test_public_repository_reaches_build_checks(self):
        self.assertEqual(42, self.run_release("PUBLIC").returncode)

    def test_unexpected_visibility_stops_before_build(self):
        for value in ("PRIVATE", "", "INTERNAL"):
            self.assertEqual(1, self.run_release(value).returncode)
