@echo off
setlocal
cd /d "%~dp0" || exit /b 1
title SteorraBE Server
set "javaExe=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
set "feature="
for /f "tokens=3" %%V in ('java.exe -XshowSettings:properties -version 2^>^&1 ^| findstr /c:"java.specification.version ="') do set "feature=%%V"
if not defined feature goto javaError
if %feature% LSS 21 goto javaError

:launch
set "serverJar=target\steorra-0.1.17.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16-phase8.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16-phase7.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16-phase5.jar"
call :install "%serverJar%" || goto failed
if not exist "%serverJar%" (
    echo Missing server JAR. Run ..\mvnw.cmd -f pom.xml package from this folder.
    goto failed
)
echo Starting %serverJar% with Java %feature%
"%javaExe%" -jar "%serverJar%"
set "result=%errorlevel%"
if "%result%"=="42" goto launch
if not "%result%"=="0" pause
exit /b %result%

:install
if not exist "%~1.next" exit /b 0
move /Y "%~1.next" "%~1" >nul
if errorlevel 1 (
    echo Cannot update %~1. Stop the previous server first.
    exit /b 1
)
exit /b 0

:javaError
echo Java 21 or newer is required. Check JAVA_HOME and PATH.
:failed
pause
exit /b 1
