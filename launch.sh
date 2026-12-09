#!/bin/sh
cd "$(dirname "$0")"
exec java -Xmx4g -jar traffic-web.jar serve "$@"
