# Welcome extension

Build with Java 21. In the SteorraBE tree run the Maven wrapper at the root with
`clean install`. In the extracted release kit run `mvn package` from the kit folder.
The kit provides the matching API in its file repository.

Copy `target/extension-starter-1.0.0.jar` into the server's `plugins` directory.
Start Steorra and enter `greet` in the console. Joining players receive a welcome
message. Check `plugins/Welcome/metadata.properties` after a clean shutdown.
For the persistent world example, set the descriptor entry to `com.example.Arena` and ID to `Arena`.
Change the descriptor ID, entry class, command and permission before shipping your own extension.
