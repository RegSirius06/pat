# PAT build-time validation

The `validate` CLI compiles all PAT textures, resource families (`.patv`), models, connected surfaces, libraries and rigs found under the resource roots, on the CPU, without Minecraft, a GPU or a cache. The PAT v2 parser checks syntax in all branches, zero-iteration loops and uncalled templates before executing every declared animation frame. Arithmetic, variable resolution and coordinates depending on execution are checked on executed paths; this is not a static proof of every possible template invocation. Ordinary PNG and JSON resources are not checked by PAT. External texture/model references resolved by Minecraft are outside this validator's scope.

Libraries starting with `patlib 3` or `patlib geometry` are checked even without consumers. Other `.patlib` files are fragments. They must be included by a texture or model in the same validation source set. Unused fragments fail validation. Libraries intended for reuse can be checked with a minimal consuming fixture in the same resource set. Includes must resolve within their original namespace directory, as in the runtime loader. A syntax error in a library reports its physical path and line, with the including source. Diagnostics without a parser line (e.g. some resource limits) report a file and explanation.

A PAT file in an unsupported resource directory, a duplicate generated resource ID, missing include or invalid source fails validation. Errors from independent files are collected; compilation stops at the first error in each program. Validation does not write PNGs or alter sources. A source set with no PAT files is valid. The CLI exits 2 on errors. Example:

```sh
java -jar build/pat-core.jar validate src/main/resources src/generated/resources
```

## PAT itself

```sh
./test-core.sh
./gradle-local.sh validatePat --console=plain
./gradle-local.sh build --console=plain
```

## Binary Gradle plugin

PAT uses the included Java Gradle plugin `pat.resources`, built from the same pure Java compiler as the runtime. Gradle itself must run on JDK 21 or newer. A Java toolchain alone cannot change the JVM loading the plugin. Tests use Gradle 9.2.1 and JDK 21.

Apply the plugin once. In another Java or NeoForge mod using a neighboring PAT source checkout, add this line **inside the existing** `pluginManagement` block in `settings.gradle`, keeping the other repositories.

```groovy
pluginManagement {
    includeBuild('../pat/pat-gradle-plugin')
}
```

In the consumer's `build.gradle` include this ID in the existing `plugins` block.

```groovy
plugins {
    id 'java'
    id 'pat.resources'
}
```

For use without a source checkout, run `./gradle-local.sh :pat-gradle-plugin:publish` in PAT. It stages the plugin implementation and marker in `pat-gradle-plugin/build/repository` on the local filesystem. Copy this directory into the consumer as `pat-repository` and use the following configuration in place of `includeBuild`.

```groovy
// settings.gradle, retain other repositories as needed
pluginManagement {
    repositories {
        maven { url = uri('pat-repository') }
        gradlePluginPortal()
    }
}
// build.gradle
plugins {
    id 'java'
    id 'pat.resources' version '1.0.0'
}
```

Keep the runtime NeoForge dependency separate. Where common code imports PAT types, require PAT on both sides.

| Task | Behavior |
|---|---|
| `validatePat` | Validates all Java source sets, including ones registered later |
| `validateMainPat`, `validateTestPat` | Runs before the corresponding resource processing and packaging |
| `check`, `runClient`, `runServer`, `runData`, `runGameTestServer` (when defined) | Depend on aggregate validation |
| `exportPat`, `exportMainPat` | Writes generated files to `build/pat-export/<sourceSet>/assets`. Removed outputs are cleaned on export |

For generated roots use `sourceSets.main.resources.srcDir(generatorTaskProvider)` and declare the task's output directory. Reserve the export directory for the plugin. Export creates previews outside normal packaging. If shipping a precompiled variant, deliberately exclude its matching source outputs to avoid conflicts.

## Integration test

```sh
bash scripts/test-validation-gate.sh
```

This creates a disposable external Gradle project, consumes the locally staged plugin through its marker, tests invalid assets and then repairs them. It checks generated inputs, an extra source set, configuration-cache reuse, removal of stale exports and absence of duplicate PNGs in the source-based JAR. A development client still logs and skips faulty resources from mods that omit the build plugin.
