"""Autenticación y puente móvil seguro para Haslo Android."""

from __future__ import annotations

import hashlib
import io
import json
import secrets
import socket
import threading
import time
import uuid
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from fastapi import APIRouter, Depends, File, Form, HTTPException, Request, UploadFile
from fastapi.responses import Response
from pydantic import BaseModel, Field

from agent_core.admin import require_local
from agent_core.config import TEMP_DIR, get_env
from agent_core.memory_vault import _get_connection

router = APIRouter(prefix="/api/mobile", tags=["mobile"])

_LOCK = threading.Lock()
_PAIR_TTL_SECONDS = 300
_PAIR_CODES: dict[str, dict[str, Any]] = {}
_ALLOWED_AUDIO_EXTS = {".ogg", ".m4a", ".mp3", ".wav", ".aac", ".3gp", ".webm"}
_MAX_AUDIO_BYTES = 20 * 1024 * 1024


def _hash_token(raw_token: str) -> str:
    return hashlib.sha256(raw_token.encode("utf-8")).hexdigest()


@contextmanager
def _device_db():
    conn = _get_connection()
    try:
        with conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS mobile_devices (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    token_hash TEXT UNIQUE NOT NULL,
                    created_at TEXT NOT NULL,
                    last_seen TEXT NOT NULL
                )
                """
            )
            yield conn
    finally:
        conn.close()


def _extract_bearer(request: Request) -> str:
    auth = (request.headers.get("authorization") or "").strip()
    if not auth.lower().startswith("bearer "):
        return ""
    return auth[7:].strip()


def is_valid_mobile_token(raw_token: str) -> dict[str, Any] | None:
    if not raw_token or len(raw_token) < 16:
        return None
    digest = _hash_token(raw_token)
    now = datetime.now(timezone.utc).isoformat()
    with _LOCK, _device_db() as conn:
        row = conn.execute(
            "SELECT id, name, created_at FROM mobile_devices WHERE token_hash = ?",
            (digest,),
        ).fetchone()
        if not row:
            return None
        conn.execute(
            "UPDATE mobile_devices SET last_seen = ? WHERE id = ?",
            (now, row["id"]),
        )
        return {"id": row["id"], "name": row["name"], "created_at": row["created_at"]}


def require_local_or_mobile(request: Request) -> None:
    """Permite acceso local (Qt/localhost) o dispositivo móvil emparejado con Bearer Token."""
    token = _extract_bearer(request)
    if token:
        if is_valid_mobile_token(token):
            return
        raise HTTPException(status_code=401, detail="Token móvil inválido o revocado.")
    require_local(request)


def app_access_guard(request: Request) -> None:
    """Guardia global de FastAPI: local, móvil autenticado o canje de código de emparejamiento."""
    if request.method == "POST" and request.url.path == "/api/mobile/pair/complete":
        return
    require_local_or_mobile(request)


def detect_network_urls(port: int) -> list[str]:
    """Detecta direcciones IPv4 locales y Tailscale alcanzables desde el teléfono."""
    found: list[str] = []
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = info[4][0]
            if ip and not ip.startswith("127.") and ip not in found:
                found.append(ip)
    except OSError:
        pass
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.connect(("8.8.8.8", 80))
            primary = sock.getsockname()[0]
            if primary and not primary.startswith("127.") and primary not in found:
                found.insert(0, primary)
    except OSError:
        pass
    tailscale = [ip for ip in found if ip.startswith("100.")]
    others = [ip for ip in found if not ip.startswith("100.")]
    ordered = [*tailscale, *others]
    return [f"http://{ip}:{port}" for ip in ordered] or [f"http://127.0.0.1:{port}"]


def _prune_expired_codes() -> None:
    now = time.time()
    expired = [code for code, meta in _PAIR_CODES.items() if meta["expires_at"] <= now]
    for code in expired:
        _PAIR_CODES.pop(code, None)


class PairCompleteRequest(BaseModel):
    pair_code: str = Field(..., min_length=4, max_length=32)
    device_name: str = Field(default="Haslo Android", min_length=1, max_length=80)


@router.post("/pair/start", dependencies=[Depends(require_local)])
def start_mobile_pairing() -> dict[str, Any]:
    """Genera un código de vinculación de un solo uso y el payload QR para Haslo Android."""
    port = int(get_env("AGENT_PORT", "8000") or "8000")
    from agent_core.mobile_tunnel import tunnel
    public_url = tunnel.status()["url"]
    urls = [public_url] if public_url else detect_network_urls(port)
    code = "HSL-" + secrets.token_hex(8).upper()
    expires_at = time.time() + _PAIR_TTL_SECONDS
    payload = {"app": "Haslo", "pair_code": code, "urls": urls, "url": urls[0]}
    with _LOCK:
        _prune_expired_codes()
        _PAIR_CODES.clear()
        _PAIR_CODES[code] = {"expires_at": expires_at, "payload": payload}
    return {
        "pair_code": code,
        "expires_in": _PAIR_TTL_SECONDS,
        "suggested_urls": urls,
        "qr_payload": json.dumps(payload, ensure_ascii=False),
    }


@router.get("/pair/qr", dependencies=[Depends(require_local)])
def get_mobile_pairing_qr() -> Response:
    """Devuelve en PNG el último QR de emparejamiento móvil vigente."""
    try:
        import qrcode
    except ImportError as exc:
        raise HTTPException(status_code=503, detail="Paquete qrcode no instalado; usa el código textual.") from exc

    with _LOCK:
        _prune_expired_codes()
        if not _PAIR_CODES:
            raise HTTPException(status_code=404, detail="No hay un código de emparejamiento activo.")
        latest = max(_PAIR_CODES.values(), key=lambda item: item["expires_at"])
        qr_text = json.dumps(latest["payload"], ensure_ascii=False)
    output = io.BytesIO()
    qrcode.make(qr_text).save(output, format="PNG")
    return Response(output.getvalue(), media_type="image/png", headers={"Cache-Control": "no-store"})


@router.post("/pair/complete")
def complete_mobile_pairing(payload: PairCompleteRequest) -> dict[str, Any]:
    """Canjea un código temporal por un Bearer Token persistente para el dispositivo."""
    normalized_code = payload.pair_code.strip().upper()
    with _LOCK:
        _prune_expired_codes()
        entry = _PAIR_CODES.pop(normalized_code, None)
    if not entry:
        raise HTTPException(status_code=401, detail="Código de vinculación inválido o expirado.")

    device_id = uuid.uuid4().hex[:12]
    raw_token = secrets.token_urlsafe(32)
    now = datetime.now(timezone.utc).isoformat()
    clean_name = payload.device_name.strip()[:80] or "Haslo Android"
    with _LOCK, _device_db() as conn:
        conn.execute(
            "INSERT INTO mobile_devices(id, name, token_hash, created_at, last_seen) VALUES (?, ?, ?, ?, ?)",
            (device_id, clean_name, _hash_token(raw_token), now, now),
        )
    return {
        "device_id": device_id,
        "device_name": clean_name,
        "token": raw_token,
        "server_name": "Haslo",
    }


@router.get("/devices", dependencies=[Depends(require_local)])
def list_mobile_devices() -> dict[str, Any]:
    """Lista los teléfonos emparejados sin exponer hashes ni secretos."""
    with _LOCK, _device_db() as conn:
        rows = conn.execute(
            "SELECT id, name, created_at, last_seen FROM mobile_devices ORDER BY last_seen DESC"
        ).fetchall()
    return {"devices": [dict(row) for row in rows]}


@router.delete("/devices/{device_id}", dependencies=[Depends(require_local)])
def revoke_mobile_device(device_id: str) -> dict[str, Any]:
    """Revoca inmediatamente el acceso de un dispositivo móvil emparejado."""
    with _LOCK, _device_db() as conn:
        result = conn.execute("DELETE FROM mobile_devices WHERE id = ?", (device_id,))
    if not result.rowcount:
        raise HTTPException(status_code=404, detail="Dispositivo no encontrado.")
    return {"revoked": True, "device_id": device_id}


@router.get("/ping", dependencies=[Depends(require_local_or_mobile)])
def mobile_ping(request: Request) -> dict[str, Any]:
    """Comprueba conectividad y estado de autenticación desde la app móvil."""
    token = _extract_bearer(request)
    device = is_valid_mobile_token(token) if token else None
    return {
        "ok": True,
        "app": "Haslo",
        "authenticated": bool(device),
        "device_name": device["name"] if device else "local",
        "server_time": datetime.now(timezone.utc).isoformat(),
    }


@router.post("/disconnect", dependencies=[Depends(require_local_or_mobile)])
def disconnect_mobile(request: Request):
    """Cada teléfono solo puede revocar su propio token."""
    raw = _extract_bearer(request)
    if not raw:
        raise HTTPException(401, "Se requiere el token del teléfono.")
    with _LOCK, _device_db() as conn:
        conn.execute("DELETE FROM mobile_devices WHERE token_hash = ?", (_hash_token(raw),))
    return {"disconnected": True}


@router.post("/audio", dependencies=[Depends(require_local_or_mobile)])
async def mobile_audio_upload(
    audio: UploadFile = File(...),
    chat_id: str | None = Form(default=None),
) -> dict[str, Any]:
    """Recibe una nota de voz grabada desde Haslo Android y la procesa con el agente."""
    from agent_core.chats import begin_turn, end_turn
    from agent_core.server import agent, prepare_managed_chat

    suffix = Path(audio.filename or "voice.m4a").suffix.lower()
    if suffix not in _ALLOWED_AUDIO_EXTS:
        raise HTTPException(status_code=400, detail=f"Formato de audio no admitido: {suffix}")

    data = await audio.read(_MAX_AUDIO_BYTES + 1)
    if not data:
        raise HTTPException(status_code=400, detail="El archivo de audio está vacío.")
    if len(data) > _MAX_AUDIO_BYTES:
        raise HTTPException(status_code=413, detail="El audio supera el límite de 20 MB.")

    TEMP_DIR.mkdir(parents=True, exist_ok=True)
    temp_path = TEMP_DIR / f"mobile_audio_{uuid.uuid4().hex}{suffix}"
    temp_path.write_bytes(data)

    sender = "mobile"
    if chat_id:
        sender = prepare_managed_chat(chat_id, "[Nota de voz desde Haslo Móvil]")
    try:
        result = agent.process_audio(audio_path=str(temp_path), sender=sender, source="mobile")
        if chat_id:
            end_turn(chat_id, result)
            result["chat_id"] = chat_id
        return result
    finally:
        temp_path.unlink(missing_ok=True)
