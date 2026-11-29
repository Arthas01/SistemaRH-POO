@echo off
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0run-tui.ps1"
if %errorlevel% neq 0 (
    pause
    exit /b %errorlevel%
)
