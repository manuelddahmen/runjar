@echo off
setlocal
set "SCRIPT_DIR=%~dp0"

if not defined GRAALVM_HOME set "GRAALVM_HOME=C:\Program Files\graalvm-25.5.5.0.3+1.1"
if not exist "%GRAALVM_HOME%\bin\native-image.cmd" set "GRAALVM_HOME=%USERPROFILE%\.jdks\graalvm-jdk-24.0.2"
set "JAVA_HOME=%GRAALVM_HOME%"

if exist "C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat" (
    call "C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat" >nul
) else if exist "C:\Program Files\Microsoft Visual Studio\2022\Community\VC\Auxiliary\Build\vcvars64.bat" (
    call "C:\Program Files\Microsoft Visual Studio\2022\Community\VC\Auxiliary\Build\vcvars64.bat" >nul
)

pushd "%SCRIPT_DIR%.."
if "%~1"=="" (
    call gradlew.bat nativeCompile nativeGuiCompile
) else (
    call gradlew.bat %*
)
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%
