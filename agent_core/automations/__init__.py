"""Motor de Rutinas Proactivas ("Piloto Académico Automático") para Haslo."""

from agent_core.automations.models import (
    AcademicTask,
    RoutineActionPayload,
    RoutineRunResult,
)
from agent_core.automations.scheduler import ProactiveRoutineEngine, routine_engine

__all__ = [
    "AcademicTask",
    "RoutineActionPayload",
    "RoutineRunResult",
    "ProactiveRoutineEngine",
    "routine_engine",
]
