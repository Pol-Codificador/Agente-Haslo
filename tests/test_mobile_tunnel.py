import io
import subprocess
import unittest
from unittest.mock import Mock, patch

from fastapi.testclient import TestClient
from agent_core.mobile_tunnel import MobileTunnel
from agent_core.server import app


class TunnelTests(unittest.TestCase):
    def test_address_requires_registered_connection(self):
        tunnel = MobileTunnel()
        process = Mock(stdout=io.StringIO("https://test-haslo.trycloudflare.com\nRegistered tunnel connection\n"))
        tunnel.process = process
        observed = []
        # Capture readiness before EOF invalidates the link.
        class Stream(io.StringIO):
            def __next__(self):
                observed.append(tunnel.status())
                return super().__next__()
        process.stdout = Stream("https://test-haslo.trycloudflare.com\nRegistered tunnel connection\n")
        process.poll.return_value = None
        tunnel.state = "starting"
        tunnel._read(process)
        self.assertEqual(observed[1]["url"], "")
        self.assertEqual(observed[2]["url"], "https://test-haslo.trycloudflare.com")
        self.assertEqual(tunnel.status()["url"], "")

    def test_stop_terminates_only_owned_process(self):
        tunnel = MobileTunnel()
        process = Mock()
        process.poll.return_value = None
        tunnel.process = process
        tunnel.state, tunnel.url = "connected", "https://test.trycloudflare.com"
        self.assertEqual(tunnel.stop()["status"], "stopped")
        process.terminate.assert_called_once()
        self.assertIsNone(tunnel.process)
        self.assertEqual(tunnel.stop()["url"], "")

    def test_cloudflare_cannot_use_local_admin_even_with_local_host(self):
        client = TestClient(app, base_url="http://127.0.0.1:8000")
        for route in ("/api/mobile/tunnel", "/api/mobile/devices", "/api/admin/settings", "/api/keys"):
            response = client.get(route, headers={"CF-Ray": "test", "CF-Connecting-IP": "203.0.113.2"})
            self.assertEqual(response.status_code, 403, route)
