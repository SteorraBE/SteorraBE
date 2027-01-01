"""Run from a JDK 21 shell with the server and API 2.0 MultiWorld JARs as arguments."""
import argparse
import hashlib
import math
import os
from pathlib import Path
import re
import statistics
import subprocess
import tempfile
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument("server", type=Path)
parser.add_argument("plugin", type=Path)
parser.add_argument("--port", type=int, default=38194)
args = parser.parse_args()
if not 1024 <= args.port <= 65535:
    parser.error("Choose an unused nonprivileged UDP port")
source = Path(__file__).with_name("WorldBaseline.java").resolve()
with tempfile.TemporaryDirectory(prefix="steorra-baseline-") as directory:
    work = Path(directory)
    (work/".isolated-benchmark").touch()
    (work/"plugins").mkdir()
    jar = work/"server.jar"
    for path, dest in [(args.server,jar),(args.plugin,work/"plugins/MultiWorld.jar")]:
        data = path.read_bytes()
        dest.write_bytes(data)
        print(path.name, hashlib.sha256(data).hexdigest(), flush=True)
    with zipfile.ZipFile(jar) as bundle:
        config = bundle.read("steorra.yml").decode()
    for setting, value in [("raknet-port",args.port),("whitelist-enabled","true"),("generator","flat"),
                           ("seed",0),("persistent","true"),("view-distance",4),("name","world")]:
        config, n = re.subn(rf"(?m)^([ ]*{setting}:).*$",rf"\g<1> {value}",config)
        if n != 1:
            raise ValueError("Check configuration for "+setting)
    config, n = re.subn(r"(?m)^nethernet:\r?\n(?:  #.*\r?\n)*  enabled: .*","nethernet:\n  enabled: false",config)
    if not n:
        raise ValueError("Could not disable NetherNet")
    (work/"steorra.yml").write_text(config,encoding="utf8")
    subprocess.run(["javac","-proc:none","-cp",str(jar),"-d",".",str(source)],cwd=work,check=True)
    cmd = ["java","-Xms256m","-Xmx1g","-cp","."+os.pathsep+str(jar),
           "com.jaiden.steorra.core.network.bedrock.WorldBaseline"]
    result = subprocess.run(cmd,cwd=work,stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT,timeout=150,text=True,errors="replace")
    if result.returncode or "Exception" in result.stdout:
        print(result.stdout)
        raise SystemExit("Benchmark failed")
    timings = {}
    for line in result.stdout.splitlines():
        if line.startswith("SAMPLE,"):
            _, index, label, ns = line.split(",")
            if int(index) >= 5:
                timings.setdefault(label,[]).append(int(ns)/1e6)
    if {k:len(v) for k,v in timings.items()} != {"create":40,"save":40,"travel-first":40,"travel-repeat":40,"travel-return":80}:
        raise ValueError("Incomplete measurements")
    print("operation,count,median_ms,p95_ms,max_ms")
    for name, values in timings.items():
        p95 = sorted(values)[math.ceil(len(values)*0.95)-1]
        print(f"{name},{len(values)},{statistics.median(values):.3f},{p95:.3f},{max(values):.3f}")
