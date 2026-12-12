from .base import Tool, ToolContext, ToolRegistry, ToolResult  # noqa: F401
from .data import DatabaseTool, GuardTool, MemoryTool
from .device import AndroidTool, AutomationTool
from .files import FilesTool
from .git import GitTool
from .llm import LlmTool
from .shell import ShellTool
from .web import BrowserTool, HttpTool


def builtin_tools(secrets) -> list[Tool]:
    return [FilesTool(), ShellTool(), GitTool(), DatabaseTool(), MemoryTool(), GuardTool(), HttpTool(), BrowserTool(),
            AndroidTool(), AutomationTool(), LlmTool(secrets)]
__all__ = ["Tool", "ToolContext", "ToolRegistry", "ToolResult", "builtin_tools"]
