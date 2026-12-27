"""Repository-specific static checks in addition to the JVM architecture test."""

from pathlib import Path
import re

for source in Path("backend").glob("*/src/main/java/**/*.java"):
    text = source.read_text()
    assert not any(line.rstrip() != line for line in text.splitlines()), source
    assert not re.search(
        r"\b(ScriptEngine|SpelExpressionParser|MVEL|eval)\b", text
    ), source
    if "domain" in source.parts and source.name != "Study.java":
        assert not re.search(
            r"System\.|\.now\(|Random\(|java.sql|java.net", text
        ), source
