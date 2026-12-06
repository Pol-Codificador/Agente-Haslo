"""Bus de eventos y observadores mediante el patrón Observer."""

from __future__ import annotations

import threading
from abc import ABC, abstractmethod
from contextlib import closing
from pathlib import Path
from typing import Any, Callable

from agent_core.config import append_backend_log
from agent_core.memory_vault import _DB_LOCK, _get_connection
from agent_core.notifications import publish_notification


class AutomationObserver(ABC):
    """Interfaz Observer para reaccionar a eventos del motor de rutinas."""

    @abstractmethod
    def update(self, event_type: str, payload: dict[str, Any]) -> None:
        """Procesa un evento emitido por `AutomationEventBus`."""


class AutomationEventBus:
    """Subject/EventBus thread-safe para desacoplar notificaciones y auditoría."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._observers: list[AutomationObserver | Callable[[str, dict[str, Any]], None]] = []

    def subscribe(self, observer: AutomationObserver | Callable[[str, dict[str, Any]], None]) -> None:
        with self._lock:
            if observer not in self._observers:
                self._observers.append(observer)

    def unsubscribe(self, observer: AutomationObserver | Callable[[str, dict[str, Any]], None]) -> None:
        with self._lock:
            self._observers = [obs for obs in self._observers if obs is not observer]

    def notify(self, event_type: str, payload: dict[str, Any]) -> None:
        with self._lock:
            snapshot = list(self._observers)
        for observer in snapshot:
            try:
                if isinstance(observer, AutomationObserver):
                    observer.update(event_type, payload)
                else:
                    observer(event_type, payload)
            except Exception as exc:
                append_backend_log(f"[ProactiveRoutines][Observer] Error en {observer}: {exc}")


class NotificationCenterObserver(AutomationObserver):
    """Publica avisos enriquecidos con metadata en `agent_core/notifications.py`."""

    def update(self, event_type: str, payload: dict[str, Any]) -> None:
        if event_type != "task_prepared":
            return

        course = str(payload.get("course") or "Universidad")
        title = str(payload.get("title") or "Nueva tarea")
        due_at = str(payload.get("due_at") or "Sin fecha límite")
        source = str(payload.get("source") or "academico").upper()
        workspace_dir = str(payload.get("workspace_dir") or "")
        plan_path = str(payload.get("plan_path") or "")
        files = list(payload.get("files") or [])

        msg_lines = [
            f"📚 *Piloto Académico ({source}): {title}*",
            f"Curso: {course}",
            f"Entrega: {due_at}",
        ]
        if plan_path:
            msg_lines.append(f"Plan listo: `{Path(plan_path).name}`")
        if files:
            msg_lines.append(f"Adjuntos descargados: {len(files)}")

        attach_files = [f for f in ([plan_path] + files) if f]
        metadata = {
            "type": "proactive_routine",
            "action": "prepare_workspace",
            "task_id": payload.get("task_id"),
            "source": payload.get("source", ""),
            "course": course,
            "title": title,
            "due_at": due_at,
            "workspace_dir": workspace_dir,
            "plan_path": plan_path,
            "files": files,
        }
        publish_notification("\n".join(msg_lines), files=attach_files, metadata=metadata)


class AuditLogObserver(AutomationObserver):
    """Registra cada corrida del motor en la tabla SQLite `routine_runs`."""

    def __init__(self, db_path: Path | None = None) -> None:
        self.db_path = db_path

    def update(self, event_type: str, payload: dict[str, Any]) -> None:
        if event_type != "routine_run_finished":
            return

        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS routine_runs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    routine_name TEXT NOT NULL,
                    status TEXT NOT NULL,
                    new_tasks_count INTEGER NOT NULL,
                    summary TEXT NOT NULL,
                    started_at TEXT NOT NULL,
                    finished_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                INSERT INTO routine_runs (
                    routine_name, status, new_tasks_count, summary, started_at, finished_at
                ) VALUES (?, ?, ?, ?, ?, ?)
                """,
                (
                    str(payload.get("routine_name") or "academic_pilot"),
                    str(payload.get("status") or "ok"),
                    int(payload.get("new_tasks_count") or 0),
                    str(payload.get("summary") or ""),
                    str(payload.get("started_at") or ""),
                    str(payload.get("finished_at") or ""),
                ),
            )
