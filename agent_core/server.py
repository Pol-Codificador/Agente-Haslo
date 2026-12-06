"""Servidor local y panel hechos para Haslo."""

from __future__ import annotations

import ctypes

try:
    ctypes.windll.shcore.SetProcessDpiAwareness(2)  # PROCESS_PER_MONITOR_DPI_AWARE
except Exception:
    try:
        ctypes.windll.user32.SetProcessDPIAware()
    except Exception:
        pass

import base64
import json
import os
import re
import subprocess
import threading
import time
import traceback
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path
from typing import Any, Literal

import psutil
from fastapi import FastAPI, HTTPException
from fastapi import Depends
from agent_core.admin import require_local
from agent_core.mobile_auth import app_access_guard, router as mobile_auth_router
from agent_core.mobile_tunnel import router as mobile_tunnel_router, tunnel as mobile_tunnel
from agent_core.mobile_files import router as mobile_files_router
from agent_core.notifications import router as notifications_router
from agent_core.live_sync import router as live_sync_router
from agent_core.memory_vault import get_model_usage
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, RedirectResponse
from pydantic import BaseModel, Field

from agent_core.agent import HasloAgent
from agent_core.config import (
    BASE_DIR,
    RESOURCE_DIR,
    DEAD_MODELS,
    DISCARDED_MODELS,
    GEMINI_MODEL,
    GEMINI_MODELS_COMPLEX,
    GEMINI_MODELS_FAST,
    LIMA_TZ,
    MODEL_CAPABILITIES,
    TEMP_DIR,
    get_env,
    get_model_validation_status,
)
from agent_core.memory_vault import delete_note, save_note, search_notes
from agent_core.security import cleanup_old_confirmations
from agent_core.tools import (
    GENERATED_PROJECTS_DIR,
    _get_monitors_dynamic,
    capture_monitor_image,
    get_default_monitor_mode,
    get_dutic_events,
    list_generated_projects,
    set_default_monitor_mode,
    take_screenshot,
)
from agent_core.watchdog import watchdog_manager
from agent_core.automations import routine_engine

# Cebar lectura inicial de CPU para consultas instantáneas no bloqueantes en /api/status
psutil.cpu_percent(interval=None)

DASHBOARD_HTML_PATH = RESOURCE_DIR / "agent_core" / "dashboard.html"
CREATE_NO_WINDOW = getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)
CREATE_NEW_PROCESS_GROUP = getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0x00000200)

app = FastAPI(
    dependencies=[Depends(app_access_guard)],
    title="Haslo",
    version="2.0.0",
    description="Backend local FastAPI potenciado por Google Gemini, Haslo Móvil y Panel de Haslo.",
)

agent = HasloAgent()
from agent_core.admin import router as admin_router
app.include_router(admin_router)
from agent_core.chats import router as chats_router, begin_turn, end_turn
app.include_router(chats_router)
from agent_core.provider_keys import router as keys_router, apply_catalog
app.include_router(keys_router)
app.include_router(mobile_auth_router)
from agent_core.notebook import router as notebook_router
app.include_router(notebook_router)
app.include_router(mobile_tunnel_router)
app.include_router(mobile_files_router)
app.include_router(notifications_router)
app.include_router(live_sync_router)
apply_catalog()


@app.get("/admin.css")
def admin_styles():
    return FileResponse(RESOURCE_DIR / "agent_core" / "admin.css", media_type="text/css", headers={"Cache-Control": "no-store"})


@app.get("/admin.js")
def admin_scripts():
    return FileResponse(RESOURCE_DIR / "agent_core" / "admin.js", media_type="application/javascript", headers={"Cache-Control": "no-store"})


@app.get("/keys.js")
def key_scripts():
    return FileResponse(RESOURCE_DIR / "agent_core" / "keys.js", media_type="application/javascript", headers={"Cache-Control": "no-store"})


@app.get("/assets/haslo-symbol.png")
def app_logo():
    return FileResponse(RESOURCE_DIR / "assets" / "haslo-symbol.png", media_type="image/png")




