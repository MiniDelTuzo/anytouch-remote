package main

import (
	"crypto/subtle"
	_ "embed"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"strings"
	"sync/atomic"

	qrcode "github.com/skip2/go-qrcode"
)

//go:embed assets/panel.html
var panelHTML []byte

//go:embed assets/control.html
var controlHTML []byte

type Server struct {
	pin        string
	port       int
	controller *Controller
	authed     atomic.Int32
	quit       chan struct{}
	quitOnce   atomic.Bool
}

func NewServer(pin string, port int, c *Controller) *Server {
	return &Server{pin: pin, port: port, controller: c, quit: make(chan struct{})}
}

func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("/", s.handlePanel)
	mux.HandleFunc("/ws", s.handleWS)
	mux.HandleFunc("/ping", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/plain")
		fmt.Fprint(w, "ok")
	})
	// Solo desde el propio PC: el iPhone no puede ver el PIN ni parar nada.
	mux.HandleFunc("/control", s.loopbackOnly(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Write(controlHTML)
	}))
	mux.HandleFunc("/api/status", s.loopbackOnly(s.handleStatus))
	mux.HandleFunc("/api/qr.png", s.loopbackOnly(s.handleQR))
	mux.HandleFunc("/api/quit", s.loopbackOnly(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "POST", http.StatusMethodNotAllowed)
			return
		}
		fmt.Fprint(w, "ok")
		s.RequestQuit()
	}))
	return mux
}

func (s *Server) RequestQuit() {
	if s.quitOnce.CompareAndSwap(false, true) {
		close(s.quit)
	}
}

func (s *Server) handlePanel(w http.ResponseWriter, r *http.Request) {
	if r.URL.Path != "/" {
		http.NotFound(w, r)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.Write(panelHTML)
}

func isLoopback(r *http.Request) bool {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		host = r.RemoteAddr
	}
	ip := net.ParseIP(host)
	return ip != nil && ip.IsLoopback()
}

func (s *Server) loopbackOnly(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if !isLoopback(r) {
			http.Error(w, "Solo desde el propio PC", http.StatusForbidden)
			return
		}
		next(w, r)
	}
}

func (s *Server) panelURL(ip string) string {
	return fmt.Sprintf("http://%s:%d", ip, s.port)
}

func (s *Server) handleStatus(w http.ResponseWriter, r *http.Request) {
	ips := lanIPs()
	urls := make([]string, len(ips))
	for i, ip := range ips {
		urls[i] = s.panelURL(ip)
	}
	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]any{
		"pin":       s.pin,
		"port":      s.port,
		"urls":      urls,
		"connected": s.authed.Load() > 0,
		"clients":   s.authed.Load(),
	})
}

func (s *Server) handleQR(w http.ResponseWriter, r *http.Request) {
	ip := r.URL.Query().Get("ip")
	// Solo IPs locales detectadas: nada de generar QR de URLs ajenas.
	ok := false
	for _, cand := range lanIPs() {
		if cand == ip {
			ok = true
		}
	}
	if !ok {
		ips := lanIPs()
		if len(ips) == 0 {
			http.Error(w, "sin IP local", http.StatusServiceUnavailable)
			return
		}
		ip = ips[0]
	}
	png, err := qrcode.Encode(s.panelURL(ip), qrcode.Medium, 512)
	if err != nil {
		http.Error(w, "qr", http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", "image/png")
	w.Header().Set("Cache-Control", "no-store")
	w.Write(png)
}

// QRForURL genera el PNG del QR de una URL (también usado en tests).
func QRForURL(url string) ([]byte, error) {
	return qrcode.Encode(url, qrcode.Medium, 512)
}

type wsReply struct {
	T   string `json:"t"`
	Ok  bool   `json:"ok,omitempty"`
	Msg string `json:"msg,omitempty"`
}

func (s *Server) handleWS(w http.ResponseWriter, r *http.Request) {
	ws, err := upgradeWS(w, r)
	if err != nil {
		return
	}
	defer ws.Close()
	authed := false
	attempts := 0
	defer func() {
		if authed {
			s.authed.Add(-1)
			// Si se desconecta arrastrando, soltar el botón del ratón.
			s.controller.ReleaseDrag()
		}
	}()
	send := func(rep wsReply) {
		data, _ := json.Marshal(rep)
		_ = ws.WriteText(data)
	}
	for {
		data, err := ws.ReadMessage()
		if err != nil {
			return
		}
		var cmd Command
		if err := json.Unmarshal(data, &cmd); err != nil {
			continue
		}
		if cmd.T == "auth" {
			if subtle.ConstantTimeCompare([]byte(cmd.Pin), []byte(s.pin)) == 1 {
				if !authed {
					authed = true
					s.authed.Add(1)
				}
				send(wsReply{T: "auth_ok"})
			} else {
				attempts++
				send(wsReply{T: "auth_fail"})
				if attempts >= 5 {
					return
				}
			}
			continue
		}
		if !authed {
			send(wsReply{T: "auth_required"})
			continue
		}
		if !ValidCommandType(cmd.T) {
			send(wsReply{T: "result", Ok: false, Msg: "Comando no reconocido"})
			continue
		}
		if err := s.controller.Execute(cmd); err != nil {
			msg := err.Error()
			if strings.Contains(msg, "SendInput") {
				msg = "Windows no aceptó la entrada. Prueba a pulsar en la ventana que quieres controlar."
			}
			send(wsReply{T: "result", Ok: false, Msg: msg})
		}
	}
}
