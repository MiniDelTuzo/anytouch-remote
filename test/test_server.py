#!/usr/bin/env python3
"""Prueba real del servidor BuzoTouch: HTTP + WebSocket RFC6455 con socket crudo."""
import base64, hashlib, json, os, socket, struct, sys, time

HOST, PORT, PIN = "127.0.0.1", 18765, "123456"
LOG = sys.argv[1] if len(sys.argv) > 1 else "/tmp/buzo-cmds.log"
fails = []

def check(name, cond, extra=""):
    print(("PASS " if cond else "FAIL ") + name + ((" | " + str(extra)) if extra and not cond else ""))
    if not cond:
        fails.append(name)

def http_get(path):
    s = socket.create_connection((HOST, PORT), timeout=5)
    s.sendall(f"GET {path} HTTP/1.1\r\nHost: {HOST}\r\nConnection: close\r\n\r\n".encode())
    data = b""
    while True:
        chunk = s.recv(65536)
        if not chunk:
            break
        data += chunk
    s.close()
    head, _, body = data.partition(b"\r\n\r\n")
    return head.decode(errors="replace"), body.decode(errors="replace")

# --- HTTP panel ---
head, body = http_get("/")
check("GET / 200", "200" in head.splitlines()[0], head.splitlines()[0])
for needle in ["Touchpad", "Teclado", "Multimedia", "Clic largo", "Atrás", "Inicio",
               "Recientes", "Notificaciones", "Enviar texto", "Borrar", "Intro",
               "Espacio", "Pegar", "Play / Pausa", "Anterior", "Siguiente",
               "Vol −", "Vol +", "Silencio", "PIN", "touch-action:none", "user-scalable=no"]:
    check(f"panel contiene «{needle}»", needle in body)
check("panel sin CDN externo", "http://" not in body.split("<script>")[0].replace("http://", "", 0) or "cdn" not in body.lower())
head, body = http_get("/ping")
check("GET /ping ok", '"ok":true' in body, body)
head, _ = http_get("/no-existe")
check("GET desconocido 404", "404" in head.splitlines()[0])

# --- WebSocket ---
class WS:
    def __init__(self):
        self.s = socket.create_connection((HOST, PORT), timeout=5)
        self.key = base64.b64encode(os.urandom(16)).decode()
        req = (f"GET /ws HTTP/1.1\r\nHost: {HOST}:{PORT}\r\nUpgrade: websocket\r\n"
               f"Connection: Upgrade\r\nSec-WebSocket-Key: {self.key}\r\n"
               f"Sec-WebSocket-Version: 13\r\n\r\n")
        self.s.sendall(req.encode())
        resp = b""
        while b"\r\n\r\n" not in resp:
            resp += self.s.recv(4096)
        self.head = resp.decode(errors="replace")
        self.buf = resp.split(b"\r\n\r\n", 1)[1]

    def send_frame(self, opcode, payload, fin=True):
        if isinstance(payload, str):
            payload = payload.encode()
        mask = os.urandom(4)
        b0 = (0x80 if fin else 0) | opcode
        ln = len(payload)
        if ln < 126:
            head = struct.pack("BB", b0, 0x80 | ln)
        elif ln < 65536:
            head = struct.pack(">BBH", b0, 0x80 | 126, ln)
        else:
            head = struct.pack(">BBQ", b0, 0x80 | 127, ln)
        masked = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
        self.s.sendall(head + mask + masked)

    def send_json(self, obj):
        self.send_frame(0x1, json.dumps(obj, ensure_ascii=False))

    def recv_frame(self):
        def need(n):
            while len(self.buf) < n:
                chunk = self.s.recv(65536)
                if not chunk:
                    raise ConnectionError("cerrado")
                self.buf += chunk
            out, self.buf = self.buf[:n], self.buf[n:]
            return out
        b0, b1 = need(2)
        opcode, ln = b0 & 0x0F, b1 & 0x7F
        if ln == 126:
            ln = struct.unpack(">H", need(2))[0]
        elif ln == 127:
            ln = struct.unpack(">Q", need(8))[0]
        payload = need(ln) if ln else b""
        return opcode, payload

    def recv_json(self):
        opcode, payload = self.recv_frame()
        assert opcode == 0x1, f"opcode {opcode}"
        return json.loads(payload.decode())

