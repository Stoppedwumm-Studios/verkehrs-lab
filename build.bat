@echo off
cd /d "%~dp0"
if not exist bin\web mkdir bin\web
javac -encoding UTF-8 -d bin src\*.java
if errorlevel 1 exit /b 1
copy /y web\index.html bin\web\index.html
copy /y web\client.js bin\web\client.js
jar --create --file traffic-web.jar --main-class Server -C bin .
