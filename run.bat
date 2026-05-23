@echo off
echo === Quince Stock Checker ===
echo Building...
mvn -q package -DskipTests
if %ERRORLEVEL% NEQ 0 (
    echo.
    echo BUILD FAILED. Make sure:
    echo   1. Java 11+ is installed  ^(java -version^)
    echo   2. Maven is installed     ^(mvn -version^)
    echo   3. You have internet access for the first build ^(downloads dependencies^)
    pause
    exit /b 1
)
echo Build OK. Starting checker...
echo.
java -jar target\stock-checker-1.0.jar
pause
