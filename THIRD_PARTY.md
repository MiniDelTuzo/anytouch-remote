# Third-party components

## ZXing core 3.5.3

- **Use:** QR code generation in the Android app.
- **License:** Apache License 2.0.
- **Project:** https://github.com/zxing/zxing
- **Distribution:** the jar is **not committed to this repository**.
  `build.sh` downloads `core-3.5.3.jar` from Maven Central
  (`com.google.zxing:core:3.5.3`) into `libs/` and verifies it against the
  pinned SHA-256
  `8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82`
  before compiling. A mismatch aborts the build.

## skip2/go-qrcode

- **Use:** QR code generation in the Windows PC version (`pc/`).
- **License:** MIT (see `pc/vendor/github.com/skip2/go-qrcode/LICENSE`).
- **Project:** https://github.com/skip2/go-qrcode
- **Distribution:** vendored under `pc/vendor/` so the PC build works
  offline and reproducibly.

The Android app uses only the Android platform APIs, and the web panels are
dependency-free HTML/CSS/JavaScript served by the app/program itself.
