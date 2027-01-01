"""Run from a JDK 21 shell with the server and API 2.0 MultiWorld JARs as arguments."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile
import shutil

parser = argparse.ArgumentParser()
parser.add_argument("server", type=Path)
parser.add_argument("plugin", type=Path)
parser.add_argument("--port", type=int, default=38194)
parser.add_argument("--soak",action="store_true")
parser.add_argument("--out",type=Path,required=True)
args = parser.parse_args()
args.out=args.out.resolve()
args.out.mkdir(parents=True,exist_ok=False)
if not 1024 <= args.port <= 65535:
    parser.error("Choose an unused nonprivileged UDP port")
source = Path(__file__).with_name("WorldBaseline.java").resolve()
with tempfile.TemporaryDirectory(prefix="steorra-load-") as directory:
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
    for setting, value in [("nether","false"), ("autosave-interval-seconds",10), ("natural-regeneration","false"), ("raknet-port",args.port),("whitelist-enabled","true"),("generator","flat"),
                           ("seed",0),("persistent","true"),("view-distance",2),("chunk-unload-delay-seconds",5),("passive-mob-spawning","false"),("hostile-mob-spawning","false"),("name","world")]:
        config, n = re.subn(rf"(?m)^([ ]*{setting}:).*$",rf"\g<1> {value}",config)
        if n != 1:
            raise ValueError("Check configuration for "+setting)
    config, n = re.subn(r"(?m)^nethernet:\r?\n(?:  #.*\r?\n)*  enabled: .*","nethernet:\n  enabled: false",config)
    if not n:
        raise ValueError("Could not disable NetherNet")
    config=config.replace("additional-worlds: []","additional-worlds:\n    - name: arena\n      seed: 42\n      generator: flat")
    (work/"steorra.yml").write_text(config,encoding="utf8")
    subprocess.run(["javac","-proc:none","-cp",str(jar),"-d",".",str(source),str(source.with_name("WorldLoad.java"))],cwd=work,check=True)
    cmd=["java","-Xms256m","-Xmx1024m","-XX:+UseG1GC","-cp","."+os.pathsep+str(jar),
         "com.jaiden.steorra.core.network.bedrock.WorldLoad",*(["48","150"] if args.soak else ["1","30"])]
    if not args.soak:
        subprocess.run(["jfr","configure","--input","default.jfc","jdk.FileWrite#threshold=0ms","jdk.FileRead#threshold=0ms","--output","disk.jfc"],cwd=work,check=True)
        cmd.insert(1,"-XX:StartFlightRecording=settings=disk.jfc,filename=run.jfr,dumponexit=true")
    with (args.out/"server.log").open("wb") as log:
        result=subprocess.run(cmd,cwd=work,stdin=subprocess.DEVNULL,stdout=log,stderr=subprocess.STDOUT,
                              timeout=7500 if args.soak else 120)
    if (work/"run.jfr").exists():
        shutil.copyfile(work/"run.jfr",args.out/"run.jfr")
    if (work/"timings.txt").exists():
        shutil.copyfile(work/"timings.txt",args.out/"timings.txt")
    if result.returncode:
        raise SystemExit("Load run failed. See server.log")
    (args.out/"complete").touch()
