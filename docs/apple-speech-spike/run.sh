#!/bin/bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
root="${TMPDIR:-/private/tmp}/assister-t12-$UID"
mkdir -p "$root"
app="$root/AssisterT12.app"
if [[ ${1:-} == build ]]; then
    mkdir -p "$app/Contents/MacOS"
    xcrun swiftc -module-cache-path "$root/cache" Probe.swift Analyzer.swift Live.swift -o "$app/Contents/MacOS/Probe"
    cat > "$app/Contents/Info.plist" <<'PLIST'
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>Probe</string>
<key>CFBundleIdentifier</key><string>app.assister.t12</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleVersion</key><string>1</string>
<key>NSSpeechRecognitionUsageDescription</key><string>Локальная проверка распознавания команд Assister.</string>
<key>NSMicrophoneUsageDescription</key><string>Замер задержки голосовой команды Assister.</string>
</dict></plist>
PLIST
    echo '<plist version="1.0"><dict><key>com.apple.security.device.audio-input</key><true/></dict></plist>' > "$root/audio.plist"
    codesign --force --options runtime --sign - --entitlements "$root/audio.plist" "$app"
    codesign --verify --deep --strict --verbose "$app"
    exit
fi
corpus="${ASSISTER_VOICE_CORPUS_DIR:-$PWD/../voice-corpus/local-audio/live}"
label=${1:-unknown}
locale=${2:-ru-RU}
shift "$(( $# < 2 ? $# : 2 ))"
ids=()
for file in "$corpus"/{quiet,household,pause,correction}-0{1,2}.wav; do
    [[ -r "$file" ]] || { echo "Missing $file" >&2; exit 1; }
    id=${file##*/}
    ids+=("${id%.wav}")
done
out=$(mktemp -d "$root/run.XXXXXXXX")/results.json
echo "$out"
open -n -W "$app" --args "$corpus" "$out" "$locale" "$label" "${ids[@]}" "$@"
python3 score.py "$out" "$corpus"
