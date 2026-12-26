#!/usr/bin/env bash
# Compila AnyTouch Remote sin Gradle: aapt2 + javac + d8 + zipalign + apksigner.
# Requisitos: JDK 17 y Android SDK (platform android-34, build-tools 34.0.0).
# Puedes apuntar a los tuyos con JAVA_HOME y ANDROID_SDK.
set -euo pipefail
cd "$(dirname "$0")"

# Toolchain: JAVA_HOME / ANDROID_SDK (o ANDROID_HOME) si los defines; si no,
# se usa el JDK del PATH y ubicaciones habituales del Android SDK.
if [ -n "${JAVA_HOME:-}" ]; then export JAVA_HOME; export PATH="$JAVA_HOME/bin:$PATH"; fi
ANDROID_SDK="${ANDROID_SDK:-${ANDROID_HOME:-}}"
if [ -z "$ANDROID_SDK" ]; then
  for candidate in "$HOME/Android/Sdk" "$HOME/Library/Android/sdk" "/usr/lib/android-sdk" "/opt/android-sdk"; do
    if [ -d "$candidate" ]; then ANDROID_SDK="$candidate"; break; fi
  done
fi
BT="$ANDROID_SDK/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_SDK/platforms/android-34/android.jar"
ZXING_VERSION="3.5.3"
ZXING="libs/zxing-core-$ZXING_VERSION.jar"
ZXING_URL="https://repo1.maven.org/maven2/com/google/zxing/core/$ZXING_VERSION/core-$ZXING_VERSION.jar"
ZXING_SHA256="8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82"
OUT_APK="${OUT_APK:-$(pwd)/AnyTouch-Remote-v5.apk}"

JAVAC="$(command -v javac || true)"
KEYTOOL="$(command -v keytool || true)"
for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$ANDROID_JAR"; do
  [ -e "$f" ] || { echo "Falta: $f (revisa JAVA_HOME / ANDROID_SDK)"; exit 1; }
done
[ -n "$JAVAC" ] || { echo "Falta javac: instala JDK 17 o define JAVA_HOME"; exit 1; }
[ -n "$KEYTOOL" ] || { echo "Falta keytool: instala JDK 17 o define JAVA_HOME"; exit 1; }

# Dependencia ZXing: no se versiona el jar en el repo; se descarga de
# Maven Central y se verifica su SHA-256 antes de compilar.
sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1;
  elif command -v shasum >/dev/null 2>&1; then shasum -a 256 "$1" | cut -d' ' -f1;
  else python3 -c 'import hashlib,sys; print(hashlib.sha256(open(sys.argv[1],"rb").read()).hexdigest())' "$1"; fi
}
if [ ! -f "$ZXING" ] || [ "$(sha256_of "$ZXING")" != "$ZXING_SHA256" ]; then
  echo "== Descargando ZXing core $ZXING_VERSION desde Maven Central =="
  mkdir -p libs
  TMP_JAR="$(mktemp)"
  trap 'rm -f "$TMP_JAR"' EXIT
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "$ZXING_URL" -o "$TMP_JAR"
  elif command -v wget >/dev/null 2>&1; then
    wget -q "$ZXING_URL" -O "$TMP_JAR"
  else
    python3 -c 'import sys,urllib.request; urllib.request.urlretrieve(sys.argv[1], sys.argv[2])' "$ZXING_URL" "$TMP_JAR"
  fi
  ACTUAL_SHA256="$(sha256_of "$TMP_JAR")"
  if [ "$ACTUAL_SHA256" != "$ZXING_SHA256" ]; then
    echo "ERROR: SHA-256 de ZXing no coincide (esperado $ZXING_SHA256, obtenido $ACTUAL_SHA256)"
    exit 1
  fi
  mv "$TMP_JAR" "$ZXING"
  trap - EXIT
fi

# Clave de firma: si no hay una, se genera una LOCAL DE DESARROLLO.
# Ojo: un APK firmado con otra clave no se puede instalar encima del de
# release; para publicar actualizaciones conserva siempre tu keystore.
KEYSTORE="${KEYSTORE_FILE:-anytouch-remote.keystore}"
if [ ! -f "$KEYSTORE" ] && [ -f buzo-touch.keystore ]; then KEYSTORE="buzo-touch.keystore"; fi
KEY_ALIAS="${KEY_ALIAS:-anytouch}"
if [ ! -f signing.properties ] || [ ! -f "$KEYSTORE" ]; then
  echo "AVISO: sin keystore de release; se usará/generará una clave local de desarrollo."
fi
if [ ! -f signing.properties ]; then
  PASS="$(head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n')"
  printf 'storePassword=%s\nkeyAlias=%s\nkeyPassword=%s\n' "$PASS" "$KEY_ALIAS" "$PASS" > signing.properties
  chmod 600 signing.properties
fi
STORE_PASS="$(grep '^storePassword=' signing.properties | cut -d= -f2-)"
KEY_PASS="$(grep '^keyPassword=' signing.properties | cut -d= -f2-)"
# El alias guardado en signing.properties manda si existe.
SAVED_ALIAS="$(grep '^keyAlias=' signing.properties | cut -d= -f2- || true)"
if [ -n "$SAVED_ALIAS" ]; then KEY_ALIAS="$SAVED_ALIAS"; fi
if [ ! -f "$KEYSTORE" ]; then
  "$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -alias "$KEY_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10950 \
    -storepass "$STORE_PASS" -keypass "$KEY_PASS" \
    -dname "CN=AnyTouch Remote, O=AnyTouch Remote, C=ES"
fi

rm -rf build
mkdir -p build/res build/gen build/classes build/dex

echo "== Recursos =="
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
"$BT/aapt2" link -o build/resources.apk \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  --java build/gen \
  build/res.zip

echo "== Java =="
find app/src/main/java build/gen -name '*.java' > build/sources.txt
"$JAVAC" -encoding UTF-8 -source 8 -target 8 \
  -cp "$ANDROID_JAR:$ZXING" \
  -d build/classes @build/sources.txt

echo "== Dex =="
# shellcheck disable=SC2046
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output build/dex \
  $(find build/classes -name '*.class') "$ZXING"

echo "== Empaquetar + alinear + firmar =="
cp build/resources.apk build/unsigned.apk
python3 - <<'PY'
import zipfile
with zipfile.ZipFile("build/unsigned.apk", "a", zipfile.ZIP_DEFLATED) as z:
    z.write("build/dex/classes.dex", "classes.dex")
PY
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
mkdir -p "$(dirname "$OUT_APK")"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$STORE_PASS" --key-pass "pass:$KEY_PASS" \
  --out "$OUT_APK" build/aligned.apk
"$BT/apksigner" verify --verbose "$OUT_APK"
echo "OK: $OUT_APK"
ls -la "$OUT_APK"
sha256sum "$OUT_APK"
