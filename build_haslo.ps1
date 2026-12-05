$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot
$Tools = Join-Path $Root "tools"
New-Item -ItemType Directory -Path $Tools -Force | Out-Null
$Cloudflared = Join-Path $Tools "cloudflared.exe"
$ExpectedHash = "d0e5ea55d46d0d28e5b55029f5a960b08751594634eb75e43652aeeb0082bcba"
if (!(Test-Path -LiteralPath $Cloudflared) -or (Get-FileHash -LiteralPath $Cloudflared -Algorithm SHA256).Hash -ne $ExpectedHash) {
    Invoke-WebRequest -Uri "https://github.com/cloudflare/cloudflared/releases/download/2026.12.0/cloudflared-windows-amd64.exe" -OutFile "$Cloudflared.download"
    if ((Get-FileHash -LiteralPath "$Cloudflared.download" -Algorithm SHA256).Hash -ne $ExpectedHash) { throw "El componente de conexión no pasó la verificación SHA256" }
    Move-Item -LiteralPath "$Cloudflared.download" -Destination $Cloudflared -Force
}
$Qt = "C:\Qt\6.12.0\mingw_64"
$env:PATH = "$Qt\bin;C:\Qt\Tools\mingw1310_64\bin;C:\Qt\Tools\Ninja;$env:PATH"
& cmake -S $Root -B "$Root\build\haslo" -G Ninja "-DCMAKE_PREFIX_PATH=$Qt" "-DCMAKE_CXX_COMPILER=C:/Qt/Tools/mingw1310_64/bin/g++.exe" "-DCMAKE_MAKE_PROGRAM=C:/Qt/Tools/Ninja/ninja.exe"
if ($LASTEXITCODE) { throw "Falló CMake" }
& cmake --build "$Root\build\haslo"
if ($LASTEXITCODE) { throw "Falló la compilación" }
& ctest --test-dir "$Root\build\haslo" --output-on-failure
if ($LASTEXITCODE) { throw "Fallaron las pruebas Qt" }
& "$Root\.venv\Scripts\python.exe" -m PyInstaller --noconfirm "$Root\HasloBackend.spec"
if ($LASTEXITCODE) { throw "Falló el backend" }
$Destination = "$Root\dist\Haslo-Mobile"
New-Item -ItemType Directory -Path $Destination -Force | Out-Null
Copy-Item -LiteralPath "$Root\build\haslo\Haslo.exe" -Destination "$Destination\Haslo.exe" -Force
& "$Qt\bin\windeployqt.exe" --no-translations --no-system-d3d-compiler "$Destination\Haslo.exe"
if ($LASTEXITCODE) { throw "Falló el despliegue Qt" }
New-Item -ItemType Directory -Path "$Destination\backend" -Force | Out-Null
Get-ChildItem -LiteralPath "$Root\dist\HasloBackend" | Copy-Item -Destination "$Destination\backend" -Recurse -Force
Write-Host "Haslo compilado en $Destination"
