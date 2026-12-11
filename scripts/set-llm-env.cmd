@echo off
rem Wrapper for set-llm-env.ps1 that bypasses the PowerShell execution policy.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0set-llm-env.ps1" %*
exit /b %ERRORLEVEL%