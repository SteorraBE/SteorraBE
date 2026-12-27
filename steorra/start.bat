@echo off
setlocal
cd /d "%~dp0" || exit /b 1
title SteorraBE Server
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
java.exe --source 21 SteorraLauncher.java 0.1.19 %*
exit /b %errorlevel%
