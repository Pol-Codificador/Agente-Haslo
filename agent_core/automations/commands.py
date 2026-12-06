"""Comandos ejecutables para rutinas proactivas mediante el patrón Command."""

from __future__ import annotations

import re
from abc import ABC, abstractmethod
from datetime import datetime
from pathlib import Path
from typing import Any

from google import genai
from google.genai import types
from googleapiclient.discovery import build

from agent_core.automations.models import AcademicTask
from agent_core.chats import ensure_workspace_project
from agent_core.config import (
    BASE_DIR,
    GEMINI_MODEL,
    GEMINI_MODELS_FAST,
    LIMA_TZ,
    append_backend_log,
    classify_and_record_model_error,
    clear_model_cooldown,
    filter_available_models,
)
from agent_core.tools import _parse_iso_lima, open_application_or_url
from agent_core.tools_drive import _download_drive_file, _get_google_creds, analyze_pdf_with_gemini


def _safe_slug(text: str, fallback: str = "tarea", max_len: int = 64) -> str:
    cleaned = re.sub(r"[^\w.-]+", "-", (text or "").strip()).strip(".-")
    if not cleaned:
        cleaned = fallback
    if cleaned.upper().split(".")[0] in {
        "CON",
        "PRN",
        "AUX",
        "NUL",
        *(f"COM{i}" for i in range(1, 10)),
        *(f"LPT{i}" for i in range(1, 10)),
    }:
        cleaned = f"{fallback}-{cleaned}"
    return cleaned[:max_len]


def default_projects_root() -> Path:
    return (BASE_DIR / "generated_projects").resolve()


class AutomationCommand(ABC):
    """Interfaz Command para pasos discretos del pipeline de rutinas."""

    @abstractmethod
    def execute(self, context: dict[str, Any]) -> dict[str, Any]:
        """Ejecuta el comando sobre el contexto compartido y devuelve su resultado."""


class DownloadAttachmentsCommand(AutomationCommand):
    """Prepara carpeta de proyecto/tarea y descarga adjuntos de Drive vía API."""

    def execute(self, context: dict[str, Any]) -> dict[str, Any]:
        task: AcademicTask = context["task"]
        base_override = context.get("projects_root")

        if base_override:
            root_dir = Path(base_override).expanduser().resolve()
            course_dir = (root_dir / _safe_slug(task.course, "curso")).resolve()
            if not course_dir.is_relative_to(root_dir):
                raise ValueError("Ruta de curso inválida fuera del directorio permitido.")
            task_dir = (course_dir / _safe_slug(task.title, "tarea")).resolve()
            if not task_dir.is_relative_to(root_dir):
                raise ValueError("Ruta de tarea inválida fuera del directorio permitido.")
            task_dir.mkdir(parents=True, exist_ok=True)
        else:
            project_info = ensure_workspace_project(task.course or "Rutinas Académicas")
            project_dir = Path(project_info["folder_path"]).resolve()
            task_dir = (project_dir / f"rutina_{_safe_slug(task.title, 'tarea')}").resolve()
            if not task_dir.is_relative_to(project_dir):
                raise ValueError("Subcarpeta de tarea fuera del proyecto.")
            task_dir.mkdir(parents=True, exist_ok=True)

        downloaded_files: list[str] = []
        download_errors: list[str] = []

        drive_attachments = [
            att
            for att in (task.attachments or [])
            if isinstance(att, dict) and att.get("type") == "drive_file" and att.get("id")
        ]

        if drive_attachments:
            drive_service = context.get("drive_service")
            if drive_service is None:
                creds, err = _get_google_creds()
                if err or creds is None:
                    download_errors.append(err or "Sin credenciales Google para Drive.")
                else:
                    try:
                        drive_service = build("drive", "v3", credentials=creds, cache_discovery=False)
                    except Exception as exc:
                        download_errors.append(f"Error inicializando Drive API: {exc}")

            if drive_service is not None:
                for att in drive_attachments:
                    try:
                        info = _download_drive_file(
                            drive_service,
                            str(att["id"]),
                            str(att.get("title") or "archivo_drive"),
                            task_dir,
                        )
                        downloaded_files.append(str(info["path"]))
                    except Exception as exc:
                        download_errors.append(f"{att.get('title', att['id'])}: {exc}")

        context["workspace_dir"] = str(task_dir)
        context["downloaded_files"] = downloaded_files
        context["download_errors"] = download_errors
        return {
            "workspace_dir": str(task_dir),
            "downloaded_files": downloaded_files,
            "download_errors": download_errors,
        }


