#!/usr/bin/env python3
"""E2E: arranca el binario (build Linux, backend fake con log), prueba
HTTP + WebSocket real y que /api/quit apaga el proceso."""
import base64, hashlib, json, os, socket, struct, subprocess, sys, time
import urllib.request

BIN = sys.argv[1] if len(sys.argv) > 1 else "/tmp/buzotouch-pc-linux"
PORT = 18766
proc = subprocess.Popen([BIN, "-no-browser", "-pin", "123456", "-port", str(PORT)],
                        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
passed = failed = 0
def check(name, ok, extra=""):
    global passed, failed
    if ok: passed += 1; print("PASS", name)
    else: failed += 1; print("FAIL", name, extra)

try:
    base = f"http://127.0.0.1:{PORT}"
    for _ in range(50):
        try:
            urllib.request.urlopen(base + "/ping", timeout=1); break
        except Exception:
            time.sleep(0.1)
    panel = urllib.request.urlopen(base + "/", timeout=3).read().decode()
    check("panel con touchpad/teclado en vivo/multimedia",
          all(x in panel for x in ["Touchpad", "kbLive", "EN VIVO", "Multimedia", "right_click"]))
    control = urllib.request.urlopen(base + "/control", timeout=3).read().decode()
    check("control local con QR y Salir", "Salir" in control and "qr" in control)
    status = json.load(urllib.request.urlopen(base + "/api/status", timeout=3))
    check("status con PIN y puerto", status["pin"] == "123456" and status["port"] == PORT, str(status))
    qr = urllib.request.urlopen(base + "/api/qr.png", timeout=3).read()
    check("QR PNG", qr[:4] == b"\x89PNG", str(len(qr)))

    # WebSocket crudo
    key = base64.b64encode(b"0123456789abcdef").decode()
    s = socket.create_connection(("127.0.0.1", PORT), timeout=3)
    s.sendall((f"GET /ws HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
               f"Sec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n\r\n").encode())
    resp = b""
    while b"\r\n\r\n" not in resp:
        resp += s.recv(4096)
    accept = base64.b64encode(hashlib.sha1(
        (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
    check("handshake 101 + accept", b"101" in resp.split(b"\r\n")[0] and accept.encode() in resp)

    def send(obj):
        data = json.dumps(obj).encode()
        mask = b"\x01\x02\x03\x04"
        hdr = bytes([0x81, 0x80 | len(data)]) if len(data) < 126 else \
            bytes([0x81, 0x80 | 126]) + struct.pack(">H", len(data))
        s.sendall(hdr + mask + bytes(b ^ mask[i % 4] for i, b in enumerate(data)))

    def recv():
        h = s.recv(2)
        ln = h[1] & 0x7F
        if ln == 126:
            ln = struct.unpack(">H", s.recv(2))[0]
        data = b""
        while len(data) < ln:
            data += s.recv(ln - len(data))
        return data.decode()

    send({"t": "click"})
    check("sin auth ignorado", "auth_required" in recv())
    send({"t": "auth", "pin": "000000"})
    check("PIN malo rechazado", "auth_fail" in recv())
    send({"t": "auth", "pin": "123456"})
    check("PIN bueno aceptado", "auth_ok" in recv())
    for ch in "hola":
        send({"t": "kb_edit", "del": 0, "text": ch})
    send({"t": "drag_start"}); send({"t": "move", "dx": 5, "dy": 5}); send({"t": "drag_end"})
    send({"t": "media_play"})
    time.sleep(0.3)
    s.close()

    req = urllib.request.Request(base + "/api/quit", data=b"", method="POST")
    urllib.request.urlopen(req, timeout=3)
    rc = proc.wait(timeout=5)
    check("quit apaga el proceso", rc == 0, f"rc={rc}")
    out = proc.stdout.read()
    check("backend recibió teclado en vivo y drag",
          "[fake] unicode 0068" in out and "[fake] button left" in out, out[-500:])
except Exception as e:
    check("e2e sin excepciones", False, repr(e))
finally:
    if proc.poll() is None:
        proc.kill()

print(f"E2E: {passed} PASS, {failed} FAIL")
sys.exit(1 if failed else 0)
