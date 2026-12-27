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
set "serverJar=target\steorra-0.1.19.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16-phase8.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16-phase7.jar"
if not exist "%serverJar%" if not exist "%serverJar%.next" set "serverJar=target\steorra-0.1.16-phase5.jar"
call :install "%serverJar%" || goto failed
if not exist "%serverJar%" (
    echo Missing server JAR. Run ..\mvnw.cmd -f pom.xml package from this folder.
    goto failed
)
set "runDir=.steorra-run-%RANDOM%-%RANDOM%"
mkdir "%runDir%" || goto failed
for %%J in ("%serverJar%") do set "runtimeJar=%runDir%\%%~nxJ"
copy /B /Y "%serverJar%" "%runtimeJar%" >nul || goto copyError
where jar.exe >nul 2>&1
if not errorlevel 1 (
    jar.exe tf "%runtimeJar%" io/netty/util/concurrent/DefaultPromise.class | findstr /L /X /C:"io/netty/util/concurrent/DefaultPromise.class" >nul
    if errorlevel 1 goto copyError
)
echo Starting %serverJar% with Java %feature% from an isolated runtime copy
"%javaExe%" -jar "%runtimeJar%"
set "result=%errorlevel%"
call :cleanup
if "%result%"=="42" goto launch
if not "%result%"=="0" pause
exit /b %result%

:copyError
echo Cannot stage %serverJar%. Check disk space and wait for Maven packaging to finish.
call :cleanup
goto failed

:cleanup
if exist "%runtimeJar%" del /Q "%runtimeJar%"
rmdir "%runDir%"
exit /b 0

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
