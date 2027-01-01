import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
import release


class ReleaseTest(unittest.TestCase):
    tags = ["v1.2.1", "v1.1.20", "v1.2.0", "v1.3.0-beta.9", "v1.2.2-beta.1", "unrelated"]

    def test_channels_and_previous_stable(self):
        for target, kind, expected in [
            ("1.2.2", "development", "1.2.2-dev.184"),
            ("1.2.2", "beta", "1.2.2-beta.2"),
            ("1.3.0", "beta", "1.3.0-beta.10"),
            ("1.2.2", "patch", "1.2.2"),
            ("1.3.0", "minor", "1.3.0"),
            ("2.0.0", "major", "2.0.0"),
        ]:
            with self.subTest(kind=kind, target=target):
                self.assertEqual(release.plan(target, kind, 184, self.tags), (expected, "v1.2.1"))

    def test_stale_mismatched_or_reused_versions(self):
        for target, kind in [("1.2.1", "patch"), ("1.2.2", "major"), ("1.2.3", "patch"), ("1.3.0", "patch")]:
            with self.assertRaises(ValueError):
                release.plan(target, kind, 1, self.tags)
        with self.assertRaises(ValueError):
            release.plan("1.2.2", "development", 0, self.tags)
        with self.assertRaises(ValueError):
            release.plan("1.2.2", "development", 1, self.tags + ["v1.2.2-dev.1"])
        with self.assertRaises(ValueError):
            release.plan("1.2.2", "patch", 1, [])

    def test_stable_advances_only_the_development_line(self):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            paths = {name: root / getattr(release, name).relative_to(release.ROOT)
                     for name in ("POM", "STARTER", "JAVA", "CONFIG")}
            files = [release.ROOT / "steorra-extension-api/pom.xml", release.POM, release.STARTER, release.JAVA / "core/extension/ExtensionApi.java",
                     release.ROOT / "extension-starter/src/main/resources/steorra.yml"]
            for path in files:
                copy = root / path.relative_to(release.ROOT)
                copy.parent.mkdir(parents=True, exist_ok=True)
                copy.write_bytes(path.read_bytes())
            with patch.multiple(release, ROOT=root, **paths), patch("sys.argv", ["release.py", "--advance"]):
                paths["CONFIG"].write_text("server.version=1.2.2\napi.version=1.2\n")
                release.sync("1.2.2-beta.1", "1.2")
                with self.assertRaises(ValueError):
                    release.main()
                release.sync("1.2.2", "1.2")
                release.main()
                self.assertEqual(release.config(), ("1.2.3", "1.2"))
                self.assertEqual(release.project_version(), "1.2.3-dev.1")
                self.assertIn("<steorra.version>1.2.3-dev.1</steorra.version>", paths["STARTER"].read_text())
                self.assertIn("<steorra.version>1.2.2</steorra.version>", paths["STARTER"].read_text())
                release.sync("1.2.3-dev.12", "1.2")
                with patch("sys.argv", ["release.py", "--sync"]):
                    release.main()
                self.assertEqual(release.project_version(), "1.2.3-dev.12")


if __name__ == "__main__":
    unittest.main()
