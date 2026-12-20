@echo off
rem Starts the backend, customer app and admin panel (each in its own window) via run.ps1.
rem The backend uses the "dev" profile (in-memory H2) unless SPRING_PROFILES_ACTIVE is set.
echo ========================================
echo    GigFinder - Startup Script
echo ========================================
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0run.ps1"
