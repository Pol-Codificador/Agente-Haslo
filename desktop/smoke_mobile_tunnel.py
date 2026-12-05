"""Prueba real y temporal del túnel con datos aislados. Nunca imprime URL, código ni token."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import requests


def run():
    root = Path(__file__).resolve().parent.parent
    with tempfile.TemporaryDirectory(prefix="haslo-tunnel-") as directory:
        env = os.environ.copy()
        env.update(HASLO_DATA_DIR=directory, HASLO_BACKEND_PORT="8124")
        process = subprocess.Popen([sys.executable, "-m", "uvicorn", "agent_core.server:app", "--host", "127.0.0.1", "--port", "8124", "--no-access-log"], cwd=root, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        local = "http://127.0.0.1:8124"
        session = requests.Session()
        session.trust_env = False
        def api(path, method="GET"):
            response = session.request(method, local + path, timeout=12)
            response.raise_for_status()
            return response.json()
        try:
            for _ in range(80):
                try:
                    api("/health")
                    break
                except requests.RequestException:
                    time.sleep(.25)
            api("/api/mobile/tunnel/start", "POST")
            deadline = time.monotonic() + 95
            while time.monotonic() < deadline:
                state = api("/api/mobile/tunnel")
                if state["status"] == "connected":
                    break
                if state["status"] == "error":
                    raise RuntimeError(state["detail"])
                time.sleep(1)
            else:
                raise RuntimeError("Tiempo de conexión agotado")
            base = state["url"]
            # Cloudflare DNS can take a few seconds after its connection is registered.
            for _ in range(25):
                try:
                    response = session.get(base + "/api/status", timeout=8)
                    if response.status_code == 403:
                        break
                except requests.RequestException:
                    pass
                time.sleep(1)
            else:
                raise RuntimeError("No se pudo verificar el bloqueo público")
            pairing = api("/api/mobile/pair/start", "POST")
            assert pairing["suggested_urls"] == [base]
            response = session.post(base + "/api/mobile/pair/complete", json={"pair_code": pairing["pair_code"], "device_name": "Prueba temporal"}, timeout=12)
            response.raise_for_status()
            headers = {"Authorization": "Bearer " + response.json()["token"]}
            assert session.get(base + "/api/mobile/ping", headers=headers, timeout=10).status_code == 200
            assert session.get(base + "/api/admin/settings", headers=headers, timeout=10).status_code == 403
            assert session.get(base + "/api/mobile/tunnel", headers=headers, timeout=10).status_code == 403
            assert session.post(base + "/api/mobile/disconnect", headers=headers, timeout=10).status_code == 200
            assert session.get(base + "/api/mobile/ping", headers=headers, timeout=10).status_code == 401
            assert api("/api/mobile/tunnel/stop", "POST")["status"] == "stopped"
            print("PASS: túnel HTTPS, bloqueo sin token, emparejamiento, acceso autenticado, administración bloqueada, revocación y cierre.")
        finally:
            try:
                api("/api/mobile/tunnel/stop", "POST")
                api("/system/shutdown", "POST")
            except requests.RequestException:
                pass
            try:
                process.wait(timeout=8)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


if __name__ == "__main__":
    run()
