@echo off
setlocal
set "TWF_KNIGHT_VULKAN=1"
if "%~1"=="" (
    call "%~dp0Play-Knight-Range.cmd" --demo
) else (
    call "%~dp0Play-Knight-Range.cmd" "%~1"
)
exit /b %errorlevel%
