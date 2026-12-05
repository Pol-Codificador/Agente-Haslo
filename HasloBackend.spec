from pathlib import Path
from PyInstaller.utils.hooks import collect_data_files

root = Path(SPECPATH)
datas = []
for name in ["dashboard.html", "admin.css", "admin.js", "keys.js"]:
    datas.append((str(root / "agent_core" / name), "agent_core"))
datas += [(str(root / "assets"), "assets")]
datas += [(str(root / "tools" / "cloudflared.exe"), "tools")]
datas += collect_data_files("googleapiclient") + collect_data_files("tzdata")
a = Analysis(
    [str(root / "desktop_backend.py")], pathex=[str(root)],
    binaries=[], datas=datas,
    hiddenimports=["uvicorn.logging", "uvicorn.loops.auto", "uvicorn.protocols.http.auto",
                   "uvicorn.protocols.websockets.auto", "uvicorn.lifespan.on",
                   "docx", "pptx", "openpyxl", "fpdf", "win32timezone"],
    excludes=["PySide6", "PyQt5", "PyQt6"], noarchive=False,
)
pyz = PYZ(a.pure)
exe = EXE(pyz, a.scripts, [], exclude_binaries=True, name="HasloBackend",
          debug=False, strip=False, upx=False, console=False)
coll = COLLECT(exe, a.binaries, a.datas, strip=False, upx=False, name="HasloBackend")
