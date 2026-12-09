$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not (Get-Command cargo -ErrorAction SilentlyContinue)) { throw 'Install Rust/Cargo from https://rustup.rs/ first.' }
cargo build --release --manifest-path rust-converter/Cargo.toml --target-dir rust-converter/target
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
New-Item -ItemType Directory -Force native | Out-Null
Copy-Item rust-converter/target/release/traffic-converter.exe native/traffic-converter.exe -Force
& native/traffic-converter.exe --version
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& "$PSScriptRoot/build-compute.ps1"
exit $LASTEXITCODE
