@echo off
cd /d "%~dp0"
set ARGS=libraries\net\neoforged\neoforge\@NEOFORGE@\win_args.txt
if not exist "%ARGS%" (
  echo Lancez d'abord installer.bat
  pause
  exit /b 1
)
java @user_jvm_args.txt @%ARGS% nogui %*
pause
