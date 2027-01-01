# Steorra plugin starter

Use Java 21 and Maven. Inside the SteorraBE source tree, build from the repository root to use the matching development version. The workspace profile activates when `../steorra/pom.xml` exists.

Copied on its own, the starter uses the last stable release from GitHub Packages. Configure Maven credentials for the server ID `steorra-github` with package read access and run `mvn package`. Keep credentials in your Maven settings. The release plugin kit includes its own API repository and builds without GitHub credentials.
