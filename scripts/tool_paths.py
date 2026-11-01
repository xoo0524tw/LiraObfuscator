"""Resolve build artifacts independently from the current Gradle module layout."""
import json
import os
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def tool_jar(kind, override=None):
    if kind not in ("frontend", "backend"):
        raise ValueError("Unknown Lira tool kind: " + kind)
    configured = override or os.environ.get("LIRA_" + kind.upper() + "_JAR")
    if configured:
        return Path(configured).expanduser().resolve()
    layout = json.loads((ROOT / "tool-layout.json").read_text(encoding="utf-8"))
    if layout.get("schema") != "lira-tool-layout/1":
        raise ValueError("Unsupported Lira tool layout")
    return (ROOT / layout[kind]).resolve()
