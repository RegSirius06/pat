#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
./test-core.sh
fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
mkdir -p "$fixture/src/main/resources/assets/fixture/textures/item"
cp gradle-local.sh "$fixture/"
# Consume a real Gradle plugin marker from an isolated local Maven repository.
./gradle-local.sh --version >/dev/null
gradle_bin="${XDG_CACHE_HOME:-$HOME/.cache}/pat-gradle/gradle-9.2.1/bin/gradle"
"$gradle_bin" -p pat-gradle-plugin --offline build publish --console=plain
cp -R pat-gradle-plugin/build/repository "$fixture/"
version=$(sed -n 's/^patVersion=//p' gradle.properties)
cat > "$fixture/settings.gradle" <<'GRADLE'
pluginManagement { repositories { maven { url = uri('repository') } } }
rootProject.name = 'pat-validation-fixture'
GRADLE
cat > "$fixture/build.gradle" <<GRADLE
plugins {
    id 'pat.resources' version '$version'
    id 'java'
}
java.toolchain.languageVersion = JavaLanguageVersion.of(21)
sourceSets { extra }
def generated = tasks.register('generateAssets', Copy) {
    from 'generated-inputs'
    into layout.buildDirectory.dir('generated-test')
}
sourceSets.extra.resources.srcDir(generated)
tasks.register('runClient')
tasks.register('runServer')
GRADLE
bad="$fixture/src/main/resources/assets/fixture/textures/item/probe.pat"
cat > "$bad" <<'PAT'
pat 2
size 16 16
if 0
    pixel 1+ 0 #FFFFFF
end
PAT
for task in validatePat jar build; do
    log="$fixture/$task.log"
    if "$fixture/gradle-local.sh" "$task" --console=plain > "$log" 2>&1; then
        cat "$log"; echo "FAIL: invalid PAT accepted by $task" >&2; exit 1
    fi
    if ! grep -F 'probe.pat:4:' "$log"; then
        cat "$log"; echo "FAIL: $task failed for a reason other than the expected PAT diagnostic" >&2; exit 1
    fi
    echo "PASS: $task rejected invalid PAT"
done
cat > "$bad" <<'PAT'
pat 2
size 16 16
background none
pixel 0 0 #FFFFFF
PAT
# Prove the published plugin checks scenes and retains the original resource.
scene="$fixture/src/main/resources/assets/fixture/visuals/probe.pate"
mkdir -p "$(dirname "$scene")"
cat > "$scene" <<'PATE'
pate 1
part rotor
  rotate y integral(rpm *)
end
PATE
if "$fixture/gradle-local.sh" jar --console=plain > "$fixture/scene.log" 2>&1; then
    echo "FAIL: jar accepted invalid PATE"; exit 1
fi
grep -F 'probe.pate: PATE line 3' "$fixture/scene.log"
echo "PASS: jar rejected invalid PATE"
sed -i 's/rpm \*)/rpm * 6)/' "$scene"
# Verify the same packaging gate also rejects malformed declarative rigs.
rig="$fixture/src/main/resources/assets/fixture/rigs/probe.patrig"
mkdir -p "$(dirname "$rig")"
cat > "$rig" <<'RIG'
patrig 1
part base root minecraft:block/stone
    rotate 0 1 0 loop time
        key 0 0 typo
    end
end
RIG
for task in validatePat jar build; do
    log="$fixture/rig-$task.log"
    if "$fixture/gradle-local.sh" "$task" --console=plain > "$log" 2>&1; then
        cat "$log"; echo "FAIL: invalid PATRIG accepted by $task" >&2; exit 1
    fi
    if ! grep -F 'probe.patrig:4: error [PATRIG-E008]' "$log"; then
        cat "$log"; echo "FAIL: $task failed for a reason other than the expected PATRIG diagnostic" >&2; exit 1
    fi
    echo "PASS: $task rejected invalid PATRIG"
done
sed -i 's/key 0 0 typo/key 0 0 linear/' "$rig"
cp examples/assets/factory/rigs/turntable.patrig "$rig"
sed -i "s/visible broken/visible missing/" "$rig"
if "$fixture/gradle-local.sh" validatePat --console=plain > "$fixture/formula.log" 2>&1; then
    echo "FAIL: invalid visual input passed"; exit 1
fi
grep -F "PATRIG-E010" "$fixture/formula.log"
cp examples/assets/factory/rigs/turntable.patrig "$rig"
# The same gate covers generated multi-output connected models, including a mask-specific error.
surface="$fixture/src/main/resources/assets/fixture/blockstates/probe.patc"
mkdir -p "$(dirname "$surface")"
cat > "$surface" <<'PATC'
patc 1
size 16 16
background #444444
if joined_left==1
    pixel 16 0 #FFFFFF
