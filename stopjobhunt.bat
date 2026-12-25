@echo off
setlocal EnableDelayedExpansion

set "ROOT=%~dp0"
if "%ROOT:~-1%"=="\" set "ROOT=%ROOT:~0,-1%"
set "PIDS_FILE=%ROOT%\.service-pids.json"

echo Stopping AI Job Hunter API services...

for %%S in (
    "api-gateway:8090"
    "job-scraper-service:8081"
) do (
    for /f "tokens=1,2 delims=:" %%A in ("%%~S") do (
        set "SVC_NAME=%%A"
        set "SVC_PORT=%%B"
        set "FOUND=0"
        set "KILLED_PIDS= "
        for /f "tokens=5" %%P in ('netstat -ano ^| findstr /R /C:":!SVC_PORT! .*LISTENING"') do (
            if not "%%P"=="0" (
                echo !KILLED_PIDS! | findstr /C:" %%P " >nul
                if errorlevel 1 (
                    set "KILLED_PIDS=!KILLED_PIDS!%%P "
                    set "FOUND=1"
                    echo [STOP] Stopping !SVC_NAME! on port !SVC_PORT! ^(PID %%P^)...
                    taskkill /F /T /PID %%P >nul 2>&1
                )
            )
        )
        if "!FOUND!"=="0" (
            echo [OK] !SVC_NAME! on port !SVC_PORT! is not running.
        )
    )
)

if exist "%PIDS_FILE%" del /f /q "%PIDS_FILE%" >nul 2>&1
echo All AI Job Hunter API services stopped.
exit /b 0
