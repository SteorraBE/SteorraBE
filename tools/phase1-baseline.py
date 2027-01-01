"""Run after Maven tests, in the checkout that produced the matching server."""
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import sys

target = Path(__file__).resolve().parents[1] / "steorra/target"
profile = sys.argv[1]
if profile not in ("default", "nethernet"):
    raise SystemExit("Expected default or nethernet")
class_name = "com.jaiden.steorra.core.network.bedrock.ServerSessionTest"
xml = ET.parse(target / f"surefire-reports/TEST-{class_name}.xml")
cp = xml.find(".//property[@name='java.class.path']").get("value")
if ("steorra-nethernet" in cp) != (profile == "nethernet"):
    raise SystemExit("Rebuild with the matching Maven profile")
for run in range(1, 4):
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        args = work / "cp.args"
        args.write_text('-cp "' + cp.replace(chr(92), '/') + '"', encoding="utf-8")
        command = ["java", "-Xms256m", "-Xmx1g", "-XX:+UseG1GC",
                   "-Dsteorra.nethernet=" + str(profile == "nethernet").lower(),
                   "@" + str(args), class_name, "baseline"]
        result = subprocess.run(command, cwd=work, capture_output=True, timeout=180,
                                encoding="utf-8", errors="replace")
        if result.returncode or "Session checks complete" not in result.stdout:
            raise SystemExit(result.stdout[-700:] + result.stderr[-1800:])
        if profile == "nethernet" and "active  /  TCP" not in result.stdout:
            raise SystemExit("NetherNet not active")
        print(profile, run)
        for line in result.stdout.splitlines():
            if line.startswith(("Tier ", "Load ", "Last ", "Route ")):
                print(line, flush=True)
