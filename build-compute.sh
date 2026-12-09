#!/bin/sh
set -eu
cd "$(dirname "$0")"
if ! command -v rustc >/dev/null 2>&1; then
  echo 'Install Rust from https://rustup.rs/ first.' >&2
  exit 1
fi
mkdir -p native
rustc --edition 2021 -C opt-level=3 -C lto=thin rust-compute/src/main.rs -o native/traffic-compute
native/traffic-compute --version
