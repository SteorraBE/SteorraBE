"""Plan and package Steorra builds. Publishing is restricted to the manual workflow."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from xml.etree import ElementTree
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
SERVER = ROOT / "steorra"
POM = SERVER / "pom.xml"
STARTER = ROOT / "extension-starter/pom.xml"
CONFIG = ROOT / "version.properties"
JAVA = SERVER / "src/main/java/com/jaiden/steorra"
NETWORK_PIN = ROOT / ".github/network.sha"
NUMBER = r"(?:0|[1-9][0-9]*)"
BASE = rf"{NUMBER}\.{NUMBER}\.{NUMBER}"


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def config():
    values = dict(line.strip().split("=", 1) for line in CONFIG.read_text().splitlines() if line.strip())
    target, api = values["server.version"], values["api.version"]
    if not re.fullmatch(BASE, target) or not re.fullmatch(rf"{NUMBER}\.{NUMBER}", api):
        raise ValueError("Invalid version.properties")
    return target, api


def bump(previous, kind):
    major, minor, patch = map(int, previous.split("."))
    return {"major": f"{major+1}.0.0", "minor": f"{major}.{minor+1}.0",
            "patch": f"{major}.{minor}.{patch+1}"}[kind]


def plan(target, kind, number, tags):
    stable = [t[1:] for t in tags if re.fullmatch("v" + BASE, t)]
    if not stable:
        raise ValueError("Fetch the stable release tags before planning a build")
    previous = max(stable, key=lambda s: tuple(map(int, s.split("."))))
    choices = {key: bump(previous, key) for key in ("patch", "minor", "major")}
    if target not in choices.values():
        raise ValueError(f"Development target {target} must follow v{previous}")
    if kind == "development":
        if number < 1:
            raise ValueError("A positive build number is required")
        version = f"{target}-dev.{number}"
    elif kind == "beta":
        prefix = f"v{target}-beta."
        last = max((int(t[len(prefix):]) for t in tags if t.startswith(prefix)
                    and t[len(prefix):].isdigit()), default=0)
        version = f"{target}-beta.{last+1}"
    else:
        version = choices[kind]
        if version != target:
            raise ValueError(f"{kind} would publish {version}, but the configured target is {target}. "
                             "Change server.version and run --sync first.")
    if "v" + version in tags:
        raise ValueError(f"Tag v{version} already exists")
    return version, "v" + previous


def project_version():
    return ElementTree.parse(POM).findtext("{*}version").strip()


def replace(path, pattern, value):
    original = path.read_text(encoding="utf-8")
    updated, count = re.subn(pattern, lambda m: m[1] + value + m[2], original)
    if count != 1:
        raise ValueError(f"Expected one version reference in {path}")
    if original != updated:
        path.write_text(updated, encoding="utf-8")


ARTIFACT = r"(<artifactId>steorra</artifactId>\s*<version>)[^<]+(</version>)"


def sync(version, api, metadata=None):
    default = {"channel": "development", "build": "local", "commit": "local", "network": "local"}
    for key, value in default.items():
        prop = "steorra." + key
        replace(POM, f"(<{re.escape(prop)}>)[^<]+(</{re.escape(prop)}>)",
                str(metadata[key]) if metadata else value)
    replace(POM, ARTIFACT, version)
    replace(STARTER, r"(?s)(<id>workspace</id>.*?<steorra[.]version>)[^<]+(</steorra[.]version>)", version)
    if re.fullmatch(BASE, version):
        replace(STARTER, r"(?m)(^        <steorra[.]version>)[^<]+(</steorra[.]version>)", version)
    contracts = ROOT / "steorra-extension-api/pom.xml"
    replace(contracts, ARTIFACT.replace(">steorra<", ">steorra-extension-api<"), version)
    replace(contracts, r"(<Steorra-Extension-API>)[^<]+(</Steorra-Extension-API>)", api)
    replace(JAVA / "core/extension/ExtensionApi.java", r'(String VERSION = ")[^"]+(")', api)
    replace(ROOT / "extension-starter/src/main/resources/steorra.yml", r"(api-version: ')[^']+(')", api)


def package(version):
    sys.path.insert(0, str(SERVER / "tools"))
    from build_version import packaged_version
    built = packaged_version(SERVER)
    if version == project_version() and "-dev." in version:
        version = built
    if not re.fullmatch(BASE + rf"(?:-(?:beta|dev)\.{NUMBER})?", version) or built != version:
        raise ValueError("Build version does not match Maven")
    name = f"steorra-{version}"
    target = SERVER / "target"
    output = SERVER / "release"
    output.mkdir(exist_ok=True)
    jar = target / f"{name}.jar"
    with ZipFile(jar) as archive:
        for entry in ("com/jaiden/steorra/core/Server.class", "io/netty/util/concurrent/DefaultPromise.class"):
            archive.getinfo(entry)
        manifest = archive.read("META-INF/MANIFEST.MF").decode().replace("\r\n", "\n").replace("\n ", "")
        attrs = dict(line.split(": ", 1) for line in manifest.splitlines() if ": " in line)
        if attrs["Implementation-Version"] != version:
            raise ValueError("Server manifest version mismatch")
    api = config()[1]
    contracts = ROOT / f"steorra-extension-api/target/steorra-extension-api-{project_version()}.jar"
    with ZipFile(contracts) as archive:
        if f"Steorra-Extension-API: {api}\n" not in archive.read("META-INF/MANIFEST.MF").decode().replace("\r\n", "\n"):
            raise ValueError("Plugin API version mismatch")
    (output / f"steorra-extension-api-{version}.jar").write_bytes(contracts.read_bytes())
    for suffix in ("", "-sources", "-javadoc"):
        file = target / f"{name}{suffix}.jar"
        if file.exists():
            (output / file.name).write_bytes(file.read_bytes())
    with ZipFile(output / f"{name}-windows.zip", "w", ZIP_DEFLATED) as bundle:
        bundle.write(jar, "Steorra.jar")
        for file in (SERVER / "start.bat", SERVER / "SteorraLauncher.java", ROOT / "LICENSE"):
            bundle.write(file, file.name)
    protocol = subprocess.check_output(
        ["javap", "-constants", "-classpath", str(jar),
         "com.jaiden.steorra.core.network.bedrock.BedrockProtocol"], text=True)
    info = {key.lower(): attrs["Steorra-" + key] for key in ("Build", "Commit", "Network", "Channel")}
    info.update(version=version, api=api, minecraft=re.search(r'MINECRAFT_VERSION = "([^"]+)"', protocol)[1],
                protocol=int(re.search(r"PROTOCOL_VERSION = (\d+)", protocol)[1]))
    expected = "development" if "-dev." in version else "beta" if "-beta." in version else "stable"
    if info["channel"] != expected:
        raise ValueError("Manifest channel mismatch")
    (output / "build.json").write_text(json.dumps(info, indent=2) + "\n")


def checksums():
    output = SERVER / "release"
    files = sorted(p for p in output.iterdir() if p.is_file() and p.name != "SHA256SUMS")
    lines = []
    for file in files:
        with file.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        lines.append(f"{digest}  {file.name}\n")
    (output / "SHA256SUMS").write_text("".join(lines), encoding="ascii", newline="\n")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--kind", choices=["development", "beta", "patch", "minor", "major"], default="development")
    parser.add_argument("--number", type=int, default=int(os.getenv("GITHUB_RUN_NUMBER", "1")))
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--sync", action="store_true")
    mode.add_argument("--prepare", action="store_true")
    mode.add_argument("--advance", action="store_true")
    mode.add_argument("--package", metavar="VERSION")
    mode.add_argument("--checksums", action="store_true")
    args = parser.parse_args()
    target, api = config()
    if args.sync:
        current = project_version()
        if not re.fullmatch(re.escape(target) + r"-dev[.][1-9][0-9]*", current):
            current = target + "-dev.1"
        return sync(current, api)
    if args.package:
        return package(args.package)
    if args.checksums:
        return checksums()
    if args.advance:
        if project_version() != target:
            raise ValueError("Only advance after preparing a stable release")
        next_target = bump(target, "patch")
        replace(CONFIG, r"(?m)^(server\.version=)[^\n]+($)", next_target)
        return sync(next_target + "-dev.1", api)
    version, previous = plan(target, args.kind, args.number, git("tag", "--list", "v*").splitlines())
    channel = args.kind if args.kind in ("development", "beta") else "stable"
    revision = NETWORK_PIN.read_text().strip()
    if not re.fullmatch("[0-9a-f]{40}", revision):
        raise ValueError("Invalid Network revision")
    values = dict(version=version, previous=previous, channel=channel, build=args.number,
                  commit=git("rev-parse", "--short=12", "HEAD"),
                  network=revision)
    print(json.dumps(values))
    if args.prepare:
        sync(version, api, values)
        if os.getenv("GITHUB_OUTPUT"):
            with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
                for key, value in values.items():
                    print(f"{key}={value}", file=out)


if __name__ == "__main__":
    main()
