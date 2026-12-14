"""Score complete passes with the same WER implementation as T13."""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

here = Path(__file__).resolve().parent
corpus = here.parent / "voice-corpus/corpus.json"
samples = json.loads(corpus.read_text())["audioPlan"]
report = json.loads(Path(sys.argv[1]).read_text())
print({key: value for key, value in report.items() if key != "rows"})
if not report.get("completed"):
    raise SystemExit("Incomplete run")
audio = Path(sys.argv[2])
failed = False
for engine in sorted({row["engine"] for row in report["rows"]}):
    for context in (False, True):
        rows = [r for r in report["rows"] if r["engine"] == engine and r["context"] == context]
        print(engine, "context =", context, flush=True)
        if sorted(r["id"] for r in rows) != sorted(s["id"] for s in samples) or any("error" in r for r in rows):
            print("Incomplete pass", [(r["id"], r.get("error")) for r in rows if "error" in r])
            failed = True
            continue
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            data = json.loads(corpus.read_text())
            cases = {case["id"]: case for case in data["cases"]}
            for sample in samples:
                override = audio / (sample["id"] + ".txt")
                if override.exists():
                    cases[sample["caseId"]]["text"] = override.read_text()
            reference = target / "reference.json"
            reference.write_text(json.dumps(data))
            for row in rows:
                (target / (row["id"] + ".txt")).write_text(row["text"])
            times = [r["elapsedSeconds"] for r in rows]
            print(f"{min(times):.3f}–{max(times):.3f} s", flush=True)
            subprocess.run([sys.executable, here.parent / "whisper-spike/analyze.py", reference, target], check=True)
sys.exit(int(failed))
