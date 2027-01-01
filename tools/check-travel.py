"""Run from a JDK 21 shell with the server JAR as arguments."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile
import uuid

parser = argparse.ArgumentParser()
parser.add_argument("server", type=Path)
parser.add_argument("--port", type=int, default=38194)
args = parser.parse_args()
if not 1024 <= args.port <= 65535:
    parser.error("Choose an unused nonprivileged UDP port")
source = Path(__file__).with_name("WorldBaseline.java").resolve()
with tempfile.TemporaryDirectory(prefix="steorra-travel-") as directory:
    work = Path(directory)
    (work/".isolated-benchmark").touch()
    (work/"plugins").mkdir()
    jar = work/"server.jar"
    for path, dest in [(args.server,jar)]:
        data = path.read_bytes()
        dest.write_bytes(data)
        print(path.name, hashlib.sha256(data).hexdigest(), flush=True)
    with zipfile.ZipFile(jar) as bundle:
        config = bundle.read("steorra.yml").decode()
    for setting, value in [("nether","true"), ("autosave-interval-seconds",10), ("natural-regeneration","false"), ("raknet-port",args.port),("whitelist-enabled","true"),("generator","flat"),
                           ("seed",0),("persistent","true"),("view-distance",4),("name","world")]:
        config, n = re.subn(rf"(?m)^([ ]*{setting}:).*$",rf"\g<1> {value}",config)
        if n != 1:
            raise ValueError("Check configuration for "+setting)
    config, n = re.subn(r"(?m)^nethernet:\r?\n(?:  #.*\r?\n)*  enabled: .*","nethernet:\n  enabled: false",config)
    if not n:
        raise ValueError("Could not disable NetherNet")
    (work/"steorra.yml").write_text(config,encoding="utf8")
    subprocess.run(["javac","-proc:none","-cp",str(jar),"-d",".",str(source),str(source.with_name("TravelCheck.java"))],cwd=work,check=True)
    entry = "com.jaiden.steorra.core.network.bedrock.TravelCheck$TravelExtension"
    with zipfile.ZipFile(work/"plugins/Travel.jar", "w") as extension:
        extension.writestr("steorra.yml", f"id: Travel\nentry: {entry}\nversion: '1'\napi-version: '2.0'\n")
        path = entry.replace(".", "/") + ".class"
        extension.write(work/path, path)
    def run(folder, mode):
        result = subprocess.run(["java","-Xmx1g","-cp",str(work)+os.pathsep+str(jar),
            "com.jaiden.steorra.core.network.bedrock.TravelCheck",mode],cwd=folder,stdin=subprocess.DEVNULL,
            stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=75,text=True,errors="replace")
        if result.returncode or "PASSED "+mode not in result.stdout:
            print(result.stdout[-3600:])
            raise RuntimeError(mode)
        print("PASSED",mode,flush=True)

    run(work,"write")
    run(work,"restart")
    restored = work/"restored"
    with zipfile.ZipFile(next((work/"backups").glob("*.zip"))) as backup:
        assert backup.testzip() is None
        backup.extractall(restored)
    for name in (".isolated-benchmark","expected.txt"):
        (restored/name).write_bytes((work/name).read_bytes())
    player = next((restored/"playerdata").glob("*.dat"))
    pending = player.with_name(player.name+"."+str(uuid.uuid4())+".tmp")
    player.rename(pending)
    player.with_name(player.name+"."+str(uuid.uuid4())+".tmp").write_bytes(pending.read_bytes()[:24])
    (restored/".steorra-running").touch()
    run(restored,"restore")
    assert player.exists() and not pending.exists()