ws = WS()
check("handshake 101", "101" in ws.head.splitlines()[0], ws.head.splitlines()[0])
expected = base64.b64encode(hashlib.sha1(
    (ws.key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
check("Sec-WebSocket-Accept correcto", expected in ws.head)

# Sin autenticar: ignorado
ws.send_json({"t": "click"})
msg = ws.recv_json()
check("comando sin PIN -> auth_required", msg.get("t") == "auth_required", msg)

# PIN incorrecto
ws.send_json({"t": "auth", "pin": "000000"})
msg = ws.recv_json()
check("PIN incorrecto -> auth_fail", msg.get("t") == "auth_fail", msg)

# PIN correcto
ws.send_json({"t": "auth", "pin": PIN})
msg = ws.recv_json()
check("PIN correcto -> auth_ok", msg.get("t") == "auth_ok", msg)

# Ping WS -> pong
ws.send_frame(0x9, b"hola")
opcode, payload = ws.recv_frame()
check("ping -> pong", opcode == 0xA and payload == b"hola", (opcode, payload))

# Todos los tipos de comando
types = ["move", "scroll", "click", "double_click", "long_click", "drag_start", "drag_end",
         "back", "home", "recents", "notifications", "media_play", "media_next",
         "media_prev", "vol_up", "vol_down", "mute", "key_backspace", "key_enter",
         "key_space", "key_paste"]
for t in types:
    obj = {"t": t}
    if t == "move":
        obj.update(dx=12.5, dy=-3)
    if t == "scroll":
        obj.update(dy=-80)
    ws.send_json(obj)

# Texto con acentos, emoji, comillas y salto de línea
ws.send_json({"t": "text", "text": "¡Hola, el usuario! ¿Qué tal? \"ñ\" 🎵\nsegunda línea"})
msg = ws.recv_json()
check("texto unicode aceptado", msg.get("ok") is True, msg)

# Texto largo (frame >126 y >65535 no hace falta; 5000 chars usa len 16-bit)
ws.send_json({"t": "text", "text": "a" * 5000})
msg = ws.recv_json()
check("texto largo 5000 aceptado", msg.get("ok") is True, msg)

# Mensaje fragmentado
frag = json.dumps({"t": "click"}).encode()
ws.send_frame(0x1, frag[:5], fin=False)
ws.send_frame(0x0, frag[5:], fin=True)

# Comando desconocido
ws.send_json({"t": "borrar_todo"})
msg = ws.recv_json()
check("comando desconocido rechazado", msg.get("ok") is False, msg)

# Cierre limpio
ws.send_frame(0x8, b"")
try:
    opcode, _ = ws.recv_frame()
    check("cierre WS respondido", opcode == 0x8, opcode)
except Exception as e:
    check("cierre WS respondido", False, e)
ws.s.close()

time.sleep(0.4)
logged = open(LOG, encoding="utf-8").read() if os.path.exists(LOG) else ""
for t in types:
    check(f"handler recibió {t}", f"\n{t} " in "\n" + logged)
check("handler recibió texto unicode exacto", "¡Hola, el usuario!" in logged and "🎵" in logged)
click_lines = [l for l in logged.splitlines() if l.startswith("click ")]
check("click sin PIN NO llegó al handler (2 clicks: normal + fragmentado)",
      len(click_lines) == 2, click_lines)

print()
if fails:
    print(f"FALLOS ({len(fails)}): {fails}")
    sys.exit(1)
print("TODO OK")
