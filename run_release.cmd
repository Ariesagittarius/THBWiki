@echo off
set JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot
set ANDROID_HOME=D:\Android\Sdk
call gradlew.bat assembleRelease --no-daemon > build_release.log 2>&1
echo EXIT=%ERRORLEVEL% > build_release.done
