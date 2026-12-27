@echo off
setlocal
cd /d "%~dp0" || exit /b 1
title SteorraBE Server
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
java.exe --source 21 SteorraLauncher.java 1.2.1 %*
set "result=%errorlevel%"
if not "%result%"=="0" (
    echo [Launcher] Startup or server failure. Exit code %result%.
    if not defined CI if not defined STEORRA_NO_PAUSE pause
)
exit /b %result%
