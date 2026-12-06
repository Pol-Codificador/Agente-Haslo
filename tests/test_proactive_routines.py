"""Pruebas unitarias para el Motor de Rutinas Proactivas (Strategy, Command, Observer y seguridad)."""

from __future__ import annotations

import json
import sqlite3
import tempfile
import unittest
from datetime import datetime, timedelta
from pathlib import Path
from unittest.mock import MagicMock, patch

from fastapi.testclient import TestClient

from agent_core.config import LIMA_TZ

from agent_core.automations.commands import (
    DownloadAttachmentsCommand,
    GenerateActionPlanCommand,
    PrepareWorkspaceCommand,
)
from agent_core.automations.models import AcademicTask
from agent_core.automations.observers import (
    AuditLogObserver,
    AutomationEventBus,
    NotificationCenterObserver,
)
from agent_core.automations.scheduler import ProactiveRoutineEngine
from agent_core.automations.sources import TaskSourceStrategy
from agent_core.notifications import list_notifications


class _FakeTaskSource(TaskSourceStrategy):
    source_name = "classroom"

    def __init__(self, tasks: list[AcademicTask]) -> None:
        self._tasks = tasks

    def fetch_upcoming_tasks(self, days_ahead: int = 7) -> list[AcademicTask]:
        return list(self._tasks)


def _temp_conn(db_path: Path) -> sqlite3.Connection:
    conn = sqlite3.connect(str(db_path), timeout=10.0)
    conn.row_factory = sqlite3.Row
    return conn


