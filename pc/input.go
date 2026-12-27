package main

import (
	"fmt"
	"sync"
	"unicode/utf16"
)

// Backend de entrada: en Windows es SendInput (input_windows.go); en tests
// es un backend falso que registra eventos; en Linux, un no-op con log.
type Backend interface {
	Move(dx, dy int) error                // movimiento relativo del ratón, píxeles
	Button(btn string, down bool) error   // "left" | "right" | "middle"
	Wheel(vertical, horizontal int) error // unidades de rueda (120 = un paso)
	Key(vk uint16, down bool) error       // tecla virtual de Windows
	Unicode(unit uint16, down bool) error // unidad UTF-16 (KEYEVENTF_UNICODE)
}

// Teclas virtuales de Windows usadas por el panel.
const (
	VKBack           = 0x08
	VKTab            = 0x09
	VKReturn         = 0x0D
	VKShift          = 0x10
	VKControl        = 0x11
	VKMenu           = 0x12 // Alt
	VKEscape         = 0x1B
	VKSpace          = 0x20
	VKLeft           = 0x25
	VKUp             = 0x26
	VKRight          = 0x27
	VKDown           = 0x28
	VKDelete         = 0x2E
	VKLWin           = 0x5B
	VKMediaNext      = 0xB0
	VKMediaPrev      = 0xB1
	VKMediaPlay      = 0xB3
	VKVolumeMute     = 0xAD
	VKVolumeDown     = 0xAE
	VKVolumeUp       = 0xAF
	VKBrowserBack    = 0xA6
	VKBrowserForward = 0xA7
)

// Command es un mensaje JSON del panel del iPhone.
type Command struct {
	T    string  `json:"t"`
	Pin  string  `json:"pin,omitempty"`
	Dx   float64 `json:"dx,omitempty"`
	Dy   float64 `json:"dy,omitempty"`
	Text string  `json:"text,omitempty"`
	Del  int     `json:"del,omitempty"` // kb_edit: borrados antes de insertar
}

// Controller traduce comandos del panel a eventos de entrada. Es seguro
// para uso concurrente; los movimientos fraccionarios se acumulan para no
// perder precisión en movimientos lentos.
type Controller struct {
	b Backend

	mu        sync.Mutex
	remX      float64
	remY      float64
	wheelRemV float64
	wheelRemH float64
	dragging  bool
}

func NewController(b Backend) *Controller { return &Controller{b: b} }

func clamp(v, lo, hi float64) float64 {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}

// Execute ejecuta un comando ya autenticado. Devuelve error si el backend
// falla (el panel recibe aviso) o si el comando no es válido.
func (c *Controller) Execute(cmd Command) error {
	c.mu.Lock()
	defer c.mu.Unlock()
	switch cmd.T {
	case "move":
		c.remX += clamp(cmd.Dx, -2000, 2000)
		c.remY += clamp(cmd.Dy, -2000, 2000)
		ix, iy := int(c.remX), int(c.remY)
		c.remX -= float64(ix)
		c.remY -= float64(iy)
		if ix == 0 && iy == 0 {
			return nil
		}
		return c.b.Move(ix, iy)
	case "click":
		return c.clickLocked("left")
	case "double_click":
		if err := c.clickLocked("left"); err != nil {
			return err
		}
		return c.clickLocked("left")
	case "right_click":
		return c.clickLocked("right")
	case "middle_click":
		return c.clickLocked("middle")
	case "drag_start":
		if c.dragging {
			return nil
		}
		if err := c.b.Button("left", true); err != nil {
			return err
		}
		c.dragging = true
		return nil
	case "drag_end":
		return c.releaseDragLocked()
	case "scroll":
		// Panel: dy>0 = dedos bajan (como touchpad: la página sube, rueda +),
		// dx>0 = dedos a la derecha (contenido a la derecha, rueda H −).
		// Factor: 1 px de dedo ≈ 4 unidades de rueda; se acumula la fracción.
		c.wheelRemV += clamp(cmd.Dy, -500, 500) * 4
		c.wheelRemH += clamp(cmd.Dx, -500, 500) * -4
		iv, ih := int(c.wheelRemV), int(c.wheelRemH)
		c.wheelRemV -= float64(iv)
		c.wheelRemH -= float64(ih)
		if iv == 0 && ih == 0 {
			return nil
		}
		return c.b.Wheel(iv, ih)
	case "text":
		return c.typeTextLocked(cmd.Text)
	case "kb_edit":
		// Teclado en vivo: primero borrar N caracteres (autocorrección o
		// tecla borrar) y luego insertar el texto nuevo, en orden.
		del := cmd.Del
		if del < 0 {
			del = 0
		}
		if del > 500 {
			del = 500
		}
		for i := 0; i < del; i++ {
			if err := c.tapKeyLocked(VKBack); err != nil {
				return err
			}
		}
		return c.typeTextLocked(cmd.Text)
	case "key_backspace":
		return c.tapKeyLocked(VKBack)
	case "key_delete":
		return c.tapKeyLocked(VKDelete)
	case "key_enter":
		return c.tapKeyLocked(VKReturn)
	case "key_space":
		return c.tapKeyLocked(VKSpace)
	case "key_tab":
		return c.tapKeyLocked(VKTab)
	case "key_esc":
		return c.tapKeyLocked(VKEscape)
	case "key_left":
		return c.tapKeyLocked(VKLeft)
	case "key_right":
		return c.tapKeyLocked(VKRight)
	case "key_up":
		return c.tapKeyLocked(VKUp)
	case "key_down":
		return c.tapKeyLocked(VKDown)
	case "key_win":
		return c.tapKeyLocked(VKLWin)
	case "key_copy":
		return c.comboLocked(VKControl, 'C')
	case "key_cut":
		return c.comboLocked(VKControl, 'X')
	case "key_paste":
		return c.comboLocked(VKControl, 'V')
	case "key_select_all":
		return c.comboLocked(VKControl, 'A')
	case "key_undo":
		return c.comboLocked(VKControl, 'Z')
	case "key_alt_tab":
		return c.comboLocked(VKMenu, VKTab)
	case "browser_back":
		return c.tapKeyLocked(VKBrowserBack)
	case "browser_forward":
		return c.tapKeyLocked(VKBrowserForward)
	case "media_play":
		return c.tapKeyLocked(VKMediaPlay)
	case "media_prev":
		return c.tapKeyLocked(VKMediaPrev)
	case "media_next":
		return c.tapKeyLocked(VKMediaNext)
	case "vol_up":
		return c.tapKeyLocked(VKVolumeUp)
	case "vol_down":
		return c.tapKeyLocked(VKVolumeDown)
	case "mute":
		return c.tapKeyLocked(VKVolumeMute)
	default:
		return fmt.Errorf("comando desconocido: %s", cmd.T)
	}
}

