# Writing Steorra release notes

The release workflow reads non-merge commits since the last version tag. GitHub supplies the release title and downloadable assets.

Use a short subject. For precise wording, add a summary and one category line to the commit body. For example, a hypothetical plugin migration might use

```text
Release-Summary: Plugins can now subscribe to world events.
Plugin Breaking: Renamed the world listener: Replace onWorld() with onWorldLoaded()
```

The other category labels are `Gameplay:`, `Networking and login:` and `Internal:`. The latest supplied summary wins. Without one, the first entry supplies the headline. Unlabelled changes are grouped by subject keywords, falling back to Internal. Always label breaking changes explicitly and include the migration.

For existing commits, add an entry to `.github/release-notes.json` keyed by the first seven characters of the commit SHA. Each value contains the section, release wording and optional summary. Entries within each section follow the file order, followed by automatic entries. Commit body labels override the file.

Preview from the repository root with `python .github/changelog.py`. Recreate the v0.1.19 example with `python .github/changelog.py --previous v0.1.18 --head v0.1.19`.
