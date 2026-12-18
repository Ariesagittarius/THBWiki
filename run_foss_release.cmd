@echo off
set JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot
set ANDROID_HOME=D:\Android\Sdk
call gradlew.bat :app:compileDebugUnitTestKotlin :app:assembleFossRelease --no-daemon > build_foss_release.log 2>&1
set EXITCODE=%ERRORLEVEL%
if %EXITCODE%==0 (
    if exist app\build\outputs\apk\fossRelease\app-fossRelease.apk (
        copy /Y app\build\outputs\apk\fossRelease\app-fossRelease.apk THBWiki-v1.7.3-foss-release.apk >> build_foss_release.log 2>&1
    )
)
echo EXIT=%EXITCODE% > build_foss_release.done
exit /b %EXITCODE%
