"""Sincronización por espera HTTP: compatible con enlaces temporales y sin mensajes duplicados."""
import asyncio
import hashlib
import json
from pathlib import Path
from fastapi import APIRouter, Depends, HTTPException, Request, Query
from fastapi.responses import FileResponse
from PIL import Image
from agent_core.mobile_auth import require_local_or_mobile
from agent_core.config import TEMP_DIR

router = APIRouter(prefix="/api", dependencies=[Depends(require_local_or_mobile)])


def revision():
    from agent_core.chats import connection, _busy, _lock
    from agent_core.notifications import list_notifications
    with _lock, connection() as conn:
        data = [
            [tuple(row) for row in conn.execute("SELECT id,title,updated,project_id FROM chats ORDER BY id")],
            [tuple(row) for row in conn.execute("SELECT id,title,folder_path FROM projects ORDER BY id")],
            tuple(conn.execute("SELECT COUNT(*),MAX(id),SUM(LENGTH(content)) FROM chat_messages").fetchone()),
            sorted(_busy), list_notifications()["notifications"],
        ]
    return hashlib.sha256(json.dumps(data, sort_keys=True).encode()).hexdigest()


@router.get("/sync")
async def await_changes(request: Request, after: str = Query(default="", max_length=64), wait: float = Query(default=25, ge=0, le=25)):
    deadline = asyncio.get_running_loop().time() + wait
    while True:
        current = await asyncio.to_thread(revision)
        if current != after or asyncio.get_running_loop().time() >= deadline:
            require_local_or_mobile(request)
            return {"revision": current}
        if await request.is_disconnected():
            return {"revision": current}
        await asyncio.sleep(.35)


@router.get("/chat-image")
def chat_image(path: str):
    from agent_core.mobile_files import resolve_safe_path
    from agent_core.security import is_secret_path
    target = Path(path).resolve()
    if is_secret_path(str(target)):
        raise HTTPException(403, "Archivo protegido")
    if not target.is_relative_to(TEMP_DIR.resolve()):
        target = resolve_safe_path(path)
    if not target.is_file():
        raise HTTPException(404, "La imagen ya no está disponible")
    if target.stat().st_size > 20 * 1024 * 1024:
        raise HTTPException(413, "Imagen demasiado grande para previsualizar")
    try:
        with Image.open(target) as image:
            if image.width * image.height > 40000000 or image.format not in ("PNG", "JPEG", "WEBP", "GIF", "BMP"):
                raise ValueError()
            media_type = Image.MIME.get(image.format, "image/png")
            image.verify()
    except Exception:
        raise HTTPException(400, "El archivo no es una imagen compatible")
    return FileResponse(target, media_type=media_type, headers={"Cache-Control": "no-store"})
