@echo off
setlocal EnableExtensions EnableDelayedExpansion

cd /d "%~dp0"

set "VERSION="
set "VERSION_LINE="
for /f "tokens=*" %%A in ('findstr /C:"versionName" app\build.gradle') do (
    set "VERSION_LINE=%%A"
    goto :version_found
)

:version_found
set "VERSION_LINE=!VERSION_LINE:*versionName=!"
set "VERSION_LINE=!VERSION_LINE: =!"
set "VERSION=!VERSION_LINE:"=!"
if not defined VERSION (
    echo ERROR: Cannot find versionName in app\build.gradle.
    exit /b 1
)

echo ==^> Version: !VERSION!

echo ==^> Building Release APK ...
set "JAVA_HOME=D:\develop\Android Studio\jre"
call gradlew.bat assembleRelease --quiet
if errorlevel 1 exit /b %errorlevel%

if not exist dist mkdir dist

set "SRC=app\build\outputs\apk\release\app-release.apk"
set "DST=dist\realmynote-v!VERSION!-release.apk"
if not exist "%SRC%" (
    echo ERROR: Release APK not found: %SRC%
    exit /b 1
)

copy /Y "%SRC%" "%DST%" >nul
if errorlevel 1 exit /b %errorlevel%
for %%F in ("%DST%") do echo ==^> Artifact: %%~fF (%%~zF bytes)

set "DBG_SRC=app\build\outputs\apk\debug\app-debug.apk"
if exist "%DBG_SRC%" (
    set "DBG_DST=dist\realmynote-v!VERSION!-debug.apk"
    copy /Y "%DBG_SRC%" "!DBG_DST!" >nul
    if errorlevel 1 exit /b 1
    for %%F in ("!DBG_DST!") do echo ==^> Artifact: %%~fF (%%~zF bytes^)
)

echo ==^> Done
