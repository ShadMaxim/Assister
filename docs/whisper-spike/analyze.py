import json
import sys
import unicodedata
from collections import defaultdict
from pathlib import Path

if len(sys.argv) != 3:
    raise SystemExit("Usage: python3 analyze.py CORPUS_JSON OUTPUT_DIRECTORY")

corpus = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
output_directory = Path(sys.argv[2])
cases = {case["id"]: case for case in corpus["cases"]}


def words(text):
    normalized = unicodedata.normalize("NFC", text).lower().replace("ё", "е")
    without_punctuation = "".join(
        " " if unicodedata.category(char).startswith("P") else char
        for char in normalized
    )
    return without_punctuation.split()


def error_count(reference, actual):
    previous = list(range(len(actual) + 1))
    for row, expected in enumerate(reference, 1):
        current = [row]
        for column, word in enumerate(actual, 1):
            current.append(min(current[-1] + 1, previous[column] + 1, previous[column - 1] + (expected != word)))
        previous = current
    return previous[-1]


totals = defaultdict(lambda: [0, 0])
for sample in corpus["audioPlan"]:
    name = sample["id"]
    reference = words(cases[sample["caseId"]]["text"])
    actual = words((output_directory / (name + ".txt")).read_text(encoding="utf-8"))
    errors = error_count(reference, actual)
    for group in [name.rsplit("-", 1)[0], "all"]:
        totals[group][0] += errors
        totals[group][1] += len(reference)
    print(f"{name}: {errors}/{len(reference)}")

for group, (errors, count) in totals.items():
    print(f"{group}: {errors}/{count} = {100 * errors / count:.1f}%")
