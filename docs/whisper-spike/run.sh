#!/bin/bash
set -euo pipefail
if [ "$#" -ne 4 ]; then
    echo "Usage: bash run.sh WHISPER_CLI MODEL WAV_DIRECTORY OUTPUT_DIRECTORY" >&2
    exit 2
fi
cli=$1
model=$2
wav_directory=$3
output_directory=$4
mkdir -p "$output_directory"
expected_sha=60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe
actual_sha=$(shasum -a 256 "$model" | awk '{print $1}')
if [ "$actual_sha" != "$expected_sha" ]; then
    echo "Неверная контрольная сумма модели" >&2
    exit 1
fi
for name in quiet-01 quiet-02 household-01 household-02 pause-01 pause-02 correction-01 correction-02; do
    printf 'Обработка %s\n' "$name"
    /usr/bin/time -l /usr/bin/sandbox-exec -p '(version 1) (allow default) (deny network*)' \
        "$cli" -m "$model" -f "$wav_directory/$name.wav" -l ru -t 4 -ng -nt -np -otxt \
        -of "$output_directory/$name" > "$output_directory/$name.stdout" 2> "$output_directory/$name.log"
done
printf 'WHISPER_T13_OK\n'
