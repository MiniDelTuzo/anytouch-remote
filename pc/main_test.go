package main

import (
	"bufio"
	"bytes"
	"crypto/sha1"
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"
)

// Backend falso que registra eventos en orden.
type fakeBackend struct {
	mu     sync.Mutex
	events []string
}

func (f *fakeBackend) add(s string) {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.events = append(f.events, s)
}
func (f *fakeBackend) Move(dx, dy int) error { f.add(fmt.Sprintf("move %d,%d", dx, dy)); return nil }
func (f *fakeBackend) Button(b string, down bool) error {
	f.add(fmt.Sprintf("button %s %v", b, down))
	return nil
}
func (f *fakeBackend) Wheel(v, h int) error { f.add(fmt.Sprintf("wheel %d,%d", v, h)); return nil }
func (f *fakeBackend) Key(vk uint16, down bool) error {
	f.add(fmt.Sprintf("key %02X %v", vk, down))
	return nil
}
func (f *fakeBackend) Unicode(u uint16, down bool) error {
	f.add(fmt.Sprintf("uni %04X %v", u, down))
	return nil
}
func (f *fakeBackend) snapshot() []string {
	f.mu.Lock()
	defer f.mu.Unlock()
	return append([]string(nil), f.events...)
}
func (f *fakeBackend) reset() {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.events = nil
}

func mustExec(t *testing.T, c *Controller, cmd Command) {
	t.Helper()
	if err := c.Execute(cmd); err != nil {
		t.Fatalf("Execute(%+v): %v", cmd, err)
	}
}

func eq(t *testing.T, got, want []string) {
	t.Helper()
	if strings.Join(got, "|") != strings.Join(want, "|") {
		t.Fatalf("\n got: %v\nwant: %v", got, want)
	}
}

func TestMoveFractionalAccumulation(t *testing.T) {
	f := &fakeBackend{}
	c := NewController(f)
	mustExec(t, c, Command{T: "move", Dx: 0.4, Dy: -0.4})
	eq(t, f.snapshot(), nil) // aún no llega a 1px
	mustExec(t, c, Command{T: "move", Dx: 0.4, Dy: -0.4})
	eq(t, f.snapshot(), nil)
	mustExec(t, c, Command{T: "move", Dx: 0.4, Dy: -0.4})
	eq(t, f.snapshot(), []string{"move 1,-1"})
}

func TestClicksAndDragOrder(t *testing.T) {
	f := &fakeBackend{}
	c := NewController(f)
	mustExec(t, c, Command{T: "click"})
	mustExec(t, c, Command{T: "double_click"})
	mustExec(t, c, Command{T: "right_click"})
	eq(t, f.snapshot(), []string{
		"button left true", "button left false",
		"button left true", "button left false",
		"button left true", "button left false",
		"button right true", "button right false",
	})
	f.reset()
	// Arrastre en vivo: botón mantenido mientras se mueve.
	mustExec(t, c, Command{T: "drag_start"})
	mustExec(t, c, Command{T: "move", Dx: 10, Dy: 5})
	mustExec(t, c, Command{T: "move", Dx: -3, Dy: 2})
	mustExec(t, c, Command{T: "drag_end"})
	mustExec(t, c, Command{T: "drag_end"}) // idempotente
	eq(t, f.snapshot(), []string{
		"button left true", "move 10,5", "move -3,2", "button left false",
	})
	// Desconexión a mitad de arrastre suelta el botón.
	f.reset()
	mustExec(t, c, Command{T: "drag_start"})
	c.ReleaseDrag()
	eq(t, f.snapshot(), []string{"button left true", "button left false"})
}

func TestScrollWheel(t *testing.T) {
	f := &fakeBackend{}
	c := NewController(f)
	mustExec(t, c, Command{T: "scroll", Dy: 30}) // dedos bajan: rueda +
	mustExec(t, c, Command{T: "scroll", Dx: 10}) // dedos derecha: rueda H −
	eq(t, f.snapshot(), []string{"wheel 120,0", "wheel 0,-40"})
}

func TestTextUnicodeEmojiAndEnter(t *testing.T) {
	f := &fakeBackend{}
	c := NewController(f)
	mustExec(t, c, Command{T: "text", Text: "ñ😀\n"})
	eq(t, f.snapshot(), []string{
		"uni 00F1 true", "uni 00F1 false", // ñ
		"uni D83D true", "uni D83D false", // 😀 par subrogado
		"uni DE00 true", "uni DE00 false",
		"key 0D true", "key 0D false", // Intro
	})
}

