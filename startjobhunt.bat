@echo off
setlocal EnableDelayedExpansion

set "ROOT=%~dp0"
if "%ROOT:~-1%"=="\" set "ROOT=%ROOT:~0,-1%"
set "LOGS_DIR=%ROOT%\logs"
set "PIDS_FILE=%ROOT%\.service-pids.json"

if not exist "%LOGS_DIR%" mkdir "%LOGS_DIR%"

echo Checking and starting AI Job Hunter core services...

set "STARTED_ANY=0"

for %%S in (
    "job-scraper-service|8081|job-scraper-service\target\job-scraper-service-1.0.0-SNAPSHOT.jar"
    "api-gateway|8090|api-gateway\target\api-gateway-1.0.0-SNAPSHOT.jar"
) do (
    for /f "tokens=1,2,3 delims=|" %%A in ("%%~S") do (
        set "SVC_NAME=%%A"
        set "SVC_PORT=%%B"
        set "JAR_REL=%%C"
        set "JAR_PATH=%ROOT%\!JAR_REL!"
        set "ACTIVE_PID="

        for /f "tokens=5" %%P in ('netstat -ano ^| findstr /R /C:":!SVC_PORT! .*LISTENING"') do (
            if not "%%P"=="0" (
                if not defined ACTIVE_PID set "ACTIVE_PID=%%P"
            )
        )

        if defined ACTIVE_PID (
            echo [SKIP] !SVC_NAME! already running on port !SVC_PORT! ^(PID !ACTIVE_PID!^) - ignoring.
        ) else (
            if not exist "!JAR_PATH!" (
                echo [ERROR] Missing JAR: !JAR_PATH!
                echo         Run "mvn clean package" first.
                exit /b 1
            )
            set "TARGET_JAR=!JAR_PATH!"
            set "TARGET_OUT=!LOGS_DIR!\!SVC_NAME!.log"
            set "TARGET_ERR=!LOGS_DIR!\!SVC_NAME!.err.log"
            set "TARGET_WD=%ROOT%"
            powershell -NoProfile -ExecutionPolicy Bypass -Command "$arg = '-jar ' + [char]34 + $env:TARGET_JAR + [char]34; Start-Process -FilePath 'java' -ArgumentList $arg -WorkingDirectory $env:TARGET_WD -RedirectStandardOutput $env:TARGET_OUT -RedirectStandardError $env:TARGET_ERR -WindowStyle Hidden"
            if errorlevel 1 (
                echo [ERROR] Failed to launch !SVC_NAME!.
                exit /b 1
            )
            set "STARTED_ANY=1"
            echo [START] Launching !SVC_NAME! on port !SVC_PORT!...
        )
    )
)

if "!STARTED_ANY!"=="1" (
    echo Waiting for service ports to become ready...
    for /L %%I in (1,1,45) do (
        set "MISSING=0"
        for %%P in (8081 8090) do (
            netstat -ano | findstr /R /C:":%%P .*LISTENING" >nul
            if errorlevel 1 set "MISSING=1"
        )
        if "!MISSING!"=="0" goto :write_pids
        powershell -NoProfile -Command "Start-Sleep -Seconds 1" >nul 2>&1
    )
    echo [WARN] Some services are still starting. Check logs in "%LOGS_DIR%" if needed.
)

:write_pids
set "FIRST_JSON=1"
> "%PIDS_FILE%" echo [
for %%S in (
    "job-scraper-service|8081"
    "api-gateway|8090"
) do (
    for /f "tokens=1,2 delims=|" %%A in ("%%~S") do (
        set "SVC_NAME=%%A"
        set "SVC_PORT=%%B"
        set "LISTEN_PID="
        for /f "tokens=5" %%P in ('netstat -ano ^| findstr /R /C:":!SVC_PORT! .*LISTENING"') do (
            if not "%%P"=="0" (
                if not defined LISTEN_PID set "LISTEN_PID=%%P"
            )
        )
        if defined LISTEN_PID (
            if "!FIRST_JSON!"=="1" (
                set "FIRST_JSON=0"
                >> "%PIDS_FILE%" echo   {"Name":"!SVC_NAME!","Port":!SVC_PORT!,"Pid":!LISTEN_PID!}
            ) else (
                >> "%PIDS_FILE%" echo   ,{"Name":"!SVC_NAME!","Port":!SVC_PORT!,"Pid":!LISTEN_PID!}
            )
        )
    )
)
>> "%PIDS_FILE%" echo ]

echo.
echo AI Job Hunter is running. UI available at http://localhost:8090
exit /b 0
