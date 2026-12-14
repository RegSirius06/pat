#!/usr/bin/env bash
# Bootstrap official Gradle 9.2.1, the version used by the NeoForge MDK.
set -euo pipefail
cd "$(dirname "$0")"
project=$PWD
version=9.2.1
cache="${XDG_CACHE_HOME:-$HOME/.cache}/pat-gradle"
launcher="$cache/gradle-$version/bin/gradle"
if [[ ! -x "$launcher" ]]; then
    mkdir -p "$cache"
    tmp=$(mktemp -d "$cache/download.XXXXXXXX")
    trap 'rm -rf "$tmp"' EXIT
    base="https://services.gradle.org/distributions/gradle-$version-bin.zip"
    curl --fail --location --retry 2 "$base" -o "$tmp/gradle.zip"
    curl --fail --location --retry 2 "$base.sha256" -o "$tmp/sha256"
    hash=$(tr -d '[:space:]' < "$tmp/sha256")
    [[ "$hash" =~ ^[0-9a-fA-F]{64}$ ]] || { echo 'Invalid Gradle checksum' >&2; exit 1; }
    printf '%s  %s\n' "$hash" "$tmp/gradle.zip" | sha256sum --check
    unzip -q "$tmp/gradle.zip" -d "$tmp"
    mv "$tmp/gradle-$version" "$cache/"
    rm -rf "$tmp"
    trap - EXIT
fi
exec "$launcher" -p "$project" "$@"
