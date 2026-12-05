@echo off
cd /d "%~dp0"
if not defined METIS_PORT set "METIS_PORT=0"
java -jar "%~dp0metis-demo.jar"
if errorlevel 1 pause
