"""Proxy seguro de archivos locales de la laptop para Haslo Android."""

from __future__ import annotations

import shutil
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field

from agent_core.config import BASE_DIR
from agent_core.mobile_auth import require_local_or_mobile

router = APIRouter(
    prefix="/api/mobile/files",
    tags=["mobile-files"],
    dependencies=[Depends(require_local_or_mobile)],
)

_MAX_DOWNLOAD_BYTES = 50 * 1024 * 1024
_MAX_UPLOAD_BYTES = 30 * 1024 * 1024
_MAX_TEXT_BYTES = 512 * 1024

_BLOCKED_NAMES = {
    ".env",
    ".provider_keys.json",
    "credentials.json",
    "token.json",
    "google_connection.json",
    "auth_info_baileys",
    ".git",
}
_BLOCKED_EXTS = {".key", ".pem", ".pfx", ".p12", ".jks", ".keystore"}


def allowed_roots() -> list[dict[str, Any]]:
    """Carpetas autorizadas para lectura, descarga y carga desde el teléfono."""
    candidates = [
        ("projects", "Proyectos Haslo", BASE_DIR / "generated_projects"),
        ("desktop", "Escritorio", Path.home() / "Desktop"),
        ("documents", "Documentos", Path.home() / "Documents"),
        ("downloads", "Descargas", Path.home() / "Downloads"),
    ]
    roots: list[dict[str, Any]] = []
    for key, label, folder in candidates:
        resolved = folder.resolve()
        roots.append(
            {
                "id": key,
                "label": label,
                "path": str(resolved),
                "exists": resolved.is_dir(),
            }
        )
    return roots


def _is_blocked(target: Path) -> bool:
    for part in target.parts:
        low = part.lower()
        if low in _BLOCKED_NAMES or low.startswith(".env."):
            return True
    return target.suffix.lower() in _BLOCKED_EXTS


def resolve_safe_path(raw_path: str) -> Path:
    """Garantiza que la ruta quede estrictamente dentro de una carpeta permitida."""
    if not raw_path or not raw_path.strip():
        raise HTTPException(status_code=400, detail="Indica una ruta válida.")
    try:
        target = Path(raw_path).expanduser().resolve()
    except (OSError, ValueError) as exc:
        raise HTTPException(status_code=400, detail="Ruta inválida.") from exc

    if _is_blocked(target):
        raise HTTPException(status_code=403, detail="Archivo protegido por seguridad.")

    valid_parents = [Path(item["path"]).resolve() for item in allowed_roots()]
    if not any(target == root or root in target.parents for root in valid_parents):
        raise HTTPException(status_code=403, detail="Ruta fuera de las carpetas permitidas.")
    return target


def _serialize_entry(entry: Path) -> dict[str, Any]:
    stat = entry.stat()
    return {
        "name": entry.name,
        "path": str(entry.resolve()),
        "is_dir": entry.is_dir(),
        "size_bytes": 0 if entry.is_dir() else stat.st_size,
        "extension": "" if entry.is_dir() else entry.suffix.lower(),
        "modified_at": datetime.fromtimestamp(stat.st_mtime, tz=timezone.utc).isoformat(),
    }


class FileWriteRequest(BaseModel):
    path: str = Field(..., min_length=1, max_length=1000)
    content: str = Field(..., max_length=_MAX_TEXT_BYTES)


@router.get("/roots")
def list_file_roots() -> dict[str, Any]:
    return {"roots": allowed_roots()}


@router.get("/list")
def list_directory(path: str) -> dict[str, Any]:
    target = resolve_safe_path(path)
    if not target.exists() or not target.is_dir():
        raise HTTPException(status_code=404, detail="Carpeta no encontrada.")

    items: list[dict[str, Any]] = []
    for child in target.iterdir():
        if _is_blocked(child):
            continue
        try:
            items.append(_serialize_entry(child))
        except OSError:
            continue

    items.sort(key=lambda item: (not item["is_dir"], item["name"].lower()))
    parent_path = ""
    try:
        resolve_safe_path(str(target.parent))
        parent_path = str(target.parent)
    except HTTPException:
        parent_path = ""

    return {"path": str(target), "parent": parent_path, "items": items[:250]}


@router.get("/download")
def download_file(path: str) -> FileResponse:
    target = resolve_safe_path(path)
    if not target.exists() or not target.is_file():
        raise HTTPException(status_code=404, detail="Archivo no encontrado.")
    if target.stat().st_size > _MAX_DOWNLOAD_BYTES:
        raise HTTPException(status_code=413, detail="El archivo supera el límite de 50 MB.")
    return FileResponse(path=str(target), filename=target.name)


@router.get("/read")
def read_text_file(path: str) -> dict[str, Any]:
    target = resolve_safe_path(path)
    if not target.exists() or not target.is_file():
        raise HTTPException(status_code=404, detail="Archivo no encontrado.")
    if target.stat().st_size > _MAX_TEXT_BYTES:
        raise HTTPException(status_code=413, detail="Archivo demasiado grande para vista de texto.")
    try:
        content = target.read_text(encoding="utf-8")
    except UnicodeDecodeError as exc:
        raise HTTPException(status_code=415, detail="El archivo no es texto UTF-8.") from exc
    return {"path": str(target), "name": target.name, "content": content}


@router.put("/content")
def write_text_file(payload: FileWriteRequest) -> dict[str, Any]:
    target = resolve_safe_path(payload.path)
    if target.exists() and target.is_dir():
        raise HTTPException(status_code=400, detail="La ruta apunta a una carpeta.")
    target.parent.mkdir(parents=True, exist_ok=True)
    backup_path = ""
    if target.exists():
        backup = target.with_name(f"{target.name}.bak")
        shutil.copy2(target, backup)
        backup_path = str(backup)
    target.write_text(payload.content, encoding="utf-8")
    return {"saved": True, "path": str(target), "backup_path": backup_path}


@router.post("/upload")
async def upload_file(
    directory: str = Form(...),
    file: UploadFile = File(...),
) -> dict[str, Any]:
    dest_dir = resolve_safe_path(directory)
    if not dest_dir.exists() or not dest_dir.is_dir():
        raise HTTPException(status_code=404, detail="Carpeta destino no encontrada.")

    safe_name = Path(file.filename or "archivo_movil").name
    target = resolve_safe_path(str(dest_dir / safe_name))
    data = await file.read(_MAX_UPLOAD_BYTES + 1)
    if len(data) > _MAX_UPLOAD_BYTES:
        raise HTTPException(status_code=413, detail="El archivo supera el límite de 30 MB.")
    if target.is_file():
        shutil.copy2(target, target.with_name(target.name + ".bak"))
    target.write_bytes(data)
    return {"uploaded": True, "entry": _serialize_entry(target)}
