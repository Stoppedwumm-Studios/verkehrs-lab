#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
./build.sh
./build-compute.sh
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
rustc --edition 2021 --test rust-compute/src/main.rs -o "$work/rust-tests"
"$work/rust-tests"
javac -encoding UTF-8 -cp bin -d "$work" tests/RulesTest.java tests/NativeComputeTest.java
# Pass an optional existing converted world to compare the complete native and Java route fields.
TRAFFIC_COMPUTE="$PWD/native/traffic-compute" java -cp "bin:$work" NativeComputeTest "$@"
