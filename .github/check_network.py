"""Check both distributed artifacts after the default Maven package build."""
from pathlib import Path
from zipfile import ZipFile

target = Path(__file__).resolve().parents[1] / "steorra/target"
version = (target / "steorra-version.txt").read_text().strip()
required = {
    "com/jaiden/steorra/api/nbt/NbtIo.class",
    "com/jaiden/steorra/api/world/BlockPosition.class",
    "com/jaiden/steorra/core/network/NetworkHost.class",
    "com/jaiden/steorra/core/network/bedrock/ProtocolSession.class",
    "com/jaiden/steorra/core/network/bedrock/BedrockSession.class",
}
for suffix in ("", "-plugin-api"):
    path = target / f"steorra-{version}{suffix}.jar"
    with ZipFile(path) as jar:
        files = set(jar.namelist())
        if missing := required - files:
            raise SystemExit(f"{path.name} is missing {sorted(missing)}")
        for entry in files:
            if "cloudburstmc/" in entry or "libdatachannel" in entry or entry.endswith("/LoginFixture.class"):
                raise SystemExit(f"{path.name} unexpectedly contains {entry}")
        print(f"Verified {path.name}")