func TestKbEditLiveKeyboardOrder(t *testing.T) {
	f := &fakeBackend{}
	c := NewController(f)
	// Escribir "hola" tecla a tecla, como llega del panel en vivo.
	for _, ch := range []string{"h", "o", "l", "a"} {
		mustExec(t, c, Command{T: "kb_edit", Text: ch})
	}
	// Autocorrección: "hola" -> "Hola" borra 4 e inserta, en orden.
	mustExec(t, c, Command{T: "kb_edit", Del: 4, Text: "Hola"})
	// Borrar suelto e intro.
	mustExec(t, c, Command{T: "kb_edit", Del: 1})
	mustExec(t, c, Command{T: "kb_edit", Text: "\n"})
	got := f.snapshot()
	// h,o,l,a (8 eventos) + 4 borrados (8) + Hola (8) + borrar (2) + intro (2)
	if len(got) != 28 {
		t.Fatalf("eventos=%d %v", len(got), got)
	}
	if got[8] != "key 08 true" || got[16] != "uni 0048 true" {
		t.Fatalf("orden kb_edit incorrecto: %v", got)
	}
	if got[24] != "key 08 true" || got[26] != "key 0D true" {
		t.Fatalf("borrar/intro incorrectos: %v", got[24:])
	}
}

func TestShortcutsAndMedia(t *testing.T) {
	f := &fakeBackend{}
	c := NewController(f)
	for _, cmd := range []string{"key_copy", "key_paste", "key_alt_tab", "key_win",
		"key_esc", "key_left", "media_play", "vol_up", "mute", "browser_back"} {
		mustExec(t, c, Command{T: cmd})
	}
	eq(t, f.snapshot(), []string{
		"key 11 true", "key 43 true", "key 43 false", "key 11 false", // Ctrl+C
		"key 11 true", "key 56 true", "key 56 false", "key 11 false", // Ctrl+V
		"key 12 true", "key 09 true", "key 09 false", "key 12 false", // Alt+Tab
		"key 5B true", "key 5B false",
		"key 1B true", "key 1B false",
		"key 25 true", "key 25 false",
		"key B3 true", "key B3 false",
		"key AF true", "key AF false", // vol_up
		"key AD true", "key AD false", // mute
		"key A6 true", "key A6 false",
	})
}

func TestUnknownCommand(t *testing.T) {
	c := NewController(&fakeBackend{})
	if err := c.Execute(Command{T: "rm_rf"}); err == nil {
		t.Fatal("comando desconocido debe fallar")
	}
	if ValidCommandType("rm_rf") || !ValidCommandType("kb_edit") {
		t.Fatal("ValidCommandType incorrecto")
	}
}

func TestQR(t *testing.T) {
	png, err := QRForURL("http://192.168.1.50:8766")
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.HasPrefix(png, []byte{0x89, 'P', 'N', 'G'}) {
		t.Fatal("QR no es PNG")
	}
}

func TestPanelAndControlLoopback(t *testing.T) {
	s := NewServer("123456", 8766, NewController(&fakeBackend{}))
	h := s.Handler()

	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, httptest.NewRequest("GET", "/", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), "kbLive") ||
		!strings.Contains(rec.Body.String(), "EN VIVO") ||
		!strings.Contains(rec.Body.String(), "Touchpad") ||
		!strings.Contains(rec.Body.String(), "Multimedia") {
		t.Fatalf("panel incorrecto: %d", rec.Code)
	}
	// Control desde fuera (RemoteAddr por defecto no es loopback): 403.
	rec = httptest.NewRecorder()
	h.ServeHTTP(rec, httptest.NewRequest("GET", "/control", nil))
	if rec.Code != http.StatusForbidden {
		t.Fatalf("/control externo debe ser 403, fue %d", rec.Code)
	}
	rec = httptest.NewRecorder()
	h.ServeHTTP(rec, httptest.NewRequest("POST", "/api/quit", nil))
	if rec.Code != http.StatusForbidden {
		t.Fatalf("/api/quit externo debe ser 403, fue %d", rec.Code)
	}
	// Control desde el propio PC: 200 y status con PIN.
	req := httptest.NewRequest("GET", "/control", nil)
	req.RemoteAddr = "127.0.0.1:50000"
	rec = httptest.NewRecorder()
	h.ServeHTTP(rec, req)
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), "Salir") {
		t.Fatalf("/control local incorrecto: %d", rec.Code)
	}
	req = httptest.NewRequest("GET", "/api/status", nil)
	req.RemoteAddr = "127.0.0.1:50000"
	rec = httptest.NewRecorder()
	h.ServeHTTP(rec, req)
	var st map[string]any
	if err := json.Unmarshal(rec.Body.Bytes(), &st); err != nil || st["pin"] != "123456" {
		t.Fatalf("status incorrecto: %v %s", err, rec.Body.String())
	}
}

// --- Cliente WebSocket crudo para el test de extremo a extremo ---

type rawWS struct {
	conn net.Conn
	br   *bufio.Reader
}

