#!/bin/sh
set -eu
probe_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
app="$probe_dir/build/compose/binaries/main/app/AssisterComposeProbe.app"
helper="$app/Contents/MacOS/PermissionHelper.app"
mkdir -p "$helper/Contents/MacOS"
cp "$probe_dir/../Info.plist" "$helper/Contents/Info.plist"
/usr/libexec/PlistBuddy -c 'Set :CFBundleIdentifier app.assister.composepermissions.helper' "$helper/Contents/Info.plist"
swiftc -module-cache-path "$probe_dir/build/swift-cache" "$probe_dir/../Main.swift" -o "$helper/Contents/MacOS/AssisterPermissions"
codesign --force --sign - --options runtime --entitlements "$probe_dir/../entitlements.plist" "$helper"
codesign --force --sign - --options runtime --entitlements "$probe_dir/../jvm-probe/entitlements.plist" "$app"
codesign --verify --deep --strict "$app"
printf 'Пакет готов: %s\n' "$app"
