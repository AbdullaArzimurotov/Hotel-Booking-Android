@echo off
setlocal
set "PSHOST=%USERPROFILE%\.cache\codex-runtimes\codex-primary-runtime\dependencies\native\powershell\pwsh.exe"
if not exist "%PSHOST%" set "PSHOST=pwsh.exe"
"%PSHOST%" -NoProfile -File "%~dp0Start-Aura.ps1"
if errorlevel 1 pause
