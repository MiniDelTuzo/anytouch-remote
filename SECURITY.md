# Security policy

## Supported versions

Only the latest release is supported with security fixes.

| Version | Supported |
| --- | --- |
| Latest release | ✅ |
| Older releases | ❌ |

## Reporting a vulnerability

Please **do not open a public issue** for security problems.

Use GitHub's private vulnerability reporting for this repository
(**Security → Report a vulnerability**) if it is enabled. If it is not
available, open a minimal issue asking for a private contact channel without
including exploit details, PINs, IP addresses or personal data.

Include, when possible:

- App version and Android version / device brand.
- What an attacker on the same local network could do.
- Steps to reproduce, without sharing your real PIN or network details.

## Security model

AnyTouch Remote is designed for a **trusted local network**:

- The server runs on the Android device and listens on the local network
  (port 8765). There is no cloud service, account or analytics.
- The QR code contains only the panel URL, never the PIN.
- Panel commands require the 6-digit PIN shown on the Android device.
  Repeated failed attempts close the connection.
- The panel uses plain HTTP/WebSocket inside the local Wi-Fi. Do not use it
  on public or shared networks you do not trust.
- Accessibility and “display over other apps” are powerful Android
  permissions. The app only performs gestures and typing in response to
  authenticated panel commands, and everything stops when the app is stopped
  or force-closed.

Never commit signing keys, `signing.properties`, real PINs or personal
network information to this repository.
