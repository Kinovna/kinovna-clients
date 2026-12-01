@echo off
rem Kinovna desktop: build and run.
rem   desktop.bat          builds the debug version (only on changes) and runs it
rem   desktop.bat build    builds the Windows installer (NSIS) and opens its folder
rem   desktop.bat dev      development mode (web Vite dev server + app)
setlocal
chcp 65001 >nul
set "CLIENTS=%~dp0..\.."
set "TAURI=%~dp0..\src-tauri"
set "MODE=%~1"
if "%MODE%"=="" set "MODE=run"

pushd "%CLIENTS%" || exit /b 1

echo [1/3] Dependencies...
call pnpm install --silent || goto :fail

if not exist "%TAURI%\mpv\mpv.exe" (
    echo [2/3] Stahuji mpv a uosc...
    call pnpm --filter desktop fetch-mpv || goto :fail
) else (
    echo [2/3] mpv is ready.
)

if /i "%MODE%"=="run" goto :run
if /i "%MODE%"=="build" goto :build
if /i "%MODE%"=="dev" goto :dev
echo Unknown mode "%MODE%". Use: desktop.bat [run^|build^|dev]
goto :fail

:run
echo [3/3] Sestavuji debug verzi...
call pnpm --filter desktop tauri build --debug --no-bundle || goto :fail
start "" "%TAURI%\target\debug\kinovna-desktop.exe"
goto :done

:build
echo [3/3] Building the installer (release, the first build takes a few minutes)...
call pnpm --filter desktop build || goto :fail
explorer "%TAURI%\target\release\bundle\nsis"
goto :done

:dev
echo [3/3] Development mode (Ctrl+C to quit)...
call pnpm --filter desktop dev || goto :fail
goto :done

:fail
popd
echo.
echo Failed, see the output above.
pause
exit /b 1

:done
popd
exit /b 0
