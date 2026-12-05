"""Bandeja persistente de avisos de Haslo, compartida con el cliente móvil autenticado."""
from datetime import datetime, timezone
import json
from fastapi import APIRouter, Depends
from agent_core.memory_vault import _get_connection
from agent_core.mobile_auth import require_local_or_mobile

router = APIRouter(prefix="/api/notifications", dependencies=[Depends(require_local_or_mobile)])


def _db():
    conn = _get_connection()
    conn.execute("CREATE TABLE IF NOT EXISTS notifications (id INTEGER PRIMARY KEY AUTOINCREMENT, message TEXT NOT NULL, attachments TEXT NOT NULL, created_at TEXT NOT NULL)")
    return conn


def publish_notification(message, image_path=None, file_path=None, images=None, files=None):
    attachments = [str(p) for p in [image_path, file_path, *(images or []), *(files or [])] if p]
    conn = _db()
    try:
        with conn:
            conn.execute("INSERT INTO notifications(message,attachments,created_at) VALUES (?,?,?)", (message, json.dumps(attachments), datetime.now(timezone.utc).isoformat()))
            conn.execute("DELETE FROM notifications WHERE id NOT IN (SELECT id FROM notifications ORDER BY id DESC LIMIT 200)")
    finally:
        conn.close()
    return True, "Aviso guardado en Haslo Móvil"


@router.get("")
def list_notifications():
    conn = _db()
    try:
        rows = conn.execute("SELECT * FROM notifications ORDER BY id DESC LIMIT 50").fetchall()
        return {"notifications": [{**dict(row), "attachments": json.loads(row["attachments"])} for row in rows]}
    finally:
        conn.close()


@router.delete("/{notification_id}")
def delete_notification(notification_id: int):
    conn = _db()
    try:
        with conn:
            conn.execute("DELETE FROM notifications WHERE id=?", (notification_id,))
    finally:
        conn.close()
    return {"deleted": True}