def cleanup_old_temp_media(max_age_sec: int = 86400, temp_dir: Path | None = None) -> int:
    """Elimina en `temp/` únicamente imágenes y audios (*.png, *.jpg, *.jpeg, *.ogg) con >24h."""
    target_dir = temp_dir or TEMP_DIR
    if not target_dir.exists() or not target_dir.is_dir():
        return 0
    cutoff = time.time() - max_age_sec
    media_exts = {".png", ".jpg", ".jpeg", ".ogg"}
    removed = 0
    for item in target_dir.iterdir():
        if not item.is_file() or item.suffix.lower() not in media_exts:
            continue
        try:
            if item.stat().st_mtime < cutoff:
                item.unlink()
                removed += 1
        except OSError:
            continue
    return removed


@app.on_event("startup")
def _on_server_startup() -> None:
    """Limpieza inicial de seguridad y mantenimiento al arrancar el servidor."""
    try:
        cleanup_old_confirmations(max_age_sec=86400)
    except Exception:
        pass
    try:
        cleanup_old_temp_media(max_age_sec=86400)
    except Exception:
        pass
    try:
        routine_engine.start()
    except Exception:
        pass


@app.on_event("shutdown")
def _on_server_shutdown() -> None:
    """Detiene el motor de rutinas proactivas al apagar el servidor."""
    try:
        routine_engine.stop()
    except Exception:
        pass

class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1)
    sender: str = Field(default="default")
    source: Literal["mobile", "dashboard"] = Field(default="mobile")
    chat_id: str | None = None


class AudioRequest(BaseModel):
    audio_path: str = Field(..., min_length=1)
    sender: str = Field(default="default")
    source: Literal["mobile", "dashboard"] = Field(default="mobile")


class ResetRequest(BaseModel):
    sender: str = Field(default="default")


class ModelRequest(BaseModel):
    model: str = Field(..., min_length=1)


class MonitorSelectRequest(BaseModel):
    mode: int


class MonitorCaptureRequest(BaseModel):
    monitor_number: int | None = None




class BrainNoteRequest(BaseModel):
    topic: str = Field(..., min_length=1)
    content: str = Field(..., min_length=1)
    tags: str = Field(default="universidad")


class AlertCreateRequest(BaseModel):
    condition_type: str = Field(..., min_length=1)
    target_value: str = Field(default="")
    message: str = Field(default="")


class RoutineConfigRequest(BaseModel):
    enabled: bool | None = None
    interval_minutes: int | None = Field(default=None, ge=5, le=1440)
    days_ahead: int | None = Field(default=None, ge=1, le=30)


class RoutineRunRequest(BaseModel):
    force_demo_sample: bool = False


class RoutinePrepareWorkspaceRequest(BaseModel):
    task_id: int | None = None
    workspace_dir: str = Field(default="")






class AgentResponse(BaseModel):
    reply: str
    chat_id: str | None = None
    image_path: str | None = None
    images: list[str] = Field(default_factory=list)
    files: list[str] = Field(default_factory=list)
    model: str | None = None
    duration_ms: int | None = None
















def _all_configured_models() -> list[str]:
    from agent_core.provider_keys import list_keys
    if not list_keys():
        return []
    ordered: list[str] = []
    for m in [*GEMINI_MODELS_FAST, *GEMINI_MODELS_COMPLEX, GEMINI_MODEL, *DISCARDED_MODELS, *DEAD_MODELS]:
        if m and m not in ordered:
            ordered.append(m)
    return ordered


@app.get("/")
def root_redirect() -> RedirectResponse:
    """Redirige la raíz al Dashboard interactivo."""
    return RedirectResponse(url="/dashboard")


