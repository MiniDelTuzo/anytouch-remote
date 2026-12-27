package main

import (
	"bufio"
	"crypto/sha1"
	"encoding/base64"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

// WebSocket mínimo RFC 6455 (servidor), sin dependencias: handshake,
// frames enmascarados del cliente, fragmentación, ping/pong y cierre.

type wsConn struct {
	conn net.Conn
	br   *bufio.Reader
	mu   sync.Mutex // escrituras
}

func upgradeWS(w http.ResponseWriter, r *http.Request) (*wsConn, error) {
	if !strings.EqualFold(r.Header.Get("Upgrade"), "websocket") {
		return nil, errors.New("no es websocket")
	}
	key := r.Header.Get("Sec-WebSocket-Key")
	if key == "" {
		return nil, errors.New("sin Sec-WebSocket-Key")
	}
	hj, ok := w.(http.Hijacker)
	if !ok {
		return nil, errors.New("hijack no soportado")
	}
	conn, brw, err := hj.Hijack()
	if err != nil {
		return nil, err
	}
	sum := sha1.Sum([]byte(key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"))
	accept := base64.StdEncoding.EncodeToString(sum[:])
	fmt.Fprintf(brw, "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: %s\r\n\r\n", accept)
	if err := brw.Flush(); err != nil {
		conn.Close()
		return nil, err
	}
	if tc, ok := conn.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
	}
	return &wsConn{conn: conn, br: brw.Reader}, nil
}

const maxWSMessage = 128 * 1024

// ReadMessage devuelve el siguiente mensaje de texto completo.
func (c *wsConn) ReadMessage() ([]byte, error) {
	var msg []byte
	for {
		_ = c.conn.SetReadDeadline(time.Now().Add(90 * time.Second))
		b0, err := c.br.ReadByte()
		if err != nil {
			return nil, err
		}
		b1, err := c.br.ReadByte()
		if err != nil {
			return nil, err
		}
		fin := b0&0x80 != 0
		op := b0 & 0x0F
		masked := b1&0x80 != 0
		length := uint64(b1 & 0x7F)
		if length == 126 {
			var buf [2]byte
			if _, err := io.ReadFull(c.br, buf[:]); err != nil {
				return nil, err
			}
			length = uint64(binary.BigEndian.Uint16(buf[:]))
		} else if length == 127 {
			var buf [8]byte
			if _, err := io.ReadFull(c.br, buf[:]); err != nil {
				return nil, err
			}
			length = binary.BigEndian.Uint64(buf[:])
		}
		if length > maxWSMessage {
			return nil, errors.New("mensaje demasiado grande")
		}
		var mask [4]byte
		if masked {
			if _, err := io.ReadFull(c.br, mask[:]); err != nil {
				return nil, err
			}
		}
		payload := make([]byte, length)
		if _, err := io.ReadFull(c.br, payload); err != nil {
			return nil, err
		}
		if masked {
			for i := range payload {
				payload[i] ^= mask[i%4]
			}
		}
		switch op {
		case 0x8: // cierre
			_ = c.writeFrame(0x8, nil)
			return nil, io.EOF
		case 0x9: // ping -> pong
			_ = c.writeFrame(0xA, payload)
			continue
		case 0xA: // pong
			continue
		case 0x1, 0x2, 0x0: // texto, binario, continuación
			msg = append(msg, payload...)
			if len(msg) > maxWSMessage {
				return nil, errors.New("mensaje demasiado grande")
			}
			if fin {
				return msg, nil
			}
		default:
			return nil, fmt.Errorf("opcode desconocido %d", op)
		}
	}
}

func (c *wsConn) WriteText(data []byte) error { return c.writeFrame(0x1, data) }

func (c *wsConn) writeFrame(op byte, payload []byte) error {
	c.mu.Lock()
	defer c.mu.Unlock()
	_ = c.conn.SetWriteDeadline(time.Now().Add(10 * time.Second))
	var hdr []byte
	switch {
	case len(payload) < 126:
		hdr = []byte{0x80 | op, byte(len(payload))}
	case len(payload) <= 0xFFFF:
		hdr = []byte{0x80 | op, 126, byte(len(payload) >> 8), byte(len(payload))}
	default:
		hdr = make([]byte, 10)
		hdr[0] = 0x80 | op
		hdr[1] = 127
		binary.BigEndian.PutUint64(hdr[2:], uint64(len(payload)))
	}
	if _, err := c.conn.Write(hdr); err != nil {
		return err
	}
	if len(payload) > 0 {
		_, err := c.conn.Write(payload)
		return err
	}
	return nil
}

func (c *wsConn) Close() { _ = c.conn.Close() }
