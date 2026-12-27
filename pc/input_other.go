//go:build !windows

package main

import "log"

// Fuera de Windows no hay SendInput: backend que registra en el log.
// Sirve para probar servidor y panel en Linux; en Windows se usa
// el backend real de input_windows.go.
type logBackend struct{}

func newPlatformBackend() Backend { return &logBackend{} }

func (l *logBackend) Move(dx, dy int) error { log.Printf("[fake] move %d,%d", dx, dy); return nil }
func (l *logBackend) Button(btn string, down bool) error {
	log.Printf("[fake] button %s down=%v", btn, down)
	return nil
}
func (l *logBackend) Wheel(v, h int) error { log.Printf("[fake] wheel v=%d h=%d", v, h); return nil }
func (l *logBackend) Key(vk uint16, down bool) error {
	log.Printf("[fake] key %02X down=%v", vk, down)
	return nil
}
func (l *logBackend) Unicode(u uint16, down bool) error {
	log.Printf("[fake] unicode %04X down=%v", u, down)
	return nil
}
