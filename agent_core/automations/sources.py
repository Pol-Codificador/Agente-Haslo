"""Fuentes académicas desacopladas mediante el patrón Strategy."""

from __future__ import annotations

import hashlib
from abc import ABC, abstractmethod
from datetime import datetime, timedelta
from typing import Any

import requests
from googleapiclient.discovery import build
from icalendar import Calendar

from agent_core.automations.models import AcademicTask
from agent_core.config import LIMA_TZ, append_backend_log, get_env
from agent_core.tools import _classroom_due_to_lima, _parse_iso_lima, _to_lima_datetime
from agent_core.tools_drive import _extract_materials_info, _get_google_creds


class TaskSourceStrategy(ABC):
    """Interfaz Strategy para obtener tareas académicas próximas desde una fuente."""

    source_name: str = "unknown"

    @abstractmethod
    def fetch_upcoming_tasks(self, days_ahead: int = 7) -> list[AcademicTask]:
        """Obtiene tareas o entregas próximas normalizadas como `AcademicTask`."""


class ClassroomTaskSource(TaskSourceStrategy):
    """Fuente Google Classroom que reutiliza OAuth2 y extracción de materiales de Drive."""

    source_name: str = "classroom"

    def fetch_upcoming_tasks(self, days_ahead: int = 7) -> list[AcademicTask]:
        creds, err = _get_google_creds()
        if err or creds is None:
            append_backend_log(f"[ProactiveRoutines][Classroom] Sin credenciales válidas: {err}")
            return []

        try:
            service = build("classroom", "v1", credentials=creds, cache_discovery=False)
            courses_resp = service.courses().list(courseStates=["ACTIVE"], pageSize=30).execute()
            courses = courses_resp.get("courses", []) or []
        except Exception as exc:
            append_backend_log(f"[ProactiveRoutines][Classroom] Error listando cursos: {exc}")
            return []

        if not courses:
            return []

        now_lima = datetime.now(LIMA_TZ)
        cutoff_overdue = now_lima - timedelta(days=3)
        cutoff_future = now_lima + timedelta(days=max(1, int(days_ahead)))
        cutoff_recent_created = now_lima - timedelta(days=14)

        tasks: list[AcademicTask] = []
        for course in courses:
            course_id = str(course.get("id") or "")
            course_name = str(course.get("name") or "Curso sin nombre").strip()
            if not course_id:
                continue

            try:
                cw_resp = (
                    service.courses()
                    .courseWork()
                    .list(courseId=course_id, pageSize=25, orderBy="updateTime desc")
                    .execute()
                )
                course_works = cw_resp.get("courseWork", []) or []
            except Exception as exc:
                append_backend_log(
                    f"[ProactiveRoutines][Classroom] Error en courseWork ({course_name}): {exc}"
                )
                continue

            for work in course_works:
                work_id = str(work.get("id") or "")
                if not work_id:
                    continue

                due_lima = _classroom_due_to_lima(work)
                is_relevant = False
                if due_lima is not None:
                    if cutoff_overdue <= due_lima <= cutoff_future:
                        is_relevant = True
                else:
                    creation_str = work.get("creationTime")
                    if creation_str:
                        try:
                            created_dt = _parse_iso_lima(str(creation_str))
                            if created_dt >= cutoff_recent_created:
                                is_relevant = True
                        except Exception:
                            is_relevant = False

                if not is_relevant:
                    continue

                submission_state = "UNKNOWN"
                try:
                    sub_resp = (
                        service.courses()
                        .courseWork()
                        .studentSubmissions()
                        .list(courseId=course_id, courseWorkId=work_id, userId="me")
                        .execute()
                    )
                    subs = sub_resp.get("studentSubmissions", []) or []
                    if subs:
                        submission_state = str(subs[0].get("state") or "UNKNOWN")
                except Exception:
                    pass

                if submission_state in {"TURNED_IN", "RETURNED"}:
                    continue

                drive_files, other_links = _extract_materials_info(work.get("materials") or [])
                attachments: list[dict[str, Any]] = [
                    {
                        "type": "drive_file",
                        "id": df["id"],
                        "title": df["title"],
                        "link": df.get("link", ""),
                    }
                    for df in drive_files
                ]
                for link_text in other_links:
                    attachments.append({"type": "external_link", "title": link_text})

                tasks.append(
                    AcademicTask(
                        source=self.source_name,
                        external_id=f"{course_id}:{work_id}",
                        course=course_name,
                        title=str(work.get("title") or "Tarea sin título").strip(),
                        description=str(work.get("description") or "").strip(),
                        due_at=due_lima.isoformat() if due_lima else "",
                        url=str(work.get("alternateLink") or "").strip(),
                        attachments=attachments,
                    )
                )

        return tasks


class DuticIcalTaskSource(TaskSourceStrategy):
    """Fuente DUTIC UNSA (.ics) que devuelve tareas y eventos estructurados."""

    source_name: str = "dutic"

    def fetch_upcoming_tasks(self, days_ahead: int = 7) -> list[AcademicTask]:
        url = get_env("DUTIC_ICAL_URL")
        if not url:
            return []

        days = max(1, min(int(days_ahead), 90))
        try:
            resp = requests.get(url, timeout=20)
            resp.raise_for_status()
            cal = Calendar.from_ical(resp.content)
        except Exception as exc:
            append_backend_log(f"[ProactiveRoutines][DUTIC] Error leyendo iCal: {exc}")
            return []

        now_lima = datetime.now(LIMA_TZ)
        window_start = now_lima - timedelta(hours=12)
        window_end = now_lima + timedelta(days=days)

        tasks: list[AcademicTask] = []
        for component in cal.walk():
            if component.name != "VEVENT":
                continue

            dtstart_prop = component.get("DTSTART")
            if not dtstart_prop:
                continue

            start_dt = _to_lima_datetime(dtstart_prop.dt)
            if not start_dt or not (window_start <= start_dt <= window_end):
                continue

            summary = str(component.get("SUMMARY", "Sin título")).strip()
            categories = component.get("CATEGORIES")
            if isinstance(categories, list):
                course = ", ".join(
                    str(c.to_ical().decode("utf-8", errors="ignore") if hasattr(c, "to_ical") else c)
                    for c in categories
                ).strip()
            elif categories is not None:
                course = str(
                    categories.to_ical().decode("utf-8", errors="ignore")
                    if hasattr(categories, "to_ical")
                    else categories
                ).strip()
            else:
                course = "DUTIC UNSA"

            description = str(component.get("DESCRIPTION", "")).strip()
            event_url = str(component.get("URL", "")).strip()
            uid = str(component.get("UID", "")).strip()
            due_iso = start_dt.isoformat()
            if not uid:
                uid = hashlib.sha256(f"{course}|{summary}|{due_iso}".encode("utf-8")).hexdigest()[:20]

            tasks.append(
                AcademicTask(
                    source=self.source_name,
                    external_id=uid,
                    course=course or "DUTIC UNSA",
                    title=summary,
                    description=description,
                    due_at=due_iso,
                    url=event_url,
                    attachments=[],
                )
            )

        tasks.sort(key=lambda t: t.due_at)
        return tasks
