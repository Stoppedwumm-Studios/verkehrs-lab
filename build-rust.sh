#!/bin/sh
set -eu
cd "$(dirname "$0")"
if ! command -v cargo >/dev/null 2>&1; then
  echo 'Rust/Cargo is required. Install Rust from https://rustup.rs/ (or your package manager).' >&2
  exit 1
fi
cargo build --release --manifest-path rust-converter/Cargo.toml --target-dir rust-converter/target
mkdir -p native
cp rust-converter/target/release/traffic-converter native/traffic-converter
chmod +x native/traffic-converter
native/traffic-converter --version
./build-compute.sh
