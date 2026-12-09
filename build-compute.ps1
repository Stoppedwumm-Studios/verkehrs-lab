$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not (Get-Command rustc -ErrorAction SilentlyContinue)) { throw 'Install Rust from https://rustup.rs/ first.' }
New-Item -ItemType Directory -Force native | Out-Null
rustc --edition 2021 -C opt-level=3 -C lto=thin rust-compute/src/main.rs -o native/traffic-compute.exe
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& native/traffic-compute.exe --version
exit $LASTEXITCODE