@app.get("/dashboard", response_class=HTMLResponse)
def serve_dashboard() -> HTMLResponse:
    """Sirve el Panel de Haslo para modo app en Brave."""
    if not DASHBOARD_HTML_PATH.exists():
        raise HTTPException(status_code=404, detail="dashboard.html no encontrado.")
    html = DASHBOARD_HTML_PATH.read_text(encoding="utf-8")
    return HTMLResponse(content=html, headers={"Cache-Control": "no-store"})


@app.get("/api/preview-image")
def get_preview_image(name: str) -> FileResponse:
    """Sirve de forma segura capturas generadas dentro de temp/."""
    safe_name = Path(name).name
    target = (TEMP_DIR / safe_name).resolve()
    if not target.exists() or not target.is_file() or target.parent != TEMP_DIR.resolve():
        raise HTTPException(status_code=404, detail="Imagen no encontrada.")
    return FileResponse(path=str(target), media_type="image/png")


@app.get("/api/generated-files/download")
def download_generated_artifact(rel_path: str) -> FileResponse:
    """Sirve de forma segura un artefacto compilado dentro de generated_projects/."""
    base_resolved = GENERATED_PROJECTS_DIR.resolve()
    target = (base_resolved / rel_path).resolve()
    if (
        not target.exists()
        or not target.is_file()
        or base_resolved not in target.parents
    ):
        raise HTTPException(status_code=404, detail="Archivo generado no encontrado.")
    return FileResponse(path=str(target), filename=target.name)


@app.get("/health")
def health_check() -> dict[str, str]:
    """Verifica el estado del servidor, modelo configurado y hora local en Lima."""
    return {
        "status": "ok",
        "model": GEMINI_MODEL,
        "active_model_mode": agent.forced_model,
        "lima_time": datetime.now(LIMA_TZ).isoformat(),
    }














@app.get("/api/tools/catalog")
def native_tool_catalog():
    from agent_core.tool_catalog import catalog
    from agent_core.tools import ALL_TOOLS
    return catalog(ALL_TOOLS)


@app.get("/api/status")
def api_status(brain_q: str = "") -> dict[str, Any]:
    """Devuelve telemetría, Haslo Móvil, monitores, modelos, Segundo Cerebro, alertas y timeline."""
    now_lima = datetime.now(LIMA_TZ)
    cpu_pct = float(psutil.cpu_percent(interval=None))
    vm = psutil.virtual_memory()
    battery = psutil.sensors_battery()

    if battery is not None:
        battery_info = {
            "available": True,
            "percent": round(float(battery.percent), 1),
            "plugged": bool(battery.power_plugged),
        }
    else:
        battery_info = {
            "available": False,
            "percent": None,
            "plugged": True,
        }

    global_status = "active"

    monitors = _get_monitors_dynamic()
    default_mode = get_default_monitor_mode()
    if monitors and default_mode > len(monitors):
        default_mode = set_default_monitor_mode(0)
    cooldowns = agent.get_active_cooldowns()
    val_status = get_model_validation_status()
    discarded: list[str] = []
    for dm in [*val_status.get("all_discarded", []), *DISCARDED_MODELS, *DEAD_MODELS]:
        if dm and dm not in discarded:
            discarded.append(dm)
    all_models = _all_configured_models()
    alive_models = [m for m in all_models if m not in discarded]

    return {
        "global_status": global_status,
        "lima": {
            "time": now_lima.strftime("%H:%M:%S"),
            "date": now_lima.strftime("%Y-%m-%d"),
            "timezone": "UTC-5 (America/Lima)",
        },
        "mobile": mobile_tunnel.status(),
        "telemetry": {
            "cpu_percent": round(cpu_pct, 1),
            "ram_percent": round(float(vm.percent), 1),
            "ram_used_gb": round(vm.used / (1024**3), 2),
            "ram_total_gb": round(vm.total / (1024**3), 2),
            "battery": battery_info,
        },
        "models": {
            "usage": get_model_usage(),
            "forced_mode": agent.forced_model,
            "last_used_model": agent.last_used_model,
            "all_models": all_models,
            "alive_models": alive_models,
            "discarded_models": discarded,
            "fast_queue": list(GEMINI_MODELS_FAST),
            "complex_queue": list(GEMINI_MODELS_COMPLEX),
            "cooldowns": cooldowns,
            "capabilities": {k: dict(v) for k, v in MODEL_CAPABILITIES.items()},
            "validation": val_status,
        },
        "monitors": {
            "default_mode": default_mode,
            "detected": monitors,
        },
        "workers": agent.get_workers_status(),
        "generated_projects": list_generated_projects(limit=25),
        "second_brain": search_notes(brain_q, limit=30),
        "alerts": watchdog_manager.list_alerts(limit=25),
        "activity": agent.get_activity_log(40),
    }








