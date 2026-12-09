#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p bin/web
javac -encoding UTF-8 -d bin src/*.java
cp web/index.html web/client.js bin/web/
jar --create --file traffic-web.jar --main-class Server -C bin .
