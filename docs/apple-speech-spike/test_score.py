import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent


class ScoreTest(unittest.TestCase):
    def setUp(self):
        corpus = json.loads((HERE.parent / "voice-corpus/corpus.json").read_text())
        cases = {case["id"]: case["text"] for case in corpus["cases"]}
        self.rows = [
            dict(engine=engine, context=context, id=item["id"],
                 text=cases[item["caseId"]], elapsedSeconds=0.1)
            for engine in ("SpeechAnalyzer", "SFSpeechRecognizer")
            for context in (False, True) for item in corpus["audioPlan"]
        ]

    def score(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "results.json"
            path.write_text(json.dumps(dict(completed=True, rows=self.rows)))
            return subprocess.run([sys.executable, HERE / "score.py", path, folder],
                                  capture_output=True, text=True)

    def test_separate_passes(self):
        self.rows[0]["text"] += " лишнее"
        result = self.score()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.count("all: 0/64"), 3)
        self.assertIn("all: 1/64", result.stdout)

    def test_failures_do_not_improve_wer(self):
        self.rows.pop()
        self.rows[0]["error"] = "timeout"
        result = self.score()
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout.count("Incomplete pass"), 2)
        self.assertEqual(result.stdout.count("all: 0/64"), 2)


if __name__ == "__main__":
    unittest.main()
