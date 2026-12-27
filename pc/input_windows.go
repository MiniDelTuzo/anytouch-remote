//go:build windows

package main

import (
	"fmt"
	"syscall"
	"unsafe"
)

// Backend real de Windows: SendInput de user32. Sin drivers ni inyección.
var (
	user32        = syscall.NewLazyDLL("user32.dll")
	procSendInput = user32.NewProc("SendInput")
)

const (
	inputMouse    = 0
	inputKeyboard = 1

	mouseMove       = 0x0001
	mouseLeftDown   = 0x0002
	mouseLeftUp     = 0x0004
	mouseRightDown  = 0x0008
	mouseRightUp    = 0x0010
	mouseMiddleDown = 0x0020
	mouseMiddleUp   = 0x0040
	mouseWheel      = 0x0800
	mouseHWheel     = 0x1000

	keyEventKeyUp   = 0x0002
	keyEventUnicode = 0x0004
)

// INPUT de Win32 en amd64: type(4) + padding(4) + unión(32) = 40 bytes.
// MOUSEINPUT: dx,dy,mouseData,dwFlags,time (5×4) + padding(4) + extra(8).
// KEYBDINPUT: wVk,wScan (2+2), dwFlags,time (4+4), extra(8) = 24, dentro
// de la unión de 32.
type winInput struct {
	typ uint32
	_   uint32
	// unión
	dx        int32
	dy        int32
	mouseData uint32
	dwFlags   uint32
	time      uint32
	_         uint32
	extra     uintptr
}

type winBackend struct{}

func newPlatformBackend() Backend { return &winBackend{} }

func (w *winBackend) send(in *winInput) error {
	r, _, err := procSendInput.Call(1, uintptr(unsafe.Pointer(in)), unsafe.Sizeof(*in))
	if r == 0 {
		return fmt.Errorf("SendInput falló: %v", err)
	}
	return nil
}

func (w *winBackend) Move(dx, dy int) error {
	return w.send(&winInput{typ: inputMouse, dx: int32(dx), dy: int32(dy), dwFlags: mouseMove})
}

func (w *winBackend) Button(btn string, down bool) error {
	var flag uint32
	switch btn {
	case "left":
		flag = mouseLeftUp
		if down {
			flag = mouseLeftDown
		}
	case "right":
		flag = mouseRightUp
		if down {
			flag = mouseRightDown
		}
	case "middle":
		flag = mouseMiddleUp
		if down {
			flag = mouseMiddleDown
		}
	default:
		return fmt.Errorf("botón desconocido: %s", btn)
	}
	return w.send(&winInput{typ: inputMouse, dwFlags: flag})
}

func (w *winBackend) Wheel(vertical, horizontal int) error {
	if vertical != 0 {
		if err := w.send(&winInput{typ: inputMouse, mouseData: uint32(int32(vertical)), dwFlags: mouseWheel}); err != nil {
			return err
		}
	}
	if horizontal != 0 {
		if err := w.send(&winInput{typ: inputMouse, mouseData: uint32(int32(horizontal)), dwFlags: mouseHWheel}); err != nil {
			return err
		}
	}
	return nil
}

// keyInput construye un INPUT de teclado. KEYBDINPUT dentro de la unión:
// wVk(0) wScan(2) dwFlags(4) time(8) dwExtraInfo(16). En los campos de
// winInput (pensados para MOUSEINPUT) eso es: dx = wVk|wScan<<16 y
// dy = dwFlags. Ojo: el dwFlags de ratón va en otro desplazamiento.
func keyInput(vk, scan uint16, flags uint32) *winInput {
	return &winInput{
		typ: inputKeyboard,
		dx:  int32(uint32(vk) | uint32(scan)<<16),
		dy:  int32(flags),
	}
}

func (w *winBackend) Key(vk uint16, down bool) error {
	var flags uint32
	if !down {
		flags = keyEventKeyUp
	}
	return w.send(keyInput(vk, 0, flags))
}

func (w *winBackend) Unicode(unit uint16, down bool) error {
	flags := uint32(keyEventUnicode)
	if !down {
		flags |= keyEventKeyUp
	}
	return w.send(keyInput(0, unit, flags))
}
