@echo off
setlocal enabledelayedexpansion

set "WRAPPER_PROPS=%~dp0.mvn\wrapper\maven-wrapper.properties"
if not exist "%WRAPPER_PROPS%" (
  echo Missing %WRAPPER_PROPS% 1>&2
  exit /b 1
)

for /f "usebackq tokens=1,* delims==" %%A in ("%WRAPPER_PROPS%") do (
  if "%%A"=="distributionUrl" set "DIST_URL=%%B"
)

if "%DIST_URL%"=="" (
  echo distributionUrl not set in %WRAPPER_PROPS% 1>&2
  exit /b 1
)

if "%MAVEN_USER_HOME%"=="" set "MAVEN_USER_HOME=%USERPROFILE%\.m2"
set "DIST_DIR=%MAVEN_USER_HOME%\wrapper\dists\apache-maven-3.9.9"
set "MVN_HOME=%DIST_DIR%\apache-maven-3.9.9"
set "MVN_CMD=%MVN_HOME%\bin\mvn.cmd"
set "TMP_ZIP=%DIST_DIR%\apache-maven.zip"

if not exist "%MVN_CMD%" (
  echo Downloading Apache Maven from %DIST_URL%...
  if not exist "%DIST_DIR%" mkdir "%DIST_DIR%"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest -Uri '%DIST_URL%' -OutFile '%TMP_ZIP%'; Expand-Archive -Path '%TMP_ZIP%' -DestinationPath '%DIST_DIR%' -Force; Remove-Item '%TMP_ZIP%' -Force"
  if errorlevel 1 (
    echo Failed to download or extract Apache Maven 1>&2
    exit /b 1
  )
)

call "%MVN_CMD%" %*
exit /b %ERRORLEVEL%