func (c *Controller) clickLocked(btn string) error {
	if err := c.releaseDragLocked(); err != nil {
		return err
	}
	if err := c.b.Button(btn, true); err != nil {
		return err
	}
	return c.b.Button(btn, false)
}

func (c *Controller) releaseDragLocked() error {
	if !c.dragging {
		return nil
	}
	c.dragging = false
	return c.b.Button("left", false)
}

// ReleaseDrag suelta el botón si quedó mantenido (desconexión, salir…).
func (c *Controller) ReleaseDrag() {
	c.mu.Lock()
	defer c.mu.Unlock()
	_ = c.releaseDragLocked()
}

func (c *Controller) tapKeyLocked(vk uint16) error {
	if err := c.b.Key(vk, true); err != nil {
		return err
	}
	return c.b.Key(vk, false)
}

func (c *Controller) comboLocked(mod, vk uint16) error {
	if err := c.b.Key(mod, true); err != nil {
		return err
	}
	err := c.tapKeyLocked(vk)
	_ = c.b.Key(mod, false)
	return err
}

const maxTextRunes = 5000

func (c *Controller) typeTextLocked(text string) error {
	runes := []rune(text)
	if len(runes) > maxTextRunes {
		runes = runes[:maxTextRunes]
	}
	for _, r := range runes {
		switch r {
		case '\n':
			if err := c.tapKeyLocked(VKReturn); err != nil {
				return err
			}
		case '\r':
			// se ignora: el \n de \r\n ya hizo Intro
		case '\t':
			if err := c.tapKeyLocked(VKTab); err != nil {
				return err
			}
		default:
			for _, unit := range utf16.Encode([]rune{r}) {
				if err := c.b.Unicode(unit, true); err != nil {
					return err
				}
				if err := c.b.Unicode(unit, false); err != nil {
					return err
				}
			}
		}
	}
	return nil
}

// ValidCommandType dice si el tipo es un comando conocido (sin auth).
func ValidCommandType(t string) bool {
	switch t {
	case "move", "click", "double_click", "right_click", "middle_click",
		"drag_start", "drag_end", "scroll", "text", "kb_edit",
		"key_backspace", "key_delete", "key_enter", "key_space", "key_tab",
		"key_esc", "key_left", "key_right", "key_up", "key_down", "key_win",
		"key_copy", "key_cut", "key_paste", "key_select_all", "key_undo",
		"key_alt_tab", "browser_back", "browser_forward",
		"media_play", "media_prev", "media_next", "vol_up", "vol_down", "mute":
		return true
	}
	return false
}