@app.get("/api/brain")
def list_brain_notes_endpoint(q: str = "", limit: int = 30) -> dict[str, Any]:
    """Lista o busca notas permanentes en el Segundo Cerebro SQLite."""
    notes = search_notes(q, limit=limit)
    return {"status": "ok", "count": len(notes), "notes": notes}


@app.post("/api/brain/save")
def save_brain_note_endpoint(payload: BrainNoteRequest) -> dict[str, Any]:
    """Guarda una nota permanente en SQLite desde el Dashboard."""
    try:
        note = save_note(topic=payload.topic, content=payload.content, tags=payload.tags)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    agent.log_event("memory", "Nota guardada (Segundo Cerebro)", note["topic"])
    return {"status": "ok", "note": note}


@app.delete("/api/brain/{note_id}")
def delete_brain_note_endpoint(note_id: int) -> dict[str, Any]:
    """Elimina una nota del Segundo Cerebro por ID."""
    deleted = delete_note(note_id)
    if not deleted:
        raise HTTPException(status_code=404, detail="Nota no encontrada.")
    agent.log_event("memory", f"Nota #{note_id} eliminada", "Actualizado desde Dashboard")
    return {"status": "ok", "deleted": True}


@app.get("/api/alerts")
def list_alerts_endpoint(limit: int = 25) -> dict[str, Any]:
    """Lista las alertas activas y recientes del Vigilante Proactivo."""
    alerts = watchdog_manager.list_alerts(limit=limit)
    from agent_core.notifications import list_notifications
    notices = list_notifications()["notifications"]
    for row in notices[:max(0, min(limit, 50))]:
        item: dict[str, Any] = {
            "id": -row["id"],
            "condition_type": "aviso",
            "message": row["message"],
            "status": "delivered",
            "detail": row["created_at"],
            "attachments": row["attachments"],
        }
        if row.get("metadata"):
            item["metadata"] = row["metadata"]
        alerts.append(item)
    return {"status": "ok", "count": len(alerts), "alerts": alerts}


@app.get("/api/notebook/tasks")
def notebook_tasks_endpoint() -> list[dict[str, Any]]:
    return routine_engine.calendar_tasks()


@app.get("/api/routines/status")
def routines_status_endpoint() -> dict[str, Any]:
    """Devuelve configuración, estado del daemon, última corrida y tareas preparadas."""
    return {"status": "ok", **routine_engine.get_status()}


@app.post("/api/routines/config")
def routines_config_endpoint(payload: RoutineConfigRequest) -> dict[str, Any]:
    """Actualiza activación, intervalo y ventana de días del motor proactivo."""
    cfg = routine_engine.update_config(
        enabled=payload.enabled,
        interval_minutes=payload.interval_minutes,
        days_ahead=payload.days_ahead,
    )
    return {"status": "ok", "config": cfg}


@app.post("/api/routines/run")
def routines_run_endpoint(payload: RoutineRunRequest | None = None) -> dict[str, Any]:
    """Ejecuta una corrida inmediata del Piloto Académico Automático."""
    force_demo = bool(payload.force_demo_sample) if payload is not None else False
    result = routine_engine.run_now(force_demo_sample=force_demo)
    return {"status": "ok", "result": result.to_dict()}


@app.post("/api/routines/prepare-workspace")
def routines_prepare_workspace_endpoint(payload: RoutinePrepareWorkspaceRequest) -> dict[str, Any]:
    """Valida una tarea registrada en `processed_tasks` y abre su carpeta y plan en la PC."""
    if payload.task_id is None and not payload.workspace_dir.strip():
        raise HTTPException(status_code=400, detail="Debes indicar task_id o workspace_dir.")
    try:
        opened = routine_engine.prepare_workspace(
            task_id=payload.task_id,
            workspace_dir=payload.workspace_dir,
        )
    except LookupError as exc:
        raise HTTPException(status_code=404, detail=str(exc))
    except PermissionError as exc:
        raise HTTPException(status_code=403, detail=str(exc))
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc))
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    return {"status": "ok", **opened}


@app.get("/api/routines/tasks/{task_id}/plan")
def routines_task_plan_endpoint(task_id: int) -> dict[str, Any]:
    """Devuelve el Markdown del plan de acción y archivos de una tarea preparada."""
    try:
        plan_data = routine_engine.get_task_plan(task_id)
    except LookupError as exc:
        raise HTTPException(status_code=404, detail=str(exc))
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc))
    except PermissionError as exc:
        raise HTTPException(status_code=403, detail=str(exc))
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    return {"status": "ok", **plan_data}


