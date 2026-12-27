#!/usr/bin/env bash
# Needs only a JDK.
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -r -- "$tmp"' EXIT
javac -encoding UTF-8 -d "$tmp" src/dev/timbre/sound/{Voicing,Fit,Presets,EqProjection}.java tests/SoundAudit.java
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$tmp" dev.timbre.sound.SoundAudit
