#!/usr/bin/env bash
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$(cd "$(dirname "$0")" && pwd)/www"
rm -rf "$DEST"
mkdir -p "$DEST"
cp "$ROOT"/index.html "$ROOT"/menu.html "$ROOT"/barista.html "$ROOT"/payment.html "$ROOT"/owner.html "$ROOT"/sw.js "$ROOT"/version.json "$DEST"/
cp -r "$ROOT"/assets "$DEST"/assets
echo "Copied web assets to $DEST"
