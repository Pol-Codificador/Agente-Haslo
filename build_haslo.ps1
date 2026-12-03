$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot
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
$Destination = "$Root\dist\Haslo"
New-Item -ItemType Directory -Path $Destination -Force | Out-Null
Copy-Item -LiteralPath "$Root\build\haslo\Haslo.exe" -Destination "$Destination\Haslo.exe" -Force
& "$Qt\bin\windeployqt.exe" --no-translations --no-system-d3d-compiler "$Destination\Haslo.exe"
if ($LASTEXITCODE) { throw "Falló el despliegue Qt" }
New-Item -ItemType Directory -Path "$Destination\backend" -Force | Out-Null
Get-ChildItem -LiteralPath "$Root\dist\HasloBackend" | Copy-Item -Destination "$Destination\backend" -Recurse -Force
Write-Host "Haslo compilado en $Destination"
