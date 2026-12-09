@echo off
cd /d "%~dp0"
java -Xmx4g -jar traffic-web.jar serve %*
