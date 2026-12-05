import unittest
from fastapi import HTTPException
from starlette.requests import Request
from agent_core.admin import require_local


class LocalAccessTests(unittest.TestCase):
    def request(self, host, origin=None):
        headers = [(b"host", host.encode())]
        if origin:
            headers.append((b"origin", origin.encode()))
        return Request({"type": "http", "method": "POST", "path": "/", "scheme": "http",
                        "headers": headers, "query_string": b"", "client": ("127.0.0.1", 1234),
                        "server": ("127.0.0.1", 8000)})

    def test_native_local_request_is_allowed(self):
        require_local(self.request("127.0.0.1:8000"))

    def test_external_origin_cannot_access_local_api(self):
        with self.assertRaises(HTTPException):
            require_local(self.request("127.0.0.1:8000", "https://example.test"))

    def test_dns_rebinding_host_is_rejected(self):
        with self.assertRaises(HTTPException):
            require_local(self.request("example.test:8000", "http://example.test:8000"))
