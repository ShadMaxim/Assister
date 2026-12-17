"""List source lines for manual localization review. Run with Python 3."""
import csv
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
EXTENSIONS = {".kt", ".kts", ".xml", ".swift", ".plist", ".m", ".strings", ".ts"}
CYRILLIC = re.compile("[А-Яа-яЁё]")
LATIN = re.compile("[A-Za-z]")


def inventory():
    files = subprocess.check_output(
        ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard",
         "--", "apps", "shared", "supabase/functions"], cwd=ROOT,
    ).decode().split("\0")
    for name in sorted(set(files)):
        path = ROOT / name
        if path.suffix not in EXTENSIONS or not path.is_file():
            continue
        module, _, source = name.partition("/src/")
        if source:
            scope = source.split("/")[0]
        elif "/native/" in name:
            module, source = name.split("/native/", 1)
            scope = source.split("/")[0]
        else:
            module, scope = str(Path(name).parent), "build" if name.endswith(".kts") else "server"
        raw = False
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            multiline = raw
            if path.suffix in {".kt", ".kts"} and line.count('"""') % 2:
                raw = not raw
            value = line.strip()
            if not value or value.startswith(("//", "/*", "* ", "<!--")):
                continue
            if not (multiline or '"' in value or "<string" in value or
                    (path.suffix == ".ts" and ("'" in value or "`" in value))):
                continue
            script = "cyr" if CYRILLIC.search(value) else "lat" if LATIN.search(value) else "other"
            kind = "test" if "test" in scope.lower() else (
                "preview" if "/preview/" in name or value.startswith("@Preview") else "review")
            yield module, scope, kind, script, name, number, value.replace("\t", " ")


if __name__ == "__main__":
    writer = csv.writer(sys.stdout, delimiter="\t", lineterminator="\n", quoting=csv.QUOTE_NONE, quotechar=None)
    writer.writerow(("module", "source", "kind", "script", "path", "line", "code"))
    writer.writerows(inventory())