class TestProactiveRoutines(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory(prefix="haslo-routines-test-")
        self.tmp_root = Path(self._tmp.name)
        self.db_path = self.tmp_root / "test_vault.db"
        self.projects_root = (self.tmp_root / "generated_projects").resolve()
        self.projects_root.mkdir(parents=True, exist_ok=True)

        self.sample_task = AcademicTask(
            source="classroom",
            external_id="course-101:work-999",
            course="Tecnología de Objetos",
            title="Laboratorio GoF Patterns",
            description="Implementar Strategy, Command y Observer en Python.",
            due_at="2026-12-10T23:59:00-05:00",
            url="https://classroom.google.com/c/101/a/999",
            attachments=[
                {
                    "type": "drive_file",
                    "id": "drive-file-abc",
                    "title": "Guia_Lab_GoF.pdf",
                    "link": "https://drive.google.com/file/d/drive-file-abc/view",
                }
            ],
        )

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def test_strategy_command_observer_pipeline_and_notification_metadata(self) -> None:
        """Strategy + Command + Observer crean PLAN_ACCION.md y guardan aviso con metadata."""

        def fake_download_drive(drive_service, file_id, fallback_title, target_dir: Path):
            pdf_file = target_dir / "Guia_Lab_GoF.pdf"
            pdf_file.write_bytes(b"%PDF-1.4\n%fake pdf\n")
            return {
                "path": str(pdf_file.resolve()),
                "name": pdf_file.name,
                "size_bytes": pdf_file.stat().st_size,
                "mime_type": "application/pdf",
                "mtime_lima": "2026-12-05 18:00",
                "remote_name": "Guia_Lab_GoF.pdf",
                "exported_from": "",
            }

        bus = AutomationEventBus()
        bus.subscribe(NotificationCenterObserver())
        bus.subscribe(AuditLogObserver(db_path=self.db_path))

        engine = ProactiveRoutineEngine(
            sources=[_FakeTaskSource([self.sample_task])],
            db_path=self.db_path,
            projects_root=self.projects_root,
            event_bus=bus,
            download_cmd=DownloadAttachmentsCommand(),
            plan_cmd=GenerateActionPlanCommand(),
        )

        fake_creds = MagicMock()
        with (
            patch("agent_core.notifications._get_connection", side_effect=lambda: _temp_conn(self.db_path)),
            patch("agent_core.automations.commands._get_google_creds", return_value=(fake_creds, None)),
            patch("agent_core.automations.commands.build", return_value=MagicMock()),
            patch("agent_core.automations.commands._download_drive_file", side_effect=fake_download_drive),
            patch(
                "agent_core.automations.commands.analyze_pdf_with_gemini",
                return_value="## Objetivo\nCompletar GoF.\n## Entregables\n- Código\n## Checklist de pasos\n- [ ] Strategy\n## Prioridad\nAlta",
            ) as mock_pdf_gemini,
        ):
            result = engine.run_now()
            notices = list_notifications()["notifications"]

        self.assertEqual(result.status, "ok")
        self.assertEqual(result.new_tasks_count, 1)
        mock_pdf_gemini.assert_called_once()

        prepared = result.processed_tasks[0]
        plan_path = Path(prepared["plan_path"])
        self.assertTrue(plan_path.is_file())
        self.assertEqual(plan_path.name, "PLAN_ACCION.md")
        content = plan_path.read_text(encoding="utf-8")
        self.assertIn("## Objetivo", content)
        self.assertIn("## Checklist de pasos", content)

        self.assertEqual(len(notices), 1)
        notice = notices[0]
        self.assertIn("Laboratorio GoF Patterns", notice["message"])
        self.assertIsInstance(notice["metadata"], dict)
        self.assertEqual(notice["metadata"]["action"], "prepare_workspace")
        self.assertEqual(notice["metadata"]["workspace_dir"], prepared["workspace_dir"])
        self.assertEqual(notice["metadata"]["plan_path"], str(plan_path))

        status = engine.get_status()
        self.assertEqual(len(status["recent_runs"]), 1)
        self.assertEqual(status["recent_runs"][0]["new_tasks_count"], 1)

    def test_deduplication_skips_already_processed_task(self) -> None:
        """Correr 2 veces con la misma tarea procesa 1 sola vez y no re-invoca el plan."""
        task_no_files = AcademicTask(
            source="dutic",
            external_id="dutic-uid-42",
            course="Algoritmos",
            title="Cuestionario 3",
            description="Resolver cuestionario en DUTIC.",
            due_at="2026-12-08T20:00:00-05:00",
            url="https://dutic.unsa.edu.pe/mod/quiz/view.php?id=42",
            attachments=[],
        )

        engine = ProactiveRoutineEngine(
            sources=[_FakeTaskSource([task_no_files])],
            db_path=self.db_path,
            projects_root=self.projects_root,
        )

        with (
            patch("agent_core.notifications._get_connection", side_effect=lambda: _temp_conn(self.db_path)),
            patch.object(
                GenerateActionPlanCommand,
                "_generate_with_gemini_text",
                return_value="## Objetivo\nRendir quiz.\n## Entregables\n- Intento\n## Checklist de pasos\n- [ ] Repasar\n## Prioridad\nAlta",
            ) as mock_gemini_text,
        ):
            first = engine.run_now()
            second = engine.run_now()
            notices = list_notifications()["notifications"]

        self.assertEqual(first.new_tasks_count, 1)
        self.assertEqual(second.new_tasks_count, 0)
        self.assertIn("0 tokens", second.summary)
        mock_gemini_text.assert_called_once()
        self.assertEqual(len(notices), 1)

    def test_prepare_workspace_blocks_path_traversal_and_opens_allowed_workspace(self) -> None:
        """PrepareWorkspaceCommand bloquea rutas fuera del workspace permitido y abre las válidas."""
        cmd = PrepareWorkspaceCommand(allowed_root=self.projects_root)

        outside_dir = (self.tmp_root / "outside_secret").resolve()
        outside_dir.mkdir(parents=True, exist_ok=True)
        with self.assertRaises(PermissionError):
            cmd.execute({"workspace_dir": str(outside_dir)})

        traversal_path = str(self.projects_root / ".." / "outside_secret")
        with self.assertRaises(PermissionError):
            cmd.execute({"workspace_dir": traversal_path})

        valid_dir = (self.projects_root / "Curso_Test" / "Tarea_1").resolve()
        valid_dir.mkdir(parents=True, exist_ok=True)
        valid_plan = valid_dir / "PLAN_ACCION.md"
        valid_plan.write_text("# Plan\n", encoding="utf-8")
        valid_pdf = valid_dir / "Guia.pdf"
        valid_pdf.write_bytes(b"%PDF-1.4\n")

        with patch("agent_core.automations.commands.open_application_or_url", return_value="ok") as mock_open:
            opened = cmd.execute(
                {
                    "workspace_dir": str(valid_dir),
                    "plan_path": str(valid_plan),
                    "files": [str(valid_pdf)],
                }
            )

        self.assertEqual(opened["workspace_dir"], str(valid_dir))
        self.assertEqual(opened["opened"], [str(valid_dir), str(valid_pdf)])
        self.assertEqual(mock_open.call_count, 2)
        for call in mock_open.call_args_list:
            self.assertFalse(str(call.args[0]).lower().endswith(".md"))

    def test_48h_task_gets_urgent_priority_and_plan_endpoint_returns_markdown(self) -> None:
        """Tarea que vence en 48h recibe prioridad Alta / Urgente y GET /api/routines/tasks/{id}/plan devuelve Markdown."""
        now_lima = datetime(2026, 12, 5, 19, 0, tzinfo=LIMA_TZ)
        due_48h = (now_lima + timedelta(hours=36)).isoformat()
        urgent_task = AcademicTask(
            source="classroom",
            external_id="course-202:work-48h",
            course="Sistemas Operativos",
            title="Entrega Parcial",
            description="Responder preguntas del capítulo 4 sin PDF adjunto.",
            due_at=due_48h,
            url="https://classroom.google.com/c/202/a/48h",
            attachments=[],
        )

        _, remaining_str, priority = GenerateActionPlanCommand.compute_timing_and_priority(
            due_48h, now_lima=now_lima
        )
        self.assertEqual(priority, "Alta / Urgente")
        self.assertIn("36 hora(s)", remaining_str)

        engine = ProactiveRoutineEngine(
            sources=[_FakeTaskSource([urgent_task])],
            db_path=self.db_path,
            projects_root=self.projects_root,
        )

        with (
            patch("agent_core.notifications._get_connection", side_effect=lambda: _temp_conn(self.db_path)),
            patch.object(GenerateActionPlanCommand, "_generate_with_gemini_text", return_value=""),
        ):
            result = engine.run_now()

        self.assertEqual(result.new_tasks_count, 1)
        task_id = result.processed_tasks[0]["task_id"]

        from agent_core import server as server_mod

        with patch.object(server_mod, "routine_engine", engine):
            client = TestClient(server_mod.app)
            resp = client.get(f"/api/routines/tasks/{task_id}/plan")

        self.assertEqual(resp.status_code, 200)
        body = resp.json()
        self.assertEqual(body["task_id"], task_id)
        self.assertEqual(body["title"], "Entrega Parcial")
        self.assertIn("## Prioridad", body["plan_markdown"])
        self.assertIn("Alta / Urgente", body["plan_markdown"])
        self.assertIn("sin PDF adjunto", body["plan_markdown"])


if __name__ == "__main__":
    unittest.main()
