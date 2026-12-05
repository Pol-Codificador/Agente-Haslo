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
