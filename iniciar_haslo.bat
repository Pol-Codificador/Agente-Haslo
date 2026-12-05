@echo off
cd /d "%~dp0"
if exist "dist\Haslo-Mobile\Haslo.exe" (
    start "" "dist\Haslo-Mobile\Haslo.exe"
) else (
    echo Ejecuta build_haslo.ps1 para generar Haslo.
    pause
)
