"""Check both distributed artifacts after the default Maven package build."""
import argparse
import tempfile
import subprocess
from pathlib import Path
from zipfile import ZipFile

parser = argparse.ArgumentParser()
parser.add_argument("--nethernet", action="store_true")
optional = parser.parse_args().nethernet
target = Path(__file__).resolve().parents[1] / "steorra/target"
version = (target / "steorra-version.txt").read_text().strip()
required = {
    "com/jaiden/steorra/extension/Extension.class",
    "com/jaiden/steorra/api/nbt/NbtIo.class",
    "com/jaiden/steorra/api/world/BlockPosition.class",
    "com/jaiden/steorra/core/network/NetworkHost.class",
    "com/jaiden/steorra/core/network/bedrock/ProtocolSession.class",
    "com/jaiden/steorra/core/network/bedrock/BedrockSession.class",
}
path = target / f"steorra-{version}.jar"
with ZipFile(path) as jar:
    files = set(jar.namelist())
    if missing := required - files:
        raise SystemExit(f"{path.name} is missing {sorted(missing)}")
    provider = "com/jaiden/steorra/core/network/nethernet/CloudburstProvider.class"
    for marker in (provider, "org/cloudburstmc/", "libdatachannel"):
        if any(marker in entry for entry in files) != optional:
            raise SystemExit(f"{path.name} has incorrect provider packaging for {marker}")
    for entry in files:
        if entry.endswith("/LoginFixture.class"):
            raise SystemExit(f"{path.name} unexpectedly contains {entry}")
    print(f"Verified {path.name}")

api, = (target.parents[1] / "steorra-extension-api/target").glob("steorra-extension-api-*.jar")
with ZipFile(api) as jar:
    jar.getinfo("com/jaiden/steorra/extension/Extension.class")
    for entry in jar.namelist():
        if entry.endswith(".class") and not entry.startswith("com/jaiden/steorra/extension/"):
            raise SystemExit(f"Implementation leaked into extension API: {entry}")
    print(f"Verified {api.name}")

modules = subprocess.check_output(["jdeps", "--print-module-deps", str(api)], text=True).strip()
if modules != "java.base":
    raise SystemExit(f"Unexpected public API dependencies: {modules}")

sources = sorted((target.parents[1] / "extension-starter/src/main/java").rglob("*.java"))
with tempfile.TemporaryDirectory() as classes:
    subprocess.run(["javac", "--release", "21", "-proc:none", "-cp", str(api), "-d", classes,
                    *map(str, sources)], check=True)
print("Verified starter against the standalone API")
