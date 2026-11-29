@echo off
setlocal
set "SCRIPT_DIR=%~dp0"
set "NATIVE_BIN=%SCRIPT_DIR%..\build\native\nativeCompile\runjar.exe"

if exist "%NATIVE_BIN%" (
    "%NATIVE_BIN%" %*
    exit /b %ERRORLEVEL%
)

pushd "%SCRIPT_DIR%.."
call gradlew.bat -q run --console=plain --args="%*"
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%
