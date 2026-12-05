import tempfile
import unittest
from pathlib import Path
from unittest import mock

from fastapi import HTTPException
from fastapi.testclient import TestClient
from starlette.requests import Request

from agent_core import memory_vault, mobile_auth, mobile_files
from agent_core.server import app


class MobileApiTests(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp_root = Path(self._tmp.name)
        self.db_path = self.tmp_root / "test_mobile.db"
        self.projects_dir = self.tmp_root / "generated_projects"
        self.projects_dir.mkdir(parents=True, exist_ok=True)
        self._db_patch = mock.patch.object(memory_vault, "DB_PATH", self.db_path)
        self._roots_patch = mock.patch.object(
            mobile_files,
            "allowed_roots",
            return_value=[
                {
                    "id": "projects",
                    "label": "Proyectos Haslo",
                    "path": str(self.projects_dir.resolve()),
                    "exists": True,
                }
            ],
        )
        self._db_patch.start()
        self._roots_patch.start()
        mobile_auth._PAIR_CODES.clear()
        self.client = TestClient(app, base_url="http://127.0.0.1:8000")

    def tearDown(self):
        self._roots_patch.stop()
        self._db_patch.stop()
        self._tmp.cleanup()

    def _remote_request(self, path: str, method: str = "GET", token: str = "") -> Request:
        headers = [(b"host", b"100.64.0.12:8000")]
        if token:
            headers.append((b"authorization", f"Bearer {token}".encode()))
        return Request(
            {
                "type": "http",
                "method": method,
                "path": path,
                "scheme": "http",
                "headers": headers,
                "query_string": b"",
                "client": ("100.64.0.99", 54321),
                "server": ("100.64.0.12", 8000),
            }
        )

    def test_live_revision_and_images_use_shared_history(self):
        from agent_core import chats
        from PIL import Image
        first = self.client.get("/api/sync", params={"wait": 0}).json()["revision"]
        chat = self.client.post("/api/chats", json={"title": "Sincronizado"}).json()["id"]
        second = self.client.get("/api/sync", params={"after": first, "wait": 0}).json()["revision"]
        self.assertNotEqual(first, second)
        image = self.projects_dir / "preview.png"
        Image.new("RGB", (20, 20), "blue").save(image)
        with mock.patch.object(chats, "_name_first_conversation"):
            chats.begin_turn(chat, "Muestra la imagen")
            chats.end_turn(chat, {"reply": "Aquí está", "images": [str(image)]})
        history = self.client.get("/api/chats/" + chat).json()["messages"]
        self.assertEqual(len(history), 2)
        self.assertIn(str(image).replace("\\", "\\\\"), history[-1]["meta"])
        preview = self.client.get("/api/chat-image", params={"path": str(image)})
        self.assertEqual(preview.status_code, 200)
        self.assertEqual(preview.headers["cache-control"], "no-store")
        self.assertEqual(self.client.get("/api/chat-image", params={"path": str(self.projects_dir / ".env")}).status_code, 403)

    def test_live_wait_returns_when_another_client_writes(self):
        from agent_core import chats
        import threading
        before = self.client.get("/api/sync", params={"wait": 0}).json()["revision"]
        worker = threading.Timer(.15, lambda: chats.create_chat(chats.ChatEdit(title="Desde otro cliente")))
        worker.start()
        try:
            response = self.client.get("/api/sync", params={"after": before, "wait": 2})
            self.assertEqual(response.status_code, 200)
            self.assertNotEqual(response.json()["revision"], before)
        finally:
            worker.join()

    def test_upload_preserves_previous_file_and_blocks_signing_keys(self):
        existing = self.projects_dir / "note.txt"
        existing.write_text("Anterior", encoding="utf-8")
        result = self.client.post("/api/mobile/files/upload", data={"directory": str(self.projects_dir)}, files={"file": ("note.txt", b"Nuevo", "text/plain")})
        self.assertEqual(result.status_code, 200)
        self.assertEqual(existing.read_text(), "Nuevo")
        self.assertEqual(existing.with_name("note.txt.bak").read_text(), "Anterior")
        self.assertEqual(self.client.get("/api/mobile/files/download", params={"path": str(self.projects_dir / "private.jks")}).status_code, 403)

    def test_notifications_are_available_to_mobile_without_message_delivery(self):
        from agent_core.notifications import publish_notification
        publish_notification("Recordatorio de estudio")
        notices = self.client.get("/api/notifications").json()["notifications"]
        self.assertEqual(notices[0]["message"], "Recordatorio de estudio")
        alerts = self.client.get("/api/alerts").json()["alerts"]
        notice = next(row for row in alerts if row["condition_type"] == "aviso")
        self.assertLess(notice["id"], 0)
        self.assertEqual(self.client.delete("/api/alerts/" + str(notice["id"])).status_code, 200)
        self.assertEqual(self.client.get("/api/notifications").json()["notifications"], [])

    def test_disconnect_revokes_only_calling_phone(self):
        def pair(name):
            code = self.client.post("/api/mobile/pair/start").json()["pair_code"]
            return self.client.post("/api/mobile/pair/complete", json={"pair_code": code, "device_name": name}).json()["token"]
        first, second = pair("Primero"), pair("Segundo")
        headers = {"Authorization": "Bearer " + first, "CF-Ray": "test"}
        self.assertEqual(self.client.get("/api/mobile/devices", headers=headers).status_code, 403)
        self.assertEqual(self.client.post("/api/mobile/disconnect", headers=headers).status_code, 200)
        self.assertEqual(self.client.get("/api/mobile/ping", headers=headers).status_code, 401)
        self.assertEqual(self.client.get("/api/mobile/ping", headers={"Authorization": "Bearer " + second}).status_code, 200)

    def test_pairing_lifecycle_and_token_revocation(self):
        started = self.client.post("/api/mobile/pair/start")
        self.assertEqual(started.status_code, 200)
        code = started.json()["pair_code"]
        self.assertTrue(code.startswith("HSL-"))

        qr_resp = self.client.get("/api/mobile/pair/qr")
        self.assertIn(qr_resp.status_code, (200, 503))
        if qr_resp.status_code == 200:
            self.assertEqual(qr_resp.headers["content-type"], "image/png")

        completed = self.client.post(
            "/api/mobile/pair/complete",
            json={"pair_code": code, "device_name": "Pixel Haslo"},
        )
        self.assertEqual(completed.status_code, 200)
        data = completed.json()
        token = data["token"]
        device_id = data["device_id"]

        # Single-use code must not work twice.
        reused = self.client.post(
            "/api/mobile/pair/complete",
            json={"pair_code": code, "device_name": "Intruso"},
        )
        self.assertEqual(reused.status_code, 401)

        # Remote access succeeds with valid Bearer token.
        mobile_auth.app_access_guard(self._remote_request("/api/mobile/ping", token=token))

        ping = self.client.get("/api/mobile/ping", headers={"Authorization": f"Bearer {token}"})
        self.assertEqual(ping.status_code, 200)
        self.assertTrue(ping.json()["authenticated"])
        self.assertEqual(ping.json()["device_name"], "Pixel Haslo")

        # Unpaired remote access is blocked.
        with self.assertRaises(HTTPException) as ctx:
            mobile_auth.app_access_guard(self._remote_request("/api/status"))
        self.assertEqual(ctx.exception.status_code, 403)

        # Invalid Bearer token returns 401.
        with self.assertRaises(HTTPException) as ctx_bad:
            mobile_auth.app_access_guard(self._remote_request("/api/status", token="invalid-token-1234567890"))
        self.assertEqual(ctx_bad.exception.status_code, 401)

        # Revocation invalidates token immediately.
        revoked = self.client.delete(f"/api/mobile/devices/{device_id}")
        self.assertEqual(revoked.status_code, 200)
        self.assertIsNone(mobile_auth.is_valid_mobile_token(token))

    def test_mobile_files_crud_and_security_sandbox(self):
        roots = self.client.get("/api/mobile/files/roots")
        self.assertEqual(roots.status_code, 200)
        self.assertEqual(len(roots.json()["roots"]), 1)

        note_path = self.projects_dir / "apuntes.md"
        first_write = self.client.put(
            "/api/mobile/files/content",
            json={"path": str(note_path), "content": "Version 1"},
        )
        self.assertEqual(first_write.status_code, 200)
        self.assertTrue(note_path.is_file())

        # Second write creates .bak backup.
        second_write = self.client.put(
            "/api/mobile/files/content",
            json={"path": str(note_path), "content": "Version 2"},
        )
        self.assertEqual(second_write.status_code, 200)
        self.assertTrue(Path(second_write.json()["backup_path"]).is_file())

        read_back = self.client.get("/api/mobile/files/read", params={"path": str(note_path)})
        self.assertEqual(read_back.status_code, 200)
        self.assertEqual(read_back.json()["content"], "Version 2")

        listed = self.client.get("/api/mobile/files/list", params={"path": str(self.projects_dir)})
        self.assertEqual(listed.status_code, 200)
        names = [item["name"] for item in listed.json()["items"]]
        self.assertIn("apuntes.md", names)

        uploaded = self.client.post(
            "/api/mobile/files/upload",
            data={"directory": str(self.projects_dir)},
            files={"file": ("tarea.txt", b"Hola desde Android", "text/plain")},
        )
        self.assertEqual(uploaded.status_code, 200)
        self.assertEqual((self.projects_dir / "tarea.txt").read_text(encoding="utf-8"), "Hola desde Android")

        # Protected files and outside paths must be rejected with 403.
        env_attempt = self.client.put(
            "/api/mobile/files/content",
            json={"path": str(self.projects_dir / ".env"), "content": "SECRET=1"},
        )
        self.assertEqual(env_attempt.status_code, 403)

        escape_attempt = self.client.get("/api/mobile/files/list", params={"path": "C:\\Windows"})
        self.assertEqual(escape_attempt.status_code, 403)


if __name__ == "__main__":
    unittest.main()
