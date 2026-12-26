# Contributing to AnyTouch Remote

Thanks for helping improve AnyTouch Remote. Bug reports from real devices are
especially valuable: Android manufacturers hide accessibility and overlay
settings in different places, and the guided setup depends on those details.

## Before you start

- Search existing issues first.
- For security problems, follow [SECURITY.md](SECURITY.md) instead of opening
  a public issue.
- Never include real PINs, signing keys, passwords, private IP addresses or
  personal data in issues, logs or pull requests.

## Development setup

Requirements:

- JDK 17
- Android SDK with platform `android-34` and build-tools `34.0.0`
- Node.js and Python 3 for the test suite

```bash
./test/run_tests.sh
./build.sh
```

`build.sh` downloads the ZXing core dependency from Maven Central and verifies
its SHA-256 before compiling. If no release keystore is present, it generates
a local development key and prints a warning. Development-signed APKs cannot
be installed over a release-signed installation without uninstalling first.

Point the scripts at your toolchain when needed:

```bash
JAVA_HOME=/path/to/jdk ANDROID_SDK=/path/to/android-sdk ./build.sh
```

## Pull requests

- Keep changes focused and explain the user-visible effect.
- Run `./test/run_tests.sh` and make sure it passes.
- If you change setup instructions for a manufacturer, mention the device,
  Android version and exact menu path you verified.
- Update the README and Spanish/English strings when behaviour or setup steps
  change.
- Do not commit APKs, keystores, `signing.properties`, generated build output
  or downloaded dependency jars.

## Code style

The Android app is plain Java without Gradle or AndroidX. Match the existing
style, keep user-facing text in Spanish and English, and prefer small,
testable logic classes for device detection, setup steps, cursor smoothing and
drag handling.
