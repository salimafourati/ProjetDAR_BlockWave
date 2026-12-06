@echo off
cd /d "%~dp0.."
call mvn -q -pl core -am install
if errorlevel 1 exit /b 1
call mvn -f desktop/pom.xml javafx:run
