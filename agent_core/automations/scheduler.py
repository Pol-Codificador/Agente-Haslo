"""Planificador y motor de rutinas proactivas con persistencia SQLite."""

from __future__ import annotations

import json
import threading
from contextlib import closing
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

from agent_core.automations.commands import (
    DownloadAttachmentsCommand,
    GenerateActionPlanCommand,
    PrepareWorkspaceCommand,
    default_projects_root,
)
from agent_core.automations.models import AcademicTask, RoutineRunResult
from agent_core.automations.observers import (
    AuditLogObserver,
    AutomationEventBus,
    NotificationCenterObserver,
)
from agent_core.automations.sources import (
    ClassroomTaskSource,
    DuticIcalTaskSource,
    TaskSourceStrategy,
)
from agent_core.config import append_backend_log
from agent_core.memory_vault import _DB_LOCK, _get_connection

DEFAULT_ROUTINE_NAME = "academic_pilot"
MAX_TASKS_PER_RUN = 3


class ProactiveRoutineEngine:
    """Orquesta fuentes (Strategy), acciones (Command) y avisos (Observer) en segundo plano."""

    def __init__(
        self,
        sources: list[TaskSourceStrategy] | None = None,
        db_path: Path | None = None,
        projects_root: Path | None = None,
        event_bus: AutomationEventBus | None = None,
        download_cmd: DownloadAttachmentsCommand | None = None,
        plan_cmd: GenerateActionPlanCommand | None = None,
    ) -> None:
        self.db_path = db_path
        self.projects_root = projects_root.resolve() if projects_root else None
        self.sources: list[TaskSourceStrategy] = (
            list(sources)
            if sources is not None
            else [ClassroomTaskSource(), DuticIcalTaskSource()]
        )
        self.download_cmd = download_cmd or DownloadAttachmentsCommand()
        self.plan_cmd = plan_cmd or GenerateActionPlanCommand()

        if event_bus is not None:
            self.event_bus = event_bus
        else:
            self.event_bus = AutomationEventBus()
            self.event_bus.subscribe(NotificationCenterObserver())
            self.event_bus.subscribe(AuditLogObserver(db_path=self.db_path))

        self._run_lock = threading.Lock()
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None
        self._init_tables()

    def _init_tables(self) -> None:
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS routine_config (
                    name TEXT PRIMARY KEY,
                    enabled INTEGER NOT NULL DEFAULT 0,
                    interval_minutes INTEGER NOT NULL DEFAULT 60,
                    days_ahead INTEGER NOT NULL DEFAULT 7,
                    last_run_at TEXT NOT NULL DEFAULT ''
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS processed_tasks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    source TEXT NOT NULL,
                    external_id TEXT NOT NULL,
                    task_hash TEXT NOT NULL,
                    course TEXT NOT NULL,
                    title TEXT NOT NULL,
                    due_at TEXT NOT NULL,
                    workspace_dir TEXT NOT NULL,
                    plan_path TEXT NOT NULL,
                    files_json TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    UNIQUE(source, external_id)
                )
                """
            )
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
                INSERT OR IGNORE INTO routine_config (name, enabled, interval_minutes, days_ahead, last_run_at)
                VALUES (?, 0, 60, 7, '')
                """,
                (DEFAULT_ROUTINE_NAME,),
            )

    def get_config(self) -> dict[str, Any]:
        self._init_tables()
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            row = conn.execute(
                "SELECT * FROM routine_config WHERE name = ?",
                (DEFAULT_ROUTINE_NAME,),
            ).fetchone()
            return dict(row) if row else {
                "name": DEFAULT_ROUTINE_NAME,
                "enabled": 0,
                "interval_minutes": 60,
                "days_ahead": 7,
                "last_run_at": "",
            }

    def update_config(
        self,
        enabled: bool | None = None,
        interval_minutes: int | None = None,
        days_ahead: int | None = None,
    ) -> dict[str, Any]:
        cfg = self.get_config()
        new_enabled = int(bool(enabled)) if enabled is not None else int(cfg["enabled"])
        new_interval = (
            max(5, min(int(interval_minutes), 1440))
            if interval_minutes is not None
            else int(cfg["interval_minutes"])
        )
        new_days = (
            max(1, min(int(days_ahead), 30))
            if days_ahead is not None
            else int(cfg["days_ahead"])
        )
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            conn.execute(
                """
                UPDATE routine_config
                SET enabled = ?, interval_minutes = ?, days_ahead = ?
                WHERE name = ?
                """,
                (new_enabled, new_interval, new_days, DEFAULT_ROUTINE_NAME),
            )
        return self.get_config()

    def _is_already_processed(self, source: str, external_id: str) -> bool:
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            row = conn.execute(
                "SELECT 1 FROM processed_tasks WHERE source = ? AND external_id = ? LIMIT 1",
                (source, external_id),
            ).fetchone()
            return row is not None

    def _save_processed_task(
        self,
        task: AcademicTask,
        workspace_dir: str,
        plan_path: str,
        files: list[str],
    ) -> int:
        now_iso = datetime.now(timezone.utc).isoformat()
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            cursor = conn.execute(
                """
                INSERT INTO processed_tasks (
                    source, external_id, task_hash, course, title, due_at,
                    workspace_dir, plan_path, files_json, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    task.source,
                    task.external_id,
                    task.compute_hash(),
                    task.course,
                    task.title,
                    task.due_at,
                    workspace_dir,
                    plan_path,
                    json.dumps(files, ensure_ascii=False),
                    now_iso,
                ),
            )
            return int(cursor.lastrowid or 0)

    def _update_last_run(self, finished_at: str) -> None:
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            conn.execute(
                "UPDATE routine_config SET last_run_at = ? WHERE name = ?",
                (finished_at, DEFAULT_ROUTINE_NAME),
            )

    def run_now(self, force_demo_sample: bool = False) -> RoutineRunResult:
        """Ejecuta una corrida síncrona inmediata con deduplicación y tope de cuota."""
        with self._run_lock:
            started_at = datetime.now(timezone.utc).isoformat()
            cfg = self.get_config()
            days_ahead = int(cfg.get("days_ahead") or 7)

            collected: list[AcademicTask] = []
            errors: list[str] = []
            for source in self.sources:
                try:
                    fetched = source.fetch_upcoming_tasks(days_ahead=days_ahead)
                    collected.extend(fetched)
                except Exception as exc:
                    err_msg = f"{getattr(source, 'source_name', 'source')}: {exc}"
                    errors.append(err_msg)
                    append_backend_log(f"[ProactiveRoutines] Error en fuente {err_msg}")

            if force_demo_sample and not collected:
                collected.append(
                    AcademicTask(
                        source="demo",
                        external_id=f"demo-sample-{datetime.now(timezone.utc).strftime('%Y%m%d%H%M%S')}",
                        course="Ingeniería de Software",
                        title="Entrega de Demostración — Piloto Académico",
                        description="Tarea de demostración generada manualmente para validar descarga, plan y notificación.",
                        due_at=(datetime.now(timezone.utc) + timedelta(days=2)).isoformat(),
                        url="",
                        attachments=[],
                    )
                )

            new_tasks: list[AcademicTask] = [
                task
                for task in collected
                if not self._is_already_processed(task.source, task.external_id)
            ][:MAX_TASKS_PER_RUN]

            processed_records: list[dict[str, Any]] = []
            for task in new_tasks:
                context: dict[str, Any] = {"task": task}
                if self.projects_root is not None:
                    context["projects_root"] = str(self.projects_root)

                try:
                    dl_res = self.download_cmd.execute(context)
                    plan_res = self.plan_cmd.execute(context)
                    workspace_dir = str(dl_res.get("workspace_dir") or context.get("workspace_dir") or "")
                    files = list(dl_res.get("downloaded_files") or context.get("downloaded_files") or [])
                    plan_path = str(plan_res.get("plan_path") or context.get("plan_path") or "")

                    task_id = self._save_processed_task(task, workspace_dir, plan_path, files)
                    record = {
                        "task_id": task_id,
                        "source": task.source,
                        "external_id": task.external_id,
                        "course": task.course,
                        "title": task.title,
                        "due_at": task.due_at,
                        "workspace_dir": workspace_dir,
                        "plan_path": plan_path,
                        "files": files,
                    }
                    processed_records.append(record)
                    self.event_bus.notify("task_prepared", record)
                except Exception as exc:
                    err_msg = f"{task.title}: {exc}"
                    errors.append(err_msg)
                    append_backend_log(f"[ProactiveRoutines] Error procesando '{task.title}': {exc}")

            finished_at = datetime.now(timezone.utc).isoformat()
            self._update_last_run(finished_at)

            status = "error" if (errors and not processed_records) else ("partial" if errors else "ok")
            if processed_records:
                summary = f"Se prepararon {len(processed_records)} tarea(s) nueva(s)."
            elif errors:
                summary = f"Sin tareas nuevas; {len(errors)} error(es) de consulta."
            else:
                summary = "Sin tareas nuevas pendientes (0 tokens consumidos)."

            result = RoutineRunResult(
                routine_name=DEFAULT_ROUTINE_NAME,
                status=status,
                new_tasks_count=len(processed_records),
                summary=summary,
                started_at=started_at,
                finished_at=finished_at,
                processed_tasks=processed_records,
                errors=errors,
            )
            self.event_bus.notify("routine_run_finished", result.to_dict())
            return result

    def _is_due(self, cfg: dict[str, Any]) -> bool:
        if not int(cfg.get("enabled") or 0):
            return False
        last_raw = str(cfg.get("last_run_at") or "").strip()
        if not last_raw:
            return True
        try:
            last_dt = datetime.fromisoformat(last_raw)
            if last_dt.tzinfo is None:
                last_dt = last_dt.replace(tzinfo=timezone.utc)
            interval = max(5, int(cfg.get("interval_minutes") or 60))
            return datetime.now(timezone.utc) >= last_dt + timedelta(minutes=interval)
        except Exception:
            return True

    def _worker_loop(self) -> None:
        while not self._stop_event.is_set():
            try:
                cfg = self.get_config()
                if self._is_due(cfg):
                    self.run_now(force_demo_sample=False)
            except Exception as exc:
                append_backend_log(f"[ProactiveRoutines] Error en loop daemon: {exc}")
            # Revisa cada 30 segundos si corresponde ejecutar o detenerse
            if self._stop_event.wait(timeout=30.0):
                break

    def start(self) -> None:
        if self._thread is not None and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(
            target=self._worker_loop,
            name="proactive_routine_engine",
            daemon=True,
        )
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        if self._thread is not None and self._thread.is_alive():
            self._thread.join(timeout=2.0)

    def calendar_tasks(self) -> list[dict[str, Any]]:
        self._init_tables()
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn:
            rows = conn.execute("""
                SELECT id, source, course, title, due_at FROM processed_tasks
                WHERE source <> 'demo' AND due_at <> ''
            """).fetchall()
        tasks = []
        for row in rows:
            try:
                due = datetime.fromisoformat(row["due_at"])
                if due.tzinfo is None:
                    from agent_core.config import LIMA_TZ
                    due = due.replace(tzinfo=LIMA_TZ)
                tasks.append(dict(row) | {"due": int(due.timestamp() * 1000)})
            except ValueError:
                continue
        return sorted(tasks, key=lambda task: task["due"])

    def get_status(self) -> dict[str, Any]:
        self._init_tables()
        cfg = self.get_config()
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            last_run_row = conn.execute(
                "SELECT * FROM routine_runs ORDER BY id DESC LIMIT 1"
            ).fetchone()
            recent_runs_rows = conn.execute(
                "SELECT * FROM routine_runs ORDER BY id DESC LIMIT 10"
            ).fetchall()
            recent_task_rows = conn.execute(
                "SELECT * FROM processed_tasks ORDER BY id DESC LIMIT 20"
            ).fetchall()

        recent_tasks: list[dict[str, Any]] = []
        for row in recent_task_rows:
            item = dict(row)
            try:
                item["files"] = json.loads(item.pop("files_json", "[]") or "[]")
            except Exception:
                item["files"] = []
            recent_tasks.append(item)

        return {
            "config": cfg,
            "running": bool(self._thread is not None and self._thread.is_alive()),
            "last_run": dict(last_run_row) if last_run_row else None,
            "recent_runs": [dict(r) for r in recent_runs_rows],
            "recent_tasks": recent_tasks,
        }

    def prepare_workspace(self, task_id: int | None = None, workspace_dir: str = "") -> dict[str, Any]:
        """Abre carpeta y plan de una tarea registrada en `processed_tasks`."""
        self._init_tables()
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            row = None
            if task_id is not None:
                row = conn.execute(
                    "SELECT * FROM processed_tasks WHERE id = ?",
                    (int(task_id),),
                ).fetchone()
            elif workspace_dir.strip():
                resolved_target = str(Path(workspace_dir).expanduser().resolve())
                row = conn.execute(
                    "SELECT * FROM processed_tasks WHERE workspace_dir = ? COLLATE NOCASE",
                    (resolved_target,),
                ).fetchone()

        if row is None:
            raise LookupError("La tarea o carpeta solicitada no está registrada en processed_tasks.")

        try:
            files = json.loads(row["files_json"] or "[]")
        except Exception:
            files = []

        allowed_root = self.projects_root or default_projects_root()
        cmd = PrepareWorkspaceCommand(allowed_root=allowed_root)
        return cmd.execute(
            {
                "workspace_dir": row["workspace_dir"],
                "plan_path": row["plan_path"],
                "files": files,
            }
        )

    def get_task_plan(self, task_id: int) -> dict[str, Any]:
        """Lee y valida el `PLAN_ACCION.md` de una tarea registrada en `processed_tasks`."""
        self._init_tables()
        with _DB_LOCK, closing(_get_connection(self.db_path)) as conn, conn:
            row = conn.execute(
                "SELECT * FROM processed_tasks WHERE id = ?",
                (int(task_id),),
            ).fetchone()

        if row is None:
            raise LookupError("La tarea solicitada no está registrada en processed_tasks.")

        try:
            files = json.loads(row["files_json"] or "[]")
        except Exception:
            files = []

        allowed_root = self.projects_root or default_projects_root()
        validator = PrepareWorkspaceCommand(allowed_root=allowed_root)
        workspace_dir = validator._validate_path(str(row["workspace_dir"]))
        plan_path = validator._validate_path(str(row["plan_path"]))
        if not plan_path.is_file():
            raise FileNotFoundError(f"No se encontró el archivo del plan: {plan_path.name}")

        plan_markdown = plan_path.read_text(encoding="utf-8")
        return {
            "task_id": int(row["id"]),
            "course": str(row["course"]),
            "title": str(row["title"]),
            "due_at": str(row["due_at"]),
            "workspace_dir": str(workspace_dir),
            "files": files,
            "plan_markdown": plan_markdown,
        }


routine_engine = ProactiveRoutineEngine()
