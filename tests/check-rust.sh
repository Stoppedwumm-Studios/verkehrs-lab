#!/bin/sh
# Build both converters and compare them using a real, sorted OSM extract.
set -eu
cd "$(dirname "$0")/.."
if [ "$#" -ne 1 ]; then echo 'Usage: tests/check-rust.sh /absolute/path/to/map.osm.pbf' >&2; exit 2; fi
INPUT=$(cd "$(dirname "$1")" && printf '%s/%s\n' "$(pwd)" "$(basename "$1")")
./build.sh
./build-rust.sh
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT HUP INT TERM
java -Xmx4g -jar traffic-web.jar convert "$INPUT" "$TMP/java" --backend java
native/traffic-converter "$INPUT" "$TMP/rust" --threads 4 --memory-mb 4096
python3 tests/compare-worlds.py "$TMP/java" "$TMP/rust"