class GenerateActionPlanCommand(AutomationCommand):
    """Genera `PLAN_ACCION.md` usando análisis nativo de PDF o Gemini con rotación de claves."""

    @staticmethod
    def compute_timing_and_priority(
        due_at: str,
        now_lima: datetime | None = None,
    ) -> tuple[str, str, str]:
        """Calcula fecha actual Lima, tiempo restante exacto y prioridad determinista."""
        current = now_lima.astimezone(LIMA_TZ) if now_lima else datetime.now(LIMA_TZ)
        now_str = current.strftime("%Y-%m-%d %H:%M (America/Lima, UTC-5)")
        raw_due = (due_at or "").strip()
        if not raw_due:
            return now_str, "Sin fecha límite definida", "Media (sin fecha límite)"

        try:
            due_dt = _parse_iso_lima(raw_due)
        except Exception:
            return now_str, f"Fecha no estándar ({raw_due})", "Media"

        delta = due_dt - current
        total_seconds = delta.total_seconds()
        total_hours = total_seconds / 3600.0

        if total_seconds <= 0:
            hours_ago = max(1, int(round(abs(total_hours))))
            return now_str, f"Vencida hace {hours_ago} hora(s)", "Alta / Urgente"
        if total_hours <= 48.0:
            hours = int(total_seconds // 3600)
            mins = int((total_seconds % 3600) // 60)
            return now_str, f"Faltan {hours} hora(s) y {mins} minuto(s)", "Alta / Urgente"
        if total_hours <= 5.0 * 24.0:
            days = delta.days
            rem_hours = int((delta.seconds) // 3600)
            return now_str, f"Faltan {days} día(s) y {rem_hours} hora(s)", "Media"
        return now_str, f"Faltan {delta.days} día(s)", "Baja / Planificada"

    @classmethod
    def _build_prompt(
        cls,
        task: AcademicTask,
        downloaded_files: list[str],
        has_pdf: bool,
        now_lima: datetime | None = None,
    ) -> str:
        files_desc = ", ".join(Path(p).name for p in downloaded_files) if downloaded_files else "Ninguno"
        now_str, remaining_str, priority_label = cls.compute_timing_and_priority(task.due_at, now_lima=now_lima)
        pdf_note = (
            "Se adjunta el PDF descargado para extraer requisitos reales."
            if has_pdf
            else "NOTA IMPORTANTE: Esta tarea NO tenía ningún PDF adjunto descargado; menciona explícitamente que no había PDF adjunto y arma el plan basándote únicamente en la descripción real y datos provistos."
        )
        return (
            "Genera un plan de acción académico claro y conciso en Markdown (español) para la siguiente tarea.\n"
            "Incluye obligatoriamente estas 4 secciones:\n"
            "## Objetivo\n"
            "## Entregables\n"
            "## Checklist de pasos\n"
            "## Prioridad\n\n"
            f"- Fecha y hora actual: {now_str}\n"
            f"- Fecha límite exacta: {task.due_at or 'Sin fecha límite'}\n"
            f"- Tiempo restante calculado: {remaining_str}\n"
            f"- Prioridad calculada (úsalá exactamente en ## Prioridad, NO inventes otro plazo): {priority_label}\n"
            f"- {pdf_note}\n"
            f"- Fuente: {task.source}\n"
            f"- Curso: {task.course}\n"
            f"- Título: {task.title}\n"
            f"- URL: {task.url or 'N/A'}\n"
            f"- Archivos descargados: {files_desc}\n"
            f"- Descripción: {(task.description or 'Sin descripción adicional.')[:1500]}"
        )

    @staticmethod
    def _generate_with_gemini_text(prompt: str) -> str:
        from agent_core.admin import get_gemini_keys, prefer_gemini_key

        keys = get_gemini_keys()
        candidates = filter_available_models([*GEMINI_MODELS_FAST, GEMINI_MODEL])
        if not keys or not candidates:
            return ""

        for model_name in candidates:
            for key in keys:
                try:
                    with genai.Client(
                        api_key=key,
                        http_options={"api_version": "v1beta", "timeout": 20000},
                    ) as client:
                        resp = client.models.generate_content(
                            model=model_name,
                            contents=prompt,
                            config=types.GenerateContentConfig(temperature=0.2),
                        )
                    prefer_gemini_key(key)
                    clear_model_cooldown(model_name)
                    text = (getattr(resp, "text", None) or "").strip()
                    if text:
                        return text
                except Exception as exc:
                    err_str = str(exc)
                    if any(code in err_str for code in ("429", "401", "403")):
                        continue
                    classify_and_record_model_error(model_name, err_str)
                    append_backend_log(f"[ProactiveRoutines][Plan] Error en {model_name}: {err_str[:140]}")
                    break
        return ""

    @classmethod
    def _fallback_plan(
        cls,
        task: AcademicTask,
        downloaded_files: list[str],
        has_pdf: bool,
        now_lima: datetime | None = None,
    ) -> str:
        now_str, remaining_str, priority_label = cls.compute_timing_and_priority(task.due_at, now_lima=now_lima)
        files_md = (
            "\n".join(f"- `{Path(p).name}`" for p in downloaded_files)
            if downloaded_files
            else "- Sin PDF adjunto descargado; revisar descripción y enunciado en plataforma."
        )
        desc_note = (task.description or "").strip()
        objective_extra = f"\n\nDetalle base: {desc_note[:400]}" if desc_note else ""
        pdf_banner = "" if has_pdf else " *(sin PDF adjunto)*"
        return (
            f"# Plan de Acción: {task.title}\n\n"
            f"**Curso:** {task.course}  \n"
            f"**Fuente:** {task.source.upper()}  \n"
            f"**Generado:** {now_str}  \n"
            f"**Fecha límite:** {task.due_at or 'Sin fecha definida'} ({remaining_str})  \n"
            f"**Enlace:** {task.url or 'N/A'}\n\n"
            "## Objetivo\n"
            f"Completar y entregar la actividad **{task.title}** del curso **{task.course}**{pdf_banner}.{objective_extra}\n\n"
            "## Entregables\n"
            f"{files_md}\n\n"
            "## Checklist de pasos\n"
            "- [ ] Leer detenidamente el enunciado y criterios de evaluación.\n"
            "- [ ] Revisar materiales disponibles en la plataforma o carpeta de trabajo.\n"
            "- [ ] Desarrollar el borrador o solución principal.\n"
            "- [ ] Verificar formato, nombre de archivo y subir antes de la fecha límite.\n\n"
            "## Prioridad\n"
            f"**{priority_label}** — {remaining_str}.\n"
        )

    def execute(self, context: dict[str, Any]) -> dict[str, Any]:
        task: AcademicTask = context["task"]
        workspace_dir = Path(context["workspace_dir"]).resolve()
        downloaded_files: list[str] = list(context.get("downloaded_files") or [])
        plan_path = workspace_dir / "PLAN_ACCION.md"

        pdf_files = [p for p in downloaded_files if p.lower().endswith(".pdf") and Path(p).is_file()]
        has_pdf = bool(pdf_files)
        now_lima = context.get("now_lima")
        prompt = self._build_prompt(task, downloaded_files, has_pdf=has_pdf, now_lima=now_lima)

        plan_body = ""
        if pdf_files:
            raw_pdf_analysis = analyze_pdf_with_gemini(pdf_files[0], prompt)
            if not raw_pdf_analysis.startswith("ERROR:"):
                plan_body = (
                    f"# Plan de Acción: {task.title}\n\n"
                    f"**Curso:** {task.course} | **Vence:** {task.due_at or 'Sin fecha'}\n\n"
                    f"{raw_pdf_analysis}\n"
                )

        if not plan_body:
            generated = self._generate_with_gemini_text(prompt)
            if generated:
                plan_body = generated

        if not plan_body:
            plan_body = self._fallback_plan(task, downloaded_files, has_pdf=has_pdf, now_lima=now_lima)

        plan_path.write_text(plan_body, encoding="utf-8")
        context["plan_path"] = str(plan_path)
        return {"plan_path": str(plan_path)}


class PrepareWorkspaceCommand(AutomationCommand):
    """Valida rutas dentro del workspace permitido y abre carpeta + plan/PDF en Windows."""

    def __init__(self, allowed_root: Path | None = None) -> None:
        self.allowed_root = (allowed_root or default_projects_root()).resolve()

    def _validate_path(self, raw_path: str) -> Path:
        if not raw_path or not str(raw_path).strip():
            raise ValueError("Ruta vacía no permitida.")
        candidate = Path(raw_path).expanduser().resolve()
        if not candidate.is_relative_to(self.allowed_root):
            raise PermissionError(
                f"Acceso denegado: la ruta '{candidate}' está fuera del directorio permitido '{self.allowed_root}'."
            )
        return candidate

    def execute(self, context: dict[str, Any]) -> dict[str, Any]:
        workspace_dir = self._validate_path(str(context.get("workspace_dir") or ""))
        if not workspace_dir.is_dir():
            raise FileNotFoundError(f"La carpeta de trabajo no existe: {workspace_dir}")

        opened: list[str] = []
        open_application_or_url(str(workspace_dir))
        opened.append(str(workspace_dir))

        files = context.get("files") or context.get("downloaded_files") or []
        for f in files:
            raw_f = str(f)
            if not raw_f.lower().endswith(".pdf"):
                continue
            fpath = self._validate_path(raw_f)
            if fpath.is_file():
                open_application_or_url(str(fpath))
                opened.append(str(fpath))
                break

        return {"opened": opened, "workspace_dir": str(workspace_dir)}
