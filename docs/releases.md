# Steorra versions and releases

The server version identifies the software build. The plugin API version identifies compatibility. Bedrock client and protocol versions come from the pinned Network revision.

| Channel | Example | Where to find it |
| --- | --- | --- |
| Local development | `1.2.2-dev.2` | Run `mvnw.cmd package` and open `steorra/target` |
| Development | `1.2.2-dev.184` | Download the artifact from a main push or pull request in GitHub Actions |
| Beta | `1.2.2-beta.1` | GitHub prereleases |
| Stable | `1.2.2` | GitHub releases |

Local builds start at `dev.1` for each target version in each checkout. Running `mvnw.cmd package` or `mvnw.cmd clean package` again advances the number even on the same commit. Testing, compiling and restarting alone leave it unchanged. The counter lives in `steorra/.local-builds/` outside Maven's clean directory. A failure after number reservation can leave a gap.

The checked-in `dev.0` version keeps Maven dependencies stable. Read `steorra/target/steorra-version.txt` for the completed server build. The launcher, JAR names, manifests and plugin kit use this numbered version. For local distribution, run `python .github/release.py --package <version>` with that value, followed by `python steorra/tools/package-plugin-kit.py --release` and `python .github/release.py --checksums`.

GitHub development builds use the workflow run number. Manual runs can leave gaps and reruns keep their number. Beta numbers increment independently for each target. Local and GitHub numbers can coincide. Use `version` in the console or `/version` in game to distinguish a local build such as `local.2` from a GitHub build with a commit ID.

## Choose a release

1. Check `version.properties`. Set `server.version` to the intended next stable version without a suffix. Change `api.version` only for a new plugin compatibility line. Run `python .github/release.py --sync` after editing, then review and commit the generated changes. Keep supported older API lines in PluginApi.SUPPORTED.
2. Push the Network commit first when the submodule changes. Push the server changes to main. The build produces downloadable artifacts without creating a tag, release or Maven package.
3. In **Actions > Steorra Release > Run workflow** select main and a release type. Keep **dry_run** enabled to inspect the build. Verify the changelog, build.json and checksums.
4. To publish, repeat on the same main revision with **dry_run** disabled. This builds again. Only the verified artifact from the publishing run is uploaded. Publication stops if main has advanced before tagging.

| Type | From 1.2.1 | Intended use |
| --- | --- | --- |
| beta | 1.2.2-beta.1 | Test the configured target with early adopters |
| patch | 1.2.2 | Compatible fixes |
| minor | 1.3.0 | Compatible features |
| major | 2.0.0 | Breaking changes |

The stable choice must match the configured target. To move to 1.3.0, first set the target to 1.3.0 and sync it. A beta creates its own tagged release commit and leaves main unchanged. A stable release tags the prepared source and advances main to the next patch development line in one atomic Git push. The GitHub release and Maven upload follow. If either service fails after tagging, inspect the existing tag and build artifact before retrying. Never move a published tag.

## Inspect a build

Run these commands from the repository root with Python 3.11 or newer and release tags available. Planning commands are read-only.

```sh
python .github/release.py --number 184
python .github/release.py --kind beta
python .github/release.py --kind patch
```

The Windows ZIP contains `Steorra.jar`. Keep this name installed. Standalone JARs, API kits and Maven coordinates include the full version. Plugin descriptors still declare a compatibility line such as `api-version: '1.2'`. Use the matching kit to compile against additions in a specific build.

Each workflow artifact includes SHA256SUMS, build.json and CHANGELOG.md. Compare `Get-FileHash .\Steorra.jar -Algorithm SHA256` with the entry for the versioned server JAR. On Linux, run `sha256sum -c SHA256SUMS` from the full artifact directory. For staged updates and rollback, see [the Windows launcher guide](phase-1-foundation.md).
