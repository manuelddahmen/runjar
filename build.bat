set GRAALVM_HOME=C:\Program Files\graalvm-25.5.5.0.3+1.1
call .\gradlew nativeBuild nativeGuiBuild jar
call .\build\native\nativeCompile\runjar.exe one.empty3:mylittlesynth:2026.11.21 one.empty3.apps.mylittlesynth.App