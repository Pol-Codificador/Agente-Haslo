"""Túnel temporal administrado por Haslo; solo el escritorio controla su ciclo de vida."""
from __future__ import annotations

import atexit
import os
import re
import subprocess
import threading
import time
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException
from agent_core.admin import require_local
from agent_core.config import RESOURCE_DIR

router = APIRouter(prefix="/api/mobile/tunnel", dependencies=[Depends(require_local)])
_URL = re.compile(r"https://[a-z0-9-]+\.trycloudflare\.com\b")


class MobileTunnel:
    def __init__(self):
        self.lock = threading.RLock()
        self.process = None
        self.state = "stopped"
        self.url = ""
        self.detail = "Inicia la conexión para vincular tu app Android."

    def status(self):
        with self.lock:
            if self.process and self.process.poll() is not None and self.state in ("starting", "connected"):
                self.state, self.url = "error", ""
                self.detail = "La conexión se cerró. Puedes volver a iniciarla."
            return {"status": self.state, "url": self.url if self.state == "connected" else "", "detail": self.detail}

    def start(self):
        with self.lock:
            if self.process and self.process.poll() is None:
                return self.status()
            executable = RESOURCE_DIR / "tools" / "cloudflared.exe"
            if not executable.is_file():
                raise HTTPException(503, "Falta el componente de conexión. Ejecuta build_haslo.ps1 para incluirlo en la app.")
            port = int(os.environ.get("HASLO_BACKEND_PORT", "8000"))
            self.process = subprocess.Popen(
                [str(executable), "tunnel", "--no-autoupdate", "--url", f"http://127.0.0.1:{port}"],
                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace",
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
                cwd=str(executable.parent),
            )
            self.state, self.url, self.detail = "starting", "", "Creando enlace seguro…"
            process = self.process
            threading.Thread(target=self._read, args=(process,), daemon=True).start()
            threading.Thread(target=self._deadline, args=(process,), daemon=True).start()
            return self.status()

    def _read(self, process):
        address, registered = "", False
        try:
            for line in process.stdout:
                match = _URL.search(line)
                if match:
                    address = match.group(0)
                registered |= "Registered tunnel connection" in line
                with self.lock:
                    if self.process is not process:
                        break
                    if address and registered:
                        self.url, self.state = address, "connected"
                        self.detail = "Conexión activa. Escanea el QR desde Haslo Android."
        finally:
            process.stdout.close()
            with self.lock:
                if self.process is process and self.state != "stopped":
                    self.state, self.url = "error", ""
                    self.detail = "El enlace se cerró. Revisa Internet y vuelve a iniciarlo."

    def _deadline(self, process):
        try:
            process.wait(timeout=90)
        except subprocess.TimeoutExpired:
            with self.lock:
                if self.process is process and self.state == "starting":
                    process.terminate()
                    self.state, self.url = "error", ""
                    self.detail = "No se pudo crear el enlace. Revisa Internet y vuelve a intentarlo."

    def stop(self):
        with self.lock:
            process, self.process = self.process, None
            self.state, self.url, self.detail = "stopped", "", "Conexión detenida. El enlace anterior ya no está disponible."
        if process and process.poll() is None:
            process.terminate()
            try:
                process.wait(timeout=5)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=5)
        return self.status()


tunnel = MobileTunnel()
atexit.register(tunnel.stop)


@router.get("")
def tunnel_status():
    return tunnel.status()


@router.post("/start")
def start_tunnel():
    return tunnel.start()


@router.post("/stop")
def stop_tunnel():
    from agent_core.mobile_auth import _LOCK, _PAIR_CODES
    result = tunnel.stop()
    with _LOCK:
        _PAIR_CODES.clear()
    return result
