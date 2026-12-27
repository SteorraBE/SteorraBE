"""Prepare a release in a disposable checkout. Never commits, tags or publishes."""
import argparse
import os
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
SERVER = ROOT / "steorra"
POM = SERVER / "pom.xml"
LAUNCHER = SERVER / "start.bat"
STAGES = ["alpha", "beta", "rc", "stable"]


def parse(text):
    number = r"(0|[1-9]\d*)"
    match = re.fullmatch(rf"{number}\.{number}\.{number}(?:-(alpha|beta|rc)\.([1-9]\d*))?", text, re.ASCII)
    if not match:
        raise ValueError(f"Invalid version {text!r}")
    major, minor, patch, stage, index = match.groups()
    return int(major), int(minor), int(patch), STAGES.index(stage or "stable"), int(index or 0)


def choose(current, requested):
    if current == "0.1.19" and requested in ("", "1.2.0"):
        return "1.2.0"
    old = parse(current)
    major, minor, patch = old[:3]
    if not requested:
        if old[3] != 3:
            raise ValueError("Prerelease in progress. Choose an explicit version.")
        requested = f"{major}.{minor}.{patch + 1}"
    new = parse(requested)
    allowed = {(major, minor, patch+1), (major, minor+1, 0)} if old[3] == 3 else {old[:3]}
    if new <= old or new[:3] not in allowed:
        raise ValueError(f"Invalid release transition {current} -> {requested}")
    return requested


def project_version():
    return ElementTree.parse(POM).findtext("{*}version").strip()


def prepare(current, version):
    paths = [POM, ROOT / "plugin-starter/pom.xml", ROOT / "docs/plugins.md", LAUNCHER]
    edits = {}
    for path in paths:
        text = path.read_bytes()
        if path == LAUNCHER:
            old = f"SteorraLauncher.java {current} %*".encode()
            if text.count(old) != 1:
                raise ValueError("Launcher version mismatch")
            edits[path] = text.replace(old, f"SteorraLauncher.java {version} %*".encode())
        else:
            pattern = rb"(<artifactId>steorra</artifactId>\s*<version>)" + re.escape(current.encode()) + rb"</version>"
            edits[path], count = re.subn(pattern, lambda m: m[1]+version.encode()+b"</version>", text)
            if count != 1:
                raise ValueError(f"Expected one Steorra {current} reference in {path}")
    for path, text in edits.items():
        path.write_bytes(text)


def package(version):
    name = f"steorra-{version}"
    if project_version() != version or f"SteorraLauncher.java {version} %*" not in LAUNCHER.read_text():
        raise ValueError("Launcher and Maven versions must agree")
    target = SERVER / "target"
    output = SERVER / "release"
    output.mkdir(exist_ok=True)
    jar = target / f"{name}.jar"
    with ZipFile(jar) as archive:
        for entry in ("com/jaiden/steorra/core/Server.class", "io/netty/util/concurrent/DefaultPromise.class"):
            archive.getinfo(entry)
        if f"Implementation-Version: {version}\n" not in archive.read("META-INF/MANIFEST.MF").decode().replace("\r\n","\n"):
            raise ValueError("Server manifest version mismatch")
    for suffix in ("", "-plugin-api", "-sources", "-javadoc"):
        file = target / f"{name}{suffix}.jar"
        if file.exists() or suffix in ("", "-plugin-api"):
            (output / file.name).write_bytes(file.read_bytes())
    with ZipFile(output / f"{name}-windows.zip", "w", ZIP_DEFLATED) as bundle:
        for file in (jar, LAUNCHER, SERVER / "SteorraLauncher.java", ROOT / "LICENSE"):
            bundle.write(file, file.name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--version", default="")
    parser.add_argument("--prepare", action="store_true")
    parser.add_argument("--push", action="store_true", help="Build only on ordinary pushes during a prerelease")
    parser.add_argument("--package", action="store_true")
    args = parser.parse_args()
    if args.package:
        package(args.version)
    else:
        current = project_version()
        preview = args.push and not args.version and parse(current)[3] != 3
        version = current if preview else choose(current, args.version)
        tag = "v"+version
        if not preview and subprocess.check_output(["git", "tag", "--list", tag], cwd=ROOT).strip():
            raise ValueError(f"{tag} already exists")
        print(f"{current} -> {tag}")
        if args.prepare and not preview:
            prepare(current, version)
        if os.getenv("GITHUB_OUTPUT"):
            with open(os.environ["GITHUB_OUTPUT"], "a") as out:
                print("preview="+str(preview).lower(), file=out)
                print("version="+version, file=out)
                print("prerelease="+str("-" in version).lower(), file=out)
