# Contributing to PAT

For a bug report, include the Minecraft, NeoForge, Java and PAT versions, the smallest failing source, its path under `assets/`, expected and actual output, and the relevant error lines. For a rendering issue include the driver, backend mode, cache setting and whether CPU mode reproduces it. Remove personal paths, credentials, server addresses and account details from logs.

For a change, add a focused regression under `src/test/java/pat/` and update the relevant [guide](README.md). Keep the core usable on Java 21 without the game. Keep client imports out of shared classes. Preserve source compatibility or document the migration. When output semantics change, review the resource cache key and add a cache invalidation test.

Run `./test-core.sh` and `./gradle-local.sh clean build`. For changes to validation or packaging also run `bash scripts/test-validation-gate.sh`. For raster changes run `python3 scripts/test-shader.py` and report which renderer was used. See [testing](docs/TESTING.md).

Submit source files and documentation only. Exclude local run directories, world saves, caches, downloaded game files and build products.