func dialWS(t *testing.T, addr string) *rawWS {
	t.Helper()
	conn, err := net.DialTimeout("tcp", addr, 3*time.Second)
	if err != nil {
		t.Fatal(err)
	}
	key := base64.StdEncoding.EncodeToString([]byte("0123456789abcdef"))
	fmt.Fprintf(conn, "GET /ws HTTP/1.1\r\nHost: %s\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: %s\r\nSec-WebSocket-Version: 13\r\n\r\n", addr, key)
	br := bufio.NewReader(conn)
	status, err := br.ReadString('\n')
	if err != nil || !strings.Contains(status, "101") {
		t.Fatalf("handshake: %q %v", status, err)
	}
	sum := sha1.Sum([]byte(key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"))
	wantAccept := base64.StdEncoding.EncodeToString(sum[:])
	found := false
	for {
		line, err := br.ReadString('\n')
		if err != nil {
			t.Fatal(err)
		}
		if strings.Contains(line, wantAccept) {
			found = true
		}
		if line == "\r\n" {
			break
		}
	}
	if !found {
		t.Fatal("Sec-WebSocket-Accept incorrecto")
	}
	return &rawWS{conn: conn, br: br}
}

func (c *rawWS) send(t *testing.T, payload string) {
	t.Helper()
	data := []byte(payload)
	mask := [4]byte{1, 2, 3, 4}
	var hdr []byte
	switch {
	case len(data) < 126:
		hdr = []byte{0x81, 0x80 | byte(len(data))}
	case len(data) <= 0xFFFF:
		hdr = []byte{0x81, 0x80 | 126, byte(len(data) >> 8), byte(len(data))}
	default:
		hdr = make([]byte, 10)
		hdr[0] = 0x81
		hdr[1] = 0x80 | 127
		binary.BigEndian.PutUint64(hdr[2:], uint64(len(data)))
	}
	c.conn.Write(hdr)
	c.conn.Write(mask[:])
	masked := make([]byte, len(data))
	for i := range data {
		masked[i] = data[i] ^ mask[i%4]
	}
	c.conn.Write(masked)
}

func (c *rawWS) recv(t *testing.T) string {
	t.Helper()
	c.conn.SetReadDeadline(time.Now().Add(3 * time.Second))
	b0, err := c.br.ReadByte()
	if err != nil {
		t.Fatal(err)
	}
	b1, err := c.br.ReadByte()
	if err != nil {
		t.Fatal(err)
	}
	_ = b0
	length := uint64(b1 & 0x7F)
	if length == 126 {
		var buf [2]byte
		io.ReadFull(c.br, buf[:])
		length = uint64(binary.BigEndian.Uint16(buf[:]))
	}
	payload := make([]byte, length)
	if _, err := io.ReadFull(c.br, payload); err != nil {
		t.Fatal(err)
	}
	return string(payload)
}

func TestAuthAndCommandsOverWS(t *testing.T) {
	f := &fakeBackend{}
	s := NewServer("123456", 8766, NewController(f))
	ts := httptest.NewServer(s.Handler())
	defer ts.Close()
	addr := strings.TrimPrefix(ts.URL, "http://")

	ws := dialWS(t, addr)
	defer ws.conn.Close()

	// Sin autenticar: el comando se ignora.
	ws.send(t, `{"t":"click"}`)
	if got := ws.recv(t); !strings.Contains(got, "auth_required") {
		t.Fatalf("sin auth: %s", got)
	}
	if len(f.snapshot()) != 0 {
		t.Fatal("comando sin auth llegó al backend")
	}
	// PIN malo.
	ws.send(t, `{"t":"auth","pin":"000000"}`)
	if got := ws.recv(t); !strings.Contains(got, "auth_fail") {
		t.Fatalf("pin malo: %s", got)
	}
	// PIN bueno y comandos en vivo.
	ws.send(t, `{"t":"auth","pin":"123456"}`)
	if got := ws.recv(t); !strings.Contains(got, "auth_ok") {
		t.Fatalf("pin bueno: %s", got)
	}
	ws.send(t, `{"t":"kb_edit","del":0,"text":"h"}`)
	ws.send(t, `{"t":"kb_edit","del":0,"text":"i"}`)
	ws.send(t, `{"t":"drag_start"}`)
	ws.send(t, `{"t":"move","dx":7,"dy":3}`)
	ws.send(t, `{"t":"drag_end"}`)
	// Comando desconocido avisa.
	ws.send(t, `{"t":"nope"}`)
	if got := ws.recv(t); !strings.Contains(got, "result") {
		t.Fatalf("desconocido: %s", got)
	}
	eq(t, f.snapshot(), []string{
		"uni 0068 true", "uni 0068 false",
		"uni 0069 true", "uni 0069 false",
		"button left true", "move 7,3", "button left false",
	})
}
