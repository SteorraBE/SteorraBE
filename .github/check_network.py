"""Check both distributed artifacts after the default Maven package build."""
import subprocess
from pathlib import Path
from zipfile import ZipFile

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
    for entry in files:
        if "cloudburstmc/" in entry or "libdatachannel" in entry or entry.endswith("/LoginFixture.class"):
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
