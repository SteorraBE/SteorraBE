import argparse
import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SECTIONS = ("Plugin Breaking", "Gameplay", "Networking and login", "Internal")


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, encoding="utf-8").strip()


def classify(subject):
    if re.search(r"\b(bedrock|network(?:ing)?|nethernet|raknet|login|authentication|packets?|handshake|protocol)\b", subject, re.I):
        return "Networking and login"
    if re.search(r"\b(gameplay|players?|worlds?|items?|blocks?|combat|inventory|crafting|mobs?|chunks?|terrain|movement|drops?)\b", subject, re.I):
        return "Gameplay"
    return "Internal"


def render(history, overrides):
    groups = {section: [] for section in SECTIONS}
    summary = ""
    for sha, subject, body in history:
        subject = subject.replace("[skip release]", "").strip()
        if re.match(r"^chore: (?:release v|open development after v)\d", subject):
            continue
        key = sha[:7]
        section, note, *intro = overrides.get(key, [classify(subject), subject])
        for line in body.splitlines():
            label, _, value = line.partition(":")
            if label == "Release-Summary" and value.strip():
                intro = [value.strip()]
            if label in SECTIONS and value.strip():
                section, note = label, value.strip()
        if section == "Plugin Breaking" and not re.fullmatch(r".+:\s+\S.*", note):
            raise ValueError(f"{key}: include the plugin change and migration, separated by ': '")
        groups[section].append((key, note))
        if intro and not summary:
            summary = intro[0]

    order = {key: index for index, key in enumerate(overrides)}
    if not summary:
        lead = next((entries[0][1] for entries in groups.values() if entries), "No changes since the previous release")
        summary = lead.rstrip(".") + "."
    lines = [summary]
    for section, entries in groups.items():
        if not entries and section != "Plugin Breaking":
            continue
        lines.extend(["", "## " + section, ""])
        if not entries:
            lines.append("- No breaking changes reported.")
        for key, note in sorted(entries, key=lambda entry: order.get(entry[0], len(order))):
            lines.append(f"- {note} ({key})")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--previous")
    parser.add_argument("--head", default="HEAD")
    args = parser.parse_args()
    previous = args.previous or git("describe", "--tags", "--abbrev=0", "--match", "v[0-9]*", "--always", args.head)
    revision = f"{previous}..{args.head}" if previous.startswith("v") else args.head
    log = git("log", "--no-merges", "--format=%H%x00%s%x00%b%x00", revision)
    fields = log.removesuffix("\0").split("\0") if log else []
    history = [(sha.strip(), subject, body) for sha, subject, body in zip(fields[::3], fields[1::3], fields[2::3])]
    overrides = json.loads(Path(__file__).with_name("release-notes.json").read_text(encoding="utf-8"))
    print(render(history, overrides), end="")


if __name__ == "__main__":
    main()
