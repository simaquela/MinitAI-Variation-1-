@echo off
rem ============================================================
rem  MinitAI - start the server (double-click this file)
rem  1. checks Java, config.txt and the port
rem  2. compiles the Java source into minitai\out
rem  3. starts the web server + console menu, and opens the browser
rem ============================================================
setlocal EnableExtensions
chcp 65001 >nul
title MinitAI server
cd /d "%~dp0minitai" || (echo Cannot find the minitai folder next to this file. & pause & exit /b 1)

rem ---- Java ----
where javac >nul 2>&1
if errorlevel 1 (
  echo [X] javac was not found. Install a JDK ^(17 or newer^) and make sure it is on PATH.
  pause
  exit /b 1
)

rem ---- config.txt (the ILMU API key lives here; it is never committed) ----
if not exist config.txt (
  copy /y config.example.txt config.txt >nul
  echo [!] config.txt was missing, so a copy of config.example.txt was made.
  echo     Put your key after ILMU_API_KEY= in minitai\config.txt for live ILMU AI.
  echo     Without a key MinitAI still runs, with the offline fallback.
  echo.
)

rem ---- port from config.txt (default 8090) ----
set "PORT=8090"
for /f "tokens=2 delims==" %%p in ('findstr /b /c:"SERVER_PORT=" config.txt') do set "PORT=%%p"
set "PORT=%PORT: =%"

rem ---- is the port already taken? ----
set "BUSY_PID="
for /f "tokens=5" %%a in ('netstat -ano ^| findstr /r /c:":%PORT% .*LISTENING"') do set "BUSY_PID=%%a"
if defined BUSY_PID (
  set "BUSY_NAME=unknown program"
  for /f "tokens=1 delims=," %%n in ('tasklist /fi "PID eq %BUSY_PID%" /fo csv /nh') do set "BUSY_NAME=%%~n"
  call :portBusy
  if errorlevel 1 exit /b 1
)

rem ---- compile ----
echo Compiling MinitAI...
if not exist out mkdir out
javac -encoding UTF-8 -d out -sourcepath src src\minitai\server\AppServer.java
if errorlevel 1 (
  echo [X] Compilation failed - see the errors above.
  pause
  exit /b 1
)

rem ---- open the browser a few seconds after the server starts ----
start "" /b cmd /c "timeout /t 3 /nobreak >nul & start http://localhost:%PORT%"

echo Starting MinitAI on http://localhost:%PORT%  (type 0 in the menu, or close this window, to stop)
echo.
java -cp out minitai.server.AppServer
echo.
echo MinitAI has stopped.
pause
exit /b 0

:portBusy
echo [!] Port %PORT% is already in use by %BUSY_NAME% ^(PID %BUSY_PID%^).
if /i "%BUSY_NAME%"=="java.exe" echo     It is probably MinitAI already running in another window.
choice /c YN /m "Stop %BUSY_NAME% so MinitAI can use the port"
if errorlevel 2 (
  echo Nothing was stopped. Close that program, then run this file again.
  pause
  exit /b 1
)
taskkill /pid %BUSY_PID% /f >nul 2>&1
if errorlevel 1 (
  echo [X] Could not stop it. Close it yourself and run this file again.
  pause
  exit /b 1
)
echo Stopped. Continuing...
timeout /t 1 /nobreak >nul
exit /b 0