@app.post("/api/alerts/create")
def create_alert_endpoint(payload: AlertCreateRequest) -> dict[str, Any]:
    """Crea un vigilante proactivo hacia Haslo Móvil desde el Dashboard."""
    try:
        alert = watchdog_manager.add_alert(
            condition_type=payload.condition_type,
            target_value=payload.target_value,
            message=payload.message,
            dutic_fn=get_dutic_events,
            screenshot_fn=take_screenshot,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    agent.log_event("alert", f"Alerta #{alert['id']} activada", alert["detail"])
    return {"status": "ok", "alert": alert}


@app.delete("/api/alerts/{alert_id}")
def cancel_alert_endpoint(alert_id: int) -> dict[str, Any]:
    """Cancela una alerta activa del vigilante proactivo."""
    if alert_id < 0:
        from agent_core.notifications import delete_notification
        return delete_notification(-alert_id)
    cancelled = watchdog_manager.cancel_alert(alert_id)
    if not cancelled:
        raise HTTPException(status_code=404, detail="Alerta no encontrada o ya finalizada.")
    agent.log_event("alert", f"Alerta #{alert_id} cancelada", "Cancelada desde Dashboard", status="warn")
    return {"status": "ok", "cancelled": True}


@app.post("/model")
def set_model_endpoint(payload: ModelRequest) -> dict[str, str]:
    """Cambia en caliente el modelo preferido (o 'Auto') desde el Dashboard."""
    active = agent.set_forced_model(payload.model)
    return {"status": "ok", "active_model_mode": active}


@app.get("/api/monitors")
def list_monitors_endpoint() -> dict[str, Any]:
    """Devuelve las dimensiones físicas dinámicas (Per-Monitor DPI Aware) de los monitores conectados."""
    monitors = _get_monitors_dynamic()
    return {
        "status": "ok",
        "count": len(monitors),
        "default_mode": get_default_monitor_mode(),
        "monitors": monitors,
    }


@app.post("/api/monitor/select")
def select_monitor_endpoint(payload: MonitorSelectRequest) -> dict[str, Any]:
    """Configura dinámicamente el monitor por defecto entre los actualmente conectados."""
    monitors = _get_monitors_dynamic()
    max_connected = max(1, len(monitors))
    if payload.mode not in (-1, 0, *range(1, max_connected + 1)):
        raise HTTPException(
            status_code=400,
            detail=f"Modo de monitor inválido o desconectado (monitores conectados: {max_connected}).",
        )
    mode = set_default_monitor_mode(payload.mode)
    labels: dict[int, str] = {
        0: "Auto (Monitor de ventana activa)",
        -1: "Panorámica (Todos los monitores)",
    }
    for m in monitors:
        labels[int(m["id"])] = str(m.get("name") or f"Monitor {m['id']}")
    agent.log_event("monitor", "Monitor predeterminado actualizado", labels.get(mode, f"Modo {mode}"))
    return {"status": "ok", "default_mode": mode, "label": labels.get(mode, f"Monitor {mode}")}


@app.post("/api/monitor/capture")
def capture_monitor_preview(payload: MonitorCaptureRequest) -> dict[str, Any]:
    """Toma una captura del monitor elegido y la devuelve lista para previsualización en Dashboard."""
    target = (
        int(payload.monitor_number)
        if payload.monitor_number is not None
        else get_default_monitor_mode()
    )
    res = capture_monitor_image(monitor_number=target, enqueue=False)
    if not res.get("ok"):
        return {
            "ok": False,
            "error": res.get("error", "No se pudo capturar la pantalla."),
        }

    img_path = Path(str(res["path"]))
    b64 = base64.b64encode(img_path.read_bytes()).decode("ascii")
    agent.log_event(
        "monitor",
        f"Previsualización {res['label']}",
        f"{res['width']}x{res['height']}",
    )
    return {
        "ok": True,
        "label": res["label"],
        "monitor_index": res["monitor_index"],
        "total_monitors": res["total_monitors"],
        "width": res["width"],
        "height": res["height"],
        "image_name": img_path.name,
        "image_url": f"/api/preview-image?name={img_path.name}",
        "image_data_url": f"data:image/png;base64,{b64}",
    }














@app.post("/system/shutdown", dependencies=[Depends(require_local)])
def system_shutdown() -> dict[str, str]:
    """Detiene los puentes y apaga el servidor FastAPI."""
    agent.log_event("system", "Apagado total solicitado", "Cerrando puente y servidor", status="warn")
    mobile_tunnel.stop()

    def _delayed_exit() -> None:
        time.sleep(0.35)
        os._exit(0)

    threading.Thread(target=_delayed_exit, daemon=True).start()
    return {"status": "shutting_down", "message": "Sistema apagándose limpiamente."}


def prepare_managed_chat(managed_chat: str, message: str) -> str:
    from google.genai import types
    chat, messages = begin_turn(managed_chat, message)
    sender = "chat-" + managed_chat
    history = []
    from agent_core.chats import chat_workspace
    folder = chat_workspace(managed_chat)
    context = chat["context"]
    if folder:
        context = f"Proyecto de trabajo. Carpeta asociada: {folder}. Ejecuta las tareas de este proyecto en esa carpeta.\n" + context
    if context:
        history.extend([
            types.Content(role="user", parts=[types.Part.from_text(text="Contexto de esta conversación:\n" + context)]),
            types.Content(role="model", parts=[types.Part.from_text(text="Contexto recibido.")]),
        ])
    # Acota el texto enviado al modelo y conserva el historial completo en SQLite.
    remaining = 24000
    selected = []
    for item in reversed(messages):
        text = item["content"][:6000]
        if len(text) > remaining:
            break
        remaining -= len(text)
        selected.append(types.Content(role="model" if item["role"] == "agent" else "user", parts=[types.Part.from_text(text=text)]))
    with agent._lock:
        selected.reverse()
        if selected and selected[0].role == "model":
            selected.pop(0)
        agent.sessions[sender] = history + selected
    return sender

@app.post("/chat", response_model=AgentResponse)
def chat_endpoint(payload: ChatRequest) -> AgentResponse | JSONResponse:
    """Procesa un mensaje de texto enviado desde Haslo Móvil o Dashboard PC."""
    managed_chat = payload.chat_id if payload.source in ("dashboard", "mobile") else None
    if managed_chat:
        payload.sender = prepare_managed_chat(managed_chat, payload.message)
    try:
        result = agent.process_text(
            message=payload.message,
            sender=payload.sender,
            source=payload.source,
        )
        if managed_chat and not result.get("model"):
            from agent_core.local_drafts import create_html_draft
            from agent_core.chats import chat_workspace
            draft = create_html_draft(payload.message, chat_workspace(managed_chat))
            if draft:
                result["reply"] = "Creé una base HTML local en " + draft + ". La IA no pudo completar el diseño solicitado; este archivo es un borrador básico para continuar, no la tarea terminada."
                result["model"] = "local"
        if managed_chat:
            end_turn(managed_chat, result)
        project_chat = result.get("project_chat_id")
        if project_chat:
            if project_chat != managed_chat:
                begin_turn(project_chat, payload.message)
                end_turn(project_chat, result)
            result["chat_id"] = project_chat
        else:
            result["chat_id"] = managed_chat
        return AgentResponse(**result)
    except Exception as exc:
        if managed_chat:
            end_turn(managed_chat, {"reply": "La solicitud falló. Puedes volver a intentarlo.", "model": "error"})
        traceback.print_exc()
        agent.log_event("error", "Error controlado en POST /chat", str(exc), status="error")
        return JSONResponse(
            status_code=200,
            content={
                "reply": f"⚠️ Error interno controlado: {str(exc)}",
                "image_path": None,
                "images": [],
                "files": [],
                "model": "error",
                "duration_ms": 0,
            },
        )


@app.post("/audio", response_model=AgentResponse)
def audio_endpoint(payload: AudioRequest) -> AgentResponse | JSONResponse:
    """Procesa una nota de voz (.ogg) y limpia el archivo temporal tras procesarlo."""
    temp_root = TEMP_DIR.resolve()
    try:
        audio_file = Path(payload.audio_path).resolve()
    except (OSError, ValueError):
        raise HTTPException(status_code=400, detail="Ruta de audio inválida.")

    if not audio_file.is_relative_to(temp_root) or audio_file == temp_root:
        raise HTTPException(
            status_code=403,
            detail="Ruta de audio no permitida: debe ubicarse dentro de temp/.",
        )

    if not audio_file.is_file():
        return JSONResponse(
            status_code=200,
            content={
                "reply": f"⚠️ Archivo de audio no encontrado: {audio_file.name}",
                "image_path": None,
                "images": [],
                "files": [],
                "model": "error",
                "duration_ms": 0,
            },
        )

    managed_chat = None
    if managed_chat:
        payload.sender = prepare_managed_chat(managed_chat, "[Nota de voz enviada por Haslo Móvil]")
    try:
        result = agent.process_audio(
            audio_path=str(audio_file),
            sender=payload.sender,
            source=payload.source,
        )
        if managed_chat:
            end_turn(managed_chat, result)
        return AgentResponse(**result)
    except Exception as exc:
        if managed_chat:
            end_turn(managed_chat, {"reply": "No se pudo procesar la nota de voz.", "model": "error"})
        traceback.print_exc()
        agent.log_event("error", "Error controlado en POST /audio", str(exc), status="error")
        return JSONResponse(
            status_code=200,
            content={
                "reply": f"⚠️ Error interno controlado: {str(exc)}",
                "image_path": None,
                "images": [],
                "files": [],
                "model": "error",
                "duration_ms": 0,
            },
        )
    finally:
        try:
            if audio_file.is_relative_to(temp_root) and audio_file.is_file():
                audio_file.unlink()
        except OSError:
            pass


@app.post("/reset")
def reset_endpoint(payload: ResetRequest) -> dict[str, str]:
    """Reinicia la memoria reciente de conversación para el remitente indicado."""
    agent.reset_session(sender=payload.sender)
    return {"status": "ok", "message": f"Memoria limpiada para '{payload.sender}'."}


if __name__ == "__main__":
    import uvicorn

    host = get_env("HASLO_BIND_HOST", "") or get_env("AGENT_HOST", "127.0.0.1") or "127.0.0.1"
    port = int(get_env("AGENT_PORT", "8000") or "8000")
    uvicorn.run("agent_core.server:app", host=host, port=port, reload=False)