end
PATC
for task in validatePat jar build; do
    log="$fixture/connected-$task.log"
    if "$fixture/gradle-local.sh" "$task" --console=plain > "$log" 2>&1; then
        cat "$log"; echo "FAIL: invalid PATC accepted by $task" >&2; exit 1
    fi
    if ! grep -F 'probe.patc:5:' "$log"; then
        cat "$log"; echo "FAIL: $task failed for a reason other than the expected PATC diagnostic" >&2; exit 1
    fi
    echo "PASS: $task rejected invalid PATC"
done
sed -i 's/pixel 16 0/pixel 15 0/' "$surface"
# Validate an unused, invalid PAT 3 library. No concrete texture needs to import it.
lib="$fixture/src/main/resources/assets/fixture/patlib/unused.patlib"
mkdir -p "$(dirname "$lib")"
cat > "$lib" <<'LIB'
patlib 3
abstract texture Machine
    size 16 16
    layer hidden
        if 0
            pixel missing 0 #FFFFFF
        end
    end
end
LIB
for task in validatePat jar build; do
    log="$fixture/objects-$task.log"
    if "$fixture/gradle-local.sh" "$task" --console=plain > "$log" 2>&1; then
        cat "$log"; echo "FAIL: invalid PAT 3 library accepted by $task" >&2; exit 1
    fi
    if ! grep -F 'unused.patlib:6:' "$log" || ! grep -F 'unknown variable: missing' "$log"; then
        cat "$log"; echo "FAIL: $task failed for a reason other than the expected PAT 3 diagnostic" >&2; exit 1
    fi
    echo "PASS: $task rejected invalid unused PAT 3 library"
done
sed -i 's/pixel missing 0/pixel 0 0/' "$lib"
# Invalid geometry in a standalone library and a paste exceeding the canvas.
geometry="$fixture/src/main/resources/assets/fixture/patlib/shell.patlib"
cat > "$geometry" <<'MODEL'
patlib geometry
model Shell
    texture plate fixture:block/test
    element plate 0 0 0 16 16 16
        faces #missing
    end
end
MODEL
cat > "$bad" <<'PAT'
pat 4
size 16 16
image badge
    pat 2
    size 2 2
    background #FFFFFF
endimage
paste badge 15 0
PAT
for task in validatePat jar build runClient runServer exportMainPat; do
    log="$fixture/composition-$task.log"
    if "$fixture/gradle-local.sh" "$task" --console=plain > "$log" 2>&1 ||
        ! grep -F 'shell.patlib:5:' "$log" || ! grep -F 'probe.pat:8:' "$log"; then
        cat "$log"; echo "FAIL: missing geometry/composition diagnostic for $task" >&2; exit 1
    fi
    echo "PASS: $task rejected invalid geometry and composition"
done
sed -i 's/#missing/#plate/' "$geometry"
sed -i 's/badge 15/badge 14/' "$bad"
extra="$fixture/src/extra/resources/assets/fixture/textures/item"
mkdir -p "$extra"
cp "$bad" "$extra/other.pat"
family="$(dirname "$bad")/variants.patv"
cat > "$family" <<'PAT'
variants 1
variant valid ABCDEF
variant invalid BADINPUT
source
pat 1
size 8 8
background #@material@
PAT
if "$fixture/gradle-local.sh" jar --console=plain > "$fixture/family.log" 2>&1; then
    echo 'FAIL: jar accepted invalid variant'; exit 1
fi
grep -F 'variants.patv:7:' "$fixture/family.log" | grep -F 'variant invalid'
echo "PASS: jar rejected invalid variant"
sed -i 's/BADINPUT/123456/' "$family"
generated="$fixture/generated-inputs/assets/fixture/textures/item"
mkdir -p "$generated"
cp "$bad" "$generated/generated.pat"
"$fixture/gradle-local.sh" clean build exportPat --console=plain --configuration-cache
test -s "$fixture/build/pat-export/main/assets/fixture/textures/item/probe.png"
test -s "$fixture/build/pat-export/extra/assets/fixture/textures/item/other.png"
test -s "$fixture/build/pat-export/extra/assets/fixture/textures/item/generated.png"
test -s "$fixture/build/pat-export/main/assets/fixture/textures/item/valid.png"
test -s "$fixture/build/pat-export/main/assets/fixture/textures/item/invalid.png"
jar tf "$fixture/build/libs/pat-validation-fixture.jar" > "$fixture/entries"
grep -q 'visuals/probe.pate$' "$fixture/entries"
grep -q 'item/probe.pat$' "$fixture/entries"
if grep -q 'item/probe.png$' "$fixture/entries"; then echo 'FAIL: accidental double packaging'; exit 1; fi
rm "$extra/other.pat"
"$fixture/gradle-local.sh" build exportPat --console=plain --configuration-cache
test ! -e "$fixture/build/pat-export/extra/assets/fixture/textures/item/other.png"
"$fixture/gradle-local.sh" build exportPat --console=plain --configuration-cache
printf '%s\n' 'PASS: repaired external Gradle project builds and export stays isolated'
