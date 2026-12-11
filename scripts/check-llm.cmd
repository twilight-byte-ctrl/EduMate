@echo off
rem Wrapper for check-llm.ps1 that bypasses the PowerShell execution policy.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0check-llm.ps1" %*
exit /b %ERRORLEVEL%