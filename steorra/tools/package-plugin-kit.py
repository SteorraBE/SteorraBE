from pathlib import Path
from io import BytesIO
from zipfile import ZipFile, ZIP_DEFLATED
from hashlib import sha1
import re
import argparse

parser = argparse.ArgumentParser()
parser.add_argument("--release", action="store_true")
args = parser.parse_args()

root = Path(__file__).resolve().parents[2]
server = root / "steorra"
starter = root / "plugin-starter"
version = re.search(r"<version>([^<]+)</version>", (server / "pom.xml").read_text()).group(1)
api = re.search(r'VERSION = "([^"]+)"', (server / "src/main/java/com/jaiden/steorra/api/plugin/PluginApi.java").read_text()).group(1)
artifact = f"steorra-api-{api}"
folder = f"Steorra-API-{api}-Plugin-Kit"
repository = f"{folder}/repo/com/jaiden/steorra/steorra-api/{api}"
jar = (server / f"target/steorra-{version}-plugin-api.jar").read_bytes()
pom = (starter / "pom.xml").read_text()
pom = re.sub(r"<repositories>.*?</repositories>", """<repositories>
        <repository>
            <id>steorra-local</id>
            <url>file:///${project.basedir}/repo</url>
        </repository>
    </repositories>""", pom, flags=re.S)
pom = pom.replace("<artifactId>steorra</artifactId>", "<artifactId>steorra-api</artifactId>").replace(
    f"<version>{version}</version>", f"<version>{api}</version>")
provided = f"""<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.jaiden.steorra</groupId>
    <artifactId>steorra-api</artifactId>
    <version>{api}</version>
</project>
"""
sources = BytesIO()
source = server / "src/main/java"
with ZipFile(sources, "w", ZIP_DEFLATED) as archive:
    for path in sorted((source / "com/jaiden/steorra/api").rglob("*.java")):
        archive.write(path, path.relative_to(source).as_posix())

output = (server / "release" if args.release else root / "dist") / f"{folder}.zip"
output.parent.mkdir(exist_ok=True)
with ZipFile(output, "w", ZIP_DEFLATED) as kit:
    for suffix, data in [(".jar", jar), (".pom", provided.encode()), ("-sources.jar", sources.getvalue())]:
        path = f"{repository}/{artifact}{suffix}"
        kit.writestr(path, data)
        kit.writestr(path + ".sha1", sha1(data).hexdigest())
    kit.writestr(f"{folder}/pom.xml", pom)
    kit.write(root / "LICENSE", f"{folder}/LICENSE")
    kit.write(root / "docs/phase-8-plugin-api.md", f"{folder}/README.md")
    kit.write(root / "docs/phase-2-world-api.md", f"{folder}/phase-2-world-api.md")
    kit.write(root / "docs/phase-3-travel.md", f"{folder}/phase-3-travel.md")
    example = (root / "docs/phase-2-world-api.md").read_text(encoding="utf-8").split("```java",1)[1].split("```",1)[0]
    kit.writestr(f"{folder}/examples/Arena.java", example.strip()+"\n")
    for path in sorted((starter / "src").rglob("*")):
        if path.is_file():
            kit.write(path, f"{folder}/{path.relative_to(starter).as_posix()}")
print(output)
