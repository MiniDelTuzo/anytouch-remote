#!/bin/sh
# AnyTouch Remote PC: tests + exe Windows portable + zip en pc/dist/.
# Uso: ./build.sh            (desde pc/)
#      OUT_DIR=/ruta ./build.sh
set -eu
cd "$(dirname "$0")"
OUT_DIR="${OUT_DIR:-$PWD/dist}"
mkdir -p "$OUT_DIR/AnyTouch-Remote-PC"

go vet ./...
go test ./...
if command -v node >/dev/null 2>&1; then
  node test_panel.js
fi
if command -v python3 >/dev/null 2>&1; then
  TMPBIN="$(mktemp -u /tmp/anytouch-pc-test.XXXXXX)"
  go build -o "$TMPBIN" .
  python3 test_e2e.py "$TMPBIN"
  rm -f "$TMPBIN"
fi

GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags "-s -w" \
  -o "$OUT_DIR/AnyTouch-Remote-PC/AnyTouch-Remote-PC.exe" .
cp README.md "$OUT_DIR/AnyTouch-Remote-PC/LEEME-AnyTouch-Remote-PC.md"

python3 - "$OUT_DIR" <<'PY'
import os, sys, zipfile
out = sys.argv[1]
zip_path = os.path.join(out, "AnyTouch-Remote-PC.zip")
with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as z:
    z.write(os.path.join(out, "AnyTouch-Remote-PC/AnyTouch-Remote-PC.exe"),
            "AnyTouch-Remote-PC/AnyTouch-Remote-PC.exe")
    z.write(os.path.join(out, "AnyTouch-Remote-PC/LEEME-AnyTouch-Remote-PC.md"),
            "AnyTouch-Remote-PC/LEEME-AnyTouch-Remote-PC.md")
print(zip_path)
PY
ls -lh "$OUT_DIR/AnyTouch-Remote-PC.zip" "$OUT_DIR/AnyTouch-Remote-PC/AnyTouch-Remote-PC.exe"
