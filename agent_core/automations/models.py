"""Modelos de datos para el Motor de Rutinas Proactivas."""

from __future__ import annotations

import hashlib
import json
from dataclasses import asdict, dataclass, field
from typing import Any


@dataclass(slots=True)
class AcademicTask:
    """Representa una tarea o evento académico normalizado desde cualquier fuente."""

    source: str
    external_id: str
    course: str
    title: str
    description: str = ""
    due_at: str = ""
    url: str = ""
    attachments: list[dict[str, Any]] = field(default_factory=list)

    def compute_hash(self) -> str:
        """Calcula un hash estable para detectar cambios relevantes en la tarea."""
        payload = {
            "source": self.source,
            "external_id": self.external_id,
            "course": self.course,
            "title": self.title,
            "due_at": self.due_at,
            "url": self.url,
            "attachments": self.attachments,
        }
        raw = json.dumps(payload, sort_keys=True, ensure_ascii=False)
        return hashlib.sha256(raw.encode("utf-8")).hexdigest()[:24]

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


@dataclass(slots=True)
class RoutineActionPayload:
    """Metadatos accionables asociados a una tarea preparada o notificación."""

    action: str = "prepare_workspace"
    task_id: int | None = None
    source: str = ""
    course: str = ""
    title: str = ""
    due_at: str = ""
    workspace_dir: str = ""
    plan_path: str = ""
    files: list[str] = field(default_factory=list)

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


@dataclass(slots=True)
class RoutineRunResult:
    """Resultado consolidado de una ejecución del motor de rutinas."""

    routine_name: str
    status: str
    new_tasks_count: int = 0
    summary: str = ""
    started_at: str = ""
    finished_at: str = ""
    processed_tasks: list[dict[str, Any]] = field(default_factory=list)
    errors: list[str] = field(default_factory=list)

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)
