import argparse
import json
from pathlib import Path
import shutil
import subprocess
import tempfile


def generate(corpus_path: Path, output_dir: Path, voice: str) -> None:
    ffmpeg = shutil.which("ffmpeg")
    if ffmpeg is None:
        raise SystemExit("Установите ffmpeg для подготовки WAV.")
    corpus = json.loads(corpus_path.read_text(encoding="utf-8"))
    cases = {case["id"]: case for case in corpus["cases"]}
    output_dir.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="assister-tts-") as staging:
        temporary = Path(staging)
        for index, clip in enumerate(corpus["audioPlan"]):
            phrase = cases[clip["caseId"]]["text"]
            variant = clip["condition"]
            if variant == "pause":
                pause_after = clip["pauseAfter"]
                assert phrase.count(pause_after) == 1, clip["id"]
                phrase = phrase.replace(pause_after, f"{pause_after} [[slnc {clip['pauseDurationMs']}]]", 1)
            source = temporary / "source.txt"
            source.write_text(phrase, encoding="utf-8")
            aiff = temporary / f"{clip['id']}.aiff"
            subprocess.run(["/usr/bin/say", "-v", voice, "-r", "160", "-f", str(source), "-o", str(aiff)], check=True)
            command = [ffmpeg, "-v", "error", "-nostdin", "-y", "-i", str(aiff)]
            if variant == "householdNoise":
                noise = f"anoisesrc=color=pink:amplitude=0.035:sample_rate=16000:seed={1708 + index}"
                command.extend([
                    "-f", "lavfi", "-i", noise,
                    "-filter_complex", "[0:a][1:a]amix=inputs=2:duration=first:normalize=0",
                ])
            wav = temporary / f"{clip['id']}.wav"
            command.extend(["-ar", "16000", "-ac", "1", "-c:a", "pcm_s16le", str(wav)])
            subprocess.run(command, check=True)
            destination = output_dir / wav.name
            shutil.copyfile(wav, destination)
            print(destination)


def main() -> None:
    parser = argparse.ArgumentParser(description="Создать локальные синтетические WAV для T08 на macOS.")
    parser.add_argument("output_dir", type=Path)
    parser.add_argument("--voice", default="Milena")
    parser.add_argument("--corpus", type=Path, default=Path(__file__).with_name("corpus.json"))
    args = parser.parse_args()
    generate(args.corpus, args.output_dir, args.voice)


if __name__ == "__main__":
    main()
