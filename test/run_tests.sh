#!/usr/bin/env bash
# Prueba el servidor real (mismo código que el APK) en la JVM + cliente WS crudo,
# el suavizado del cursor (JVM) y la lógica JS del panel (Node con stubs DOM).
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -n "${JAVA_HOME:-}" ]; then export JAVA_HOME; export PATH="$JAVA_HOME/bin:$PATH"; fi
TMP="$(mktemp -d)"
trap 'kill ${PID:-} 2>/dev/null || true; rm -rf "$TMP"' EXIT
mkdir -p "$TMP/classes"
javac -encoding UTF-8 -d "$TMP/classes" \
  app/src/main/java/com/buzo/touch/Brand.java \
  app/src/main/java/com/buzo/touch/JsonMini.java \
  app/src/main/java/com/buzo/touch/WsServer.java \
  app/src/main/java/com/buzo/touch/CursorSmoothing.java \
  app/src/main/java/com/buzo/touch/DragStateMachine.java \
  app/src/main/java/com/buzo/touch/DeviceProfile.java \
  app/src/main/java/com/buzo/touch/SetupGuide.java \
  test/Harness.java \
  test/TestSmoothing.java \
  test/TestDrag.java \
  test/TestDeviceSetup.java
java -cp "$TMP/classes" TestSmoothing
java -cp "$TMP/classes" TestDrag
java -cp "$TMP/classes" TestDeviceSetup
node test/test_panel.js
java -cp "$TMP/classes" Harness app/src/main/assets/panel.html 18765 123456 "$TMP/cmds.log" \
  > "$TMP/harness.log" 2>&1 &
PID=$!
sleep 1
python3 test/test_server.py "$TMP/cmds.log"
