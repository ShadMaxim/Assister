#!/bin/sh
set -eu
probe_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
work_dir=${1:-/tmp/assister-jvm-permissions-probe}
mkdir -p "$work_dir/input" "$work_dir/output"
javac -d "$work_dir/input" "$probe_dir/Bridge.java"
jar --create --file "$work_dir/input/bridge.jar" --main-class Bridge -C "$work_dir/input" Bridge.class
jpackage --type app-image --input "$work_dir/input" --dest "$work_dir/output" --name AssisterJVMBridge --main-jar bridge.jar --main-class Bridge --mac-package-identifier app.assister.jvmbridge
app="$work_dir/output/AssisterJVMBridge.app"
helper="$app/Contents/MacOS/PermissionHelper.app"
mkdir -p "$helper/Contents/MacOS"
cp "$probe_dir/../Info.plist" "$helper/Contents/Info.plist"
/usr/libexec/PlistBuddy -c 'Set :CFBundleIdentifier app.assister.jvmbridge.helper' "$helper/Contents/Info.plist"
swiftc -module-cache-path "$work_dir/cache" "$probe_dir/../Main.swift" -o "$helper/Contents/MacOS/AssisterPermissions"
codesign --force --sign - --options runtime --entitlements "$probe_dir/../entitlements.plist" "$helper"
/usr/libexec/PlistBuddy -c 'Add :NSSpeechRecognitionUsageDescription string Проверка распознавания речи Assister' "$app/Contents/Info.plist"
/usr/libexec/PlistBuddy -c 'Set :NSMicrophoneUsageDescription Проверка микрофона Assister' "$app/Contents/Info.plist"
codesign --force --sign - --options runtime --entitlements "$probe_dir/entitlements.plist" "$app"
codesign --verify --deep --strict "$app"
printf 'Пакет готов: %s\n' "$app"
