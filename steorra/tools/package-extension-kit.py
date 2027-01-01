from pathlib import Path
from io import BytesIO
from zipfile import ZipFile, ZIP_DEFLATED
from hashlib import sha1
import re
import argparse
from build_version import packaged_version

parser = argparse.ArgumentParser()
parser.add_argument("--release", action="store_true")
args = parser.parse_args()

root = Path(__file__).resolve().parents[2]
server = root / "steorra"
starter = root / "extension-starter"
version = packaged_version(server)
api = re.search(r'VERSION = "([^"]+)"', (server / "src/main/java/com/jaiden/steorra/core/extension/ExtensionApi.java").read_text()).group(1)
artifact = f"steorra-extension-api-{version}"
folder = f"Steorra-API-{api}-Extension-Kit"
repository = f"{folder}/repo/com/jaiden/steorra/steorra-extension-api/{version}"
contracts = root / "steorra-extension-api"
api_jar, = (contracts / "target").glob("steorra-extension-api-*.jar")
jar = api_jar.read_bytes()
pom = (starter / "pom.xml").read_text()
pom = re.sub(r"<repositories>.*?</repositories>", """<repositories>
        <repository>
            <id>steorra-local</id>
            <url>file:///${project.basedir}/repo</url>
        </repository>
    </repositories>""", pom, flags=re.S)
pom = re.sub(r"<profiles>.*?</profiles>", "", pom, flags=re.S)
pom = re.sub(r"<steorra.version>[^<]+</steorra.version>", f"<steorra.version>{version}</steorra.version>", pom)
provided = f"""<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.jaiden.steorra</groupId>
    <artifactId>steorra-extension-api</artifactId>
    <version>{version}</version>
</project>
"""
sources = BytesIO()
source = contracts / "src/main/java"
with ZipFile(sources, "w", ZIP_DEFLATED) as archive:
    for path in sorted((source / "com/jaiden/steorra/extension").rglob("*.java")):
        archive.write(path, path.relative_to(source).as_posix())

output = server / "release" / f"Steorra-API-{version}-Extension-Kit.zip" if args.release else root / "dist" / f"{folder}.zip"
output.parent.mkdir(exist_ok=True)
with ZipFile(output, "w", ZIP_DEFLATED) as kit:
    for suffix, data in [(".jar", jar), (".pom", provided.encode()), ("-sources.jar", sources.getvalue())]:
        path = f"{repository}/{artifact}{suffix}"
        kit.writestr(path, data)
        kit.writestr(path + ".sha1", sha1(data).hexdigest())
    kit.writestr(f"{folder}/pom.xml", pom)
    kit.write(root / "LICENSE", f"{folder}/LICENSE")
    kit.write(starter / "README.md", f"{folder}/README.md")
    kit.write(root / "EXTENSIONS.md", f"{folder}/EXTENSIONS.md")
    for path in sorted((starter / "src").rglob("*")):
        if path.is_file():
            kit.write(path, f"{folder}/{path.relative_to(starter).as_posix()}")
print(output)
