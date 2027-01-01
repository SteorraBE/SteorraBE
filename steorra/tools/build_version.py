from pathlib import Path
import re
from xml.etree import ElementTree


def packaged_version(server: Path) -> str:
    source = ElementTree.parse(server / "pom.xml").findtext("{*}version").strip()
    marker = server / "target" / "steorra-version.txt"
    prefix, _, number = source.rpartition(".")
    if not prefix.endswith("-dev") or not marker.is_file():
        return source
    version = marker.read_text(encoding="utf-8").strip()
    if not re.fullmatch(re.escape(prefix + ".") + "[1-9][0-9]*", version) or int(version.split(".")[-1]) < int(number):
        raise ValueError(f"Built version does not match {source}. Run Maven package again.")
    return version
