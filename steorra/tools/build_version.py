from pathlib import Path
import re
from xml.etree import ElementTree


def packaged_version(server: Path) -> str:
    source = ElementTree.parse(server / "pom.xml").findtext("{*}version").strip()
    marker = server / "target" / "steorra-version.txt"
    if not source.endswith("-dev.0") or not marker.is_file():
        return source
    version = marker.read_text(encoding="utf-8").strip()
    if not re.fullmatch(re.escape(source[:-1]) + "[1-9][0-9]*", version):
        raise ValueError(f"Built version does not match {source}. Run Maven package again.")
    return version
