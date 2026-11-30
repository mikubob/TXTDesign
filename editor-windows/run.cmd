@echo off
setlocal
cd /d "%~dp0"
if not exist "build\txteditor-windows.jar" goto missing
java -jar "build\txteditor-windows.jar"
if errorlevel 1 pause
exit /b

:missing
for /f "tokens=2 delims=:" %%P in ('chcp') do set "originalCodePage=%%P"
chcp 65001 >nul
echo 未找到 build\txteditor-windows.jar，请先运行 build.ps1。
if defined originalCodePage chcp %originalCodePage% >nul
pause
exit /b 1
