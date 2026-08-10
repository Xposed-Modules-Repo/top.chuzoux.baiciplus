@echo off
chcp 65001 >nul
REM BaiCiPLUS LSPatch Release Build Script (Windows)

setlocal enabledelayedexpansion

echo ==========================================
echo   BaiCiPLUS LSPatch Release Build Tool
echo ==========================================
echo.

REM Check xposed_init file
echo [1/5] Checking xposed_init configuration...
set XPOSED_INIT=app\src\main\assets\xposed_init
if not exist "%XPOSED_INIT%" (
    echo ERROR: xposed_init file not found
    exit /b 1
)

set EXPECTED_CONTENT=com.chuzoux.baiciplus.XposedInit
set /p ACTUAL_CONTENT=<"%XPOSED_INIT%"

if not "!ACTUAL_CONTENT!"=="%EXPECTED_CONTENT%" (
    echo ERROR: xposed_init content incorrect
    echo Expected: %EXPECTED_CONTENT%
    echo Actual: !ACTUAL_CONTENT!
    exit /b 1
)
echo [OK] xposed_init configuration correct
echo.

REM Check Gradle configuration
echo [2/5] Checking Gradle dependency configuration...
set BUILD_GRADLE=app\build.gradle
findstr /C:"implementation" "%BUILD_GRADLE%" | findstr /C:"xposed" | findstr /C:"api" >nul
if !errorlevel! equ 0 (
    echo ERROR: Xposed API uses implementation, must be compileOnly
    echo Please modify dependency configuration in app/build.gradle
    exit /b 1
)

findstr /C:"compileOnly" "%BUILD_GRADLE%" | findstr /C:"xposed" | findstr /C:"api" >nul
if !errorlevel! neq 0 (
    echo ERROR: Xposed API dependency not found
    exit /b 1
)
echo [OK] Gradle configuration correct
echo.

REM Check ProGuard rules
echo [3/5] Checking ProGuard rules...
set PROGUARD_RULES=app\proguard-rules.pro
findstr /C:"com.chuzoux.baiciplus.XposedInit" "%PROGUARD_RULES%" >nul
if !errorlevel! neq 0 (
    echo WARNING: XposedInit keep rule not found in proguard-rules.pro
    echo Recommend adding: -keep class com.chuzoux.baiciplus.XposedInit { *; }
)
echo [OK] ProGuard rules check complete
echo.

REM Clean old builds
echo [4/5] Cleaning old builds...
if exist "app\build" (
    rmdir /s /q "app\build"
    echo Cleaned app\build directory
)
call .\gradlew.bat clean
echo [OK] Clean complete
echo.

REM Build Release APK
echo [5/5] Building Release APK...
call .\gradlew.bat assembleRelease

REM Check build result
set RELEASE_APK=app\build\outputs\apk\release\app-release.apk
if not exist "%RELEASE_APK%" (
    echo ERROR: Build failed, APK file not found
    exit /b 1
)

echo [OK] Build successful
echo.
echo ==========================================
echo Build Complete!
echo ==========================================
echo.
echo Output file: %RELEASE_APK%
for %%A in ("%RELEASE_APK%") do echo File size: %%~zA bytes
echo.
echo Next steps:
echo 1. Open LSPatch Manager
echo 2. Select Baicizhan v7.8.12 original APK
echo 3. Choose Embedded modules mode
echo 4. Add module: %RELEASE_APK%
echo 5. Start patching and wait for completion
echo.
echo For detailed instructions, see: LSPATCH_GUIDE.md
echo.

pause
