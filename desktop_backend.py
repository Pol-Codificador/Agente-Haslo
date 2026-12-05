"""Backend local distribuible de Haslo. No incluye datos personales."""
import os
import sys
from pathlib import Path

if __name__ == "__main__":
    if len(sys.argv) == 2 and sys.argv[1].endswith(".py"):
        # Support the existing generated-document worker when frozen.
        import runpy
        runpy.run_path(sys.argv[1], run_name="__main__")
    else:
        bind_host = os.environ.get("HASLO_BIND_HOST", "127.0.0.1").strip() or "127.0.0.1"
        os.environ["AGENT_HOST"] = bind_host
        port = int(os.environ.get("HASLO_BACKEND_PORT", "8000"))
        os.environ["AGENT_PORT"] = str(port)
        root = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent))
        node = root / "node.exe"
        if node.exists():
            os.environ["HASLO_NODE_EXE"] = str(node)
        if sys.stdout is None or sys.stderr is None:
            import tempfile
            log = open(Path(tempfile.gettempdir()) / "haslo-runtime.log", "a", encoding="utf-8")
            sys.stdout = sys.stderr = log
        import uvicorn
        from agent_core.server import app
        uvicorn.run(app, host=bind_host, port=port, log_level="warning")
