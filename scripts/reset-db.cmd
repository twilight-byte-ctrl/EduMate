@echo off
rem 双击即可重置 H2 演示数据库（绕过本机脚本执行策略）
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0reset-db.ps1" %*
echo.
pause