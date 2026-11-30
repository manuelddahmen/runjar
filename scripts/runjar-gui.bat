@echo off
setlocal
set "SCRIPT_DIR=%~dp0"
set "NATIVE_BIN=%SCRIPT_DIR%..\build\native\nativeGuiCompile\runjar-gui.exe"

if exist "%NATIVE_BIN%" (
    start "" "%NATIVE_BIN%" %*
    exit /b 0
)

pushd "%SCRIPT_DIR%.."
call gradlew.bat -q runGui --console=plain --args="%*"
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%
