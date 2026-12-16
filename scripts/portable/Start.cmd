@echo off
setlocal
chcp 65001 >nul
pushd "%~dp0" || exit /b 1
title Text2SQL Agent
"runtime\java\bin\java.exe" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp "lib\launcher.jar;lib\jdbc.jar" Portable %*
set "RC=%ERRORLEVEL%"
popd
if not "%RC%"=="0" pause
exit /b %RC%
