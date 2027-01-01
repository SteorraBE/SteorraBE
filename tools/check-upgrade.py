"""Rehearse an upgrade from a stopped backup with a synthetic player. No source writes."""
from pathlib import Path
import argparse
import shutil
import socket
import subprocess
import tempfile

parser = argparse.ArgumentParser()
parser.add_argument("backup", type=Path)
parser.add_argument("world")
parser.add_argument("candidate", type=Path)
args = parser.parse_args()
source = args.backup.resolve(strict=True)
old = (source / "Steorra.jar").resolve(strict=True)
candidate = args.candidate.resolve(strict=True)
world = (source / "worlds" / args.world).resolve(strict=True)
if world.parent != source / "worlds":
    raise SystemExit("Expected a single world name")
generator, surface, *seed = (world / "terrain-profile.txt").read_text().splitlines()[1:]
if generator not in ("flat", "overworld") or not args.world.replace("_", "").isalnum():
    raise SystemExit("Expected a managed flat or Overworld backup")
tool = Path(__file__).with_name("UpgradeCheck.java").resolve()


def boot(work, jar, mode):
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as udp:
        udp.bind(("", 0))
        port = udp.getsockname()[1]
    (work / "steorra.yml").write_text(f"""raknet-port: {port}
nethernet:
  enabled: false
network:
  whitelist-enabled: true
  whitelist: [UpgradeTester]
world:
  name: {args.world}
  generator: {generator}
  seed: {int(seed[0]) if seed else 0}
  surface-y: {int(surface)}
  persistent: true
  passive-mob-spawning: false
  hostile-mob-spawning: false
""")
    command = ["java", "-Xmx640m", "-cp", str(jar), str(tool), mode]
    result = subprocess.run(command, cwd=work, capture_output=True, timeout=90,
                            encoding="utf-8", errors="replace")
    matches = [line for line in result.stdout.splitlines() if line.startswith("Verified upgrade ")]
    if result.returncode or len(matches) != 1 or "Steorra Server stopped." not in result.stdout:
        raise SystemExit(result.stdout[-800:] + result.stderr[-1300:])
    return matches[0]


with tempfile.TemporaryDirectory() as tmp:
    base = Path(tmp)
    original = base / "original"
    shutil.copytree(world, original / "worlds" / args.world)
    (original / ".isolated-upgrade").touch()
    expected = boot(original, old, "write")
    upgraded = base / "candidate"
    shutil.copytree(original, upgraded)
    for phase in ("upgrade", "restart-1", "restart-2", "rollback"):
        rollback = phase == "rollback"
        if rollback:
            upgraded = base / "restored"
            shutil.copytree(original, upgraded)
        if boot(upgraded, old if rollback else candidate, "check") != expected:
            raise SystemExit(f"World ID or position changed during {phase}")
        print(phase, "passed", flush=True)
