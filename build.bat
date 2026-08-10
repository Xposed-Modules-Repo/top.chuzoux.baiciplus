@echo off
chcp 65001 >nul 2>nul
REM Baicizhan LSP Module Build Script

echo ==========================================
echo   Baicizhan LSP Module - Build Script
echo ==========================================
echo.

REM Check if gradlew exists
if not exist gradlew.bat (
    echo [ERROR] gradlew.bat not found
    echo Please run this script from project root directory
    pause
    exit /b 1
)

echo [INFO] Starting build process...
echo.

REM Clean old build files
echo [1/4] Cleaning old build files...
call gradlew.bat clean
if %errorlevel% neq 0 (
    echo [ERROR] Clean failed
    pause
    exit /b 1
)

echo [SUCCESS] Clean completed
echo.

REM Build Debug version
echo [2/4] Building Debug version...
call gradlew.bat assembleDebug
if %errorlevel% neq 0 (
    echo [ERROR] Debug build failed
    pause
    exit /b 1
)

echo [SUCCESS] Debug version built
echo.

REM Build Release version
echo [3/4] Building Release version...
call gradlew.bat assembleRelease
if %errorlevel% neq 0 (
    echo [ERROR] Release build failed
    pause
    exit /b 1
)

echo [SUCCESS] Release version built
echo.

REM Show output files
echo [4/4] Build completed!
echo.
echo ==========================================
echo   Output Files
echo ==========================================
echo.
echo   Debug version:
echo   app\build\outputs\apk\debug\app-debug.apk
echo.
echo   Release version:
echo   app\build\outputs\apk\release\app-release.apk
echo.

REM Ask if install to device
set /p INSTALL="Install to device? (y/n): "
if /i "%INSTALL%"=="y" (
    echo.
    echo [INFO] Installing Release version...
    adb install -r app\build\outputs\apk\release\app-release.apk
    if %errorlevel% equ 0 (
        echo.
        echo [SUCCESS] Installation successful!
        echo.
        echo ==========================================
        echo   Next Steps
        echo ==========================================
        echo   1. Open LSPosed Manager
        echo   2. Enable "Baicizhan Fake Login" module
        echo   3. Select scope: Baicizhan app
        echo   4. Open "Baicizhan Fake Login" config app
        echo   5. Fill in configuration and save
        echo   6. Restart Baicizhan app
        echo.
    ) else (
        echo.
        echo [ERROR] Installation failed
        echo.
        echo Please check:
        echo   - Device is connected via USB
        echo   - USB debugging is enabled
        echo   - Unknown sources installation is allowed
        echo.
    )
)

echo.
pause
