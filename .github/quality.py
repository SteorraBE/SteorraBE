from collections import Counter
import json
import os
from pathlib import Path
from xml.etree import ElementTree

root = Path(__file__).resolve().parent
target = root.parent / "steorra/target"
style = ElementTree.parse(target / "checkstyle-result.xml")
bugs = ElementTree.parse(target / "spotbugsXml.xml")
if not style.findall("file") or not bugs.findall("Project/Jar"):
    raise SystemExit("Static analysis did not examine the server")
if bugs.findall("Errors/Error"):
    raise SystemExit("SpotBugs reported analysis errors")

counts = {
    "Checkstyle": Counter(item.attrib["source"].split(".")[-1] for item in style.findall("file/error")),
    "SpotBugs": Counter(item.attrib["type"] for item in bugs.findall("BugInstance")),
}
baseline = json.loads((root / "quality-baseline.json").read_text())
report = ["## Static analysis", "", "| Tool | Findings | Baseline |", "| --- | ---: | ---: |"]
for tool, findings in counts.items():
    previous = Counter(baseline[tool])
    report.append(f"| {tool} | {findings.total()} | {previous.total()} |")
    for rule, increase in sorted((findings - previous).items()):
        print(f"::warning title={tool}::{rule} increased by {increase} over the baseline")
summary = "\n".join(report)
print(summary)
if "GITHUB_STEP_SUMMARY" in os.environ:
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as output:
        print(summary, file=output)
