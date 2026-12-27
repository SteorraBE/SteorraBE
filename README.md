<p align="center"><img src="https://raw.githubusercontent.com/SteorraBE/branding/main/SBE-GitHub.png" alt="SteorraBE" width="180"></p>

# SteorraBE

Steorra is a Java 21 Bedrock server with a plugin API. The [Network repository](https://github.com/SteorraBE/Network) provides NetherNet, RakNet, Bedrock sessions and packet handling.

## Build from source

Install JDK 21 and Git. Clone SteorraBE with its networking sources.

```sh
git clone --recurse-submodules https://github.com/SteorraBE/SteorraBE.git
cd SteorraBE
```

If you already cloned the repository, initialize the network submodule before building.

```sh
git submodule update --init --recursive
```

Run `mvnw.cmd package` on Windows or `sh mvnw package` on Linux and macOS. The server JAR is built in `steorra/target`. On Windows, launch it with [start.bat](steorra/start.bat) and keep [SteorraLauncher.java](steorra/SteorraLauncher.java) beside it. For a packaged installation, extract the entire Windows ZIP.

Each push to main produces a development build. Beta and stable releases require a manual run. See [build numbers and release channels](docs/releases.md). Use `/version` to check the installed build, Bedrock protocol, plugin API and Network revision.

See [Windows updates, rollback, release controls and benchmarks](docs/phase-1-foundation.md) and the [v0.2.0 roadmap](docs/roadmap-0.2.0.md).

## Import a Java or Bedrock world

Use the [World Converter](https://api-docs-xi.vercel.app/converter/) to convert Overworld terrain to SteorraBE directly in your browser. Choose a Java world ZIP or Anvil regions (`.mca`), a Bedrock world (`.mcworld` or a ZIP containing `db/`), or a WorldPainter project (`.world`, beta). WorldPainter imports use simplified terrain and skip custom layers.

The converter skips players, mobs, inventories and block entity data. Choose replacements for unmapped blocks before downloading. Review `conversion-report.txt` for blocks replaced with air and properties that changed. Back up your server before following the installation steps on the converter page.

## Networking changes

The [network package](steorra/src/main/java/com/jaiden/steorra/core/network) is a Git submodule. Steorra builds it together with the server. Bedrock palettes and item data live in the [server resources](steorra/src/main/resources/bedrock).

Create a branch in the submodule before editing a detached checkout. Commit and publish the Network revision first. Then stage the network package path in Steorra and commit the updated revision. After pulling Steorra changes, run `git submodule update --init --recursive` to use the pinned sources.

## Related repositories

- [Example plugin](https://github.com/SteorraBE/example-plugin) with a command, form and persistent player preferences
- [Branding](https://github.com/SteorraBE/branding) with the SBE logo and wordmarks

## Documentation

[Plugin API 1.2 world management](docs/phase-2-world-api.md) covers persistent worlds, transfers, generators and lifecycle events.

- [Plugin development](docs/plugins.md)
- [Networking configuration](docs/phase-4-networking.md)
- [API documentation](https://api-docs-xi.vercel.app/) and [timings viewer](https://api-docs-xi.vercel.app/timings/) · [Website source](https://github.com/SteorraBE/api-docs)

## License

[Apache License 2.0](LICENSE)
