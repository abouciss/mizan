#!/usr/bin/env bash
# Fetches what CI built on macOS for the iPhone app: Shared.xcframework (the Kotlin side)
# and the Compose resources (fonts). Puts them where Package.swift and xtool.yml expect.
#
#   scripts/fetch-framework.sh            # latest main, from the ios-latest release
#   scripts/fetch-framework.sh 1234567    # the daybook-ios artifact of a given CI run id
set -euo pipefail

app_dir="$(cd "$(dirname "$0")/.." && pwd)"
repo="$(cd "$app_dir" && gh repo view --json nameWithOwner -q .nameWithOwner)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

if [[ $# -gt 0 ]]; then
  gh run download "$1" --repo "$repo" --name daybook-ios --dir "$tmp"
else
  gh release download ios-latest --repo "$repo" --pattern daybook-ios.zip --dir "$tmp"
fi

mkdir -p "$tmp/unpacked"
unzip -q "$tmp/daybook-ios.zip" -d "$tmp/unpacked"

rm -rf "$app_dir/Frameworks/Shared.xcframework" "$app_dir/Resources/compose-resources"
mkdir -p "$app_dir/Frameworks" "$app_dir/Resources"
cp -R "$tmp/unpacked/Frameworks/Shared.xcframework" "$app_dir/Frameworks/"
cp -R "$tmp/unpacked/Resources/compose-resources" "$app_dir/Resources/"

built="$(cat "$tmp/unpacked/COMMIT")"
echo "Fetched the iOS framework built from commit ${built:0:7}."
local_head="$(git -C "$app_dir" rev-parse HEAD 2>/dev/null || true)"
if [[ -n "$local_head" && "$local_head" != "$built" ]]; then
  echo "Your checkout is at ${local_head:0:7}: Kotlin changes made since ${built:0:7} reach the app once CI has built them."
fi
