"""Prueba del backend empaquetado con datos temporales y sin servicios de pago."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
from urllib.request import Request, urlopen


def run(executable):
    with tempfile.TemporaryDirectory(prefix="haslo-smoke-") as directory:
        env = os.environ.copy()
        env.update(HASLO_DATA_DIR=directory, HASLO_BACKEND_PORT="8123")
        process = subprocess.Popen([str(executable)], env=env, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        def api(path, body=None, method=None):
            request = Request("http://127.0.0.1:8123"+path,
                              data=json.dumps(body).encode() if body is not None else None,
                              headers={"Content-Type": "application/json"},
                              method=method or ("POST" if body is not None else "GET"))
            with urlopen(request, timeout=8) as response:
                return json.load(response)
        try:
            deadline = time.monotonic()+50
            while time.monotonic()<deadline:
                try:
                    api("/health")
                    break
                except Exception:
                    if process.poll() is not None:
                        raise RuntimeError("El backend empaquetado terminó antes de iniciar")
                    time.sleep(0.3)
            else:
                raise RuntimeError("El backend empaquetado no respondió")
            project = api("/api/chats/projects/create", {"title": "Smoke Haslo"})
            chat = api("/api/chats/"+project["chat_id"])
            assert chat["messages"] == []
            reply = api("/chat", {"message": "¿Quién eres?", "sender": "smoke", "source": "dashboard", "chat_id": project["chat_id"]})
            assert "Haslo" in reply["reply"]
            assert len(api("/api/chats/"+project["chat_id"])["messages"]) == 2
            note = api("/api/brain/save", {"topic": "Smoke", "content": "Dato de prueba", "tags": "test"})["note"]
            assert api("/api/brain")["count"] >= 1
            api("/api/brain/"+str(note["id"]), method="DELETE")
            api("/api/chats/projects/"+project["id"], method="DELETE")
            assert api("/api/chats/projects/catalog")["projects"] == []
            assert not api("/api/admin/settings")["credentials_uploaded"]
            assert api("/api/keys") == []
            print("PASS: arranque empaquetado, proyectos, chat persistente, identidad, notas, eliminación y ausencia de secretos.")
        finally:
            process.terminate()
            try:
                process.wait(timeout=8)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


if __name__ == "__main__":
    run(Path(sys.argv[1]).resolve())
