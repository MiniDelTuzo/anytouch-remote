"use strict";
/* Prueba la lógica JS real de panel.html en Node con stubs de DOM/WebSocket.
   Verifica: curva de aceleración, coalesced events + fallback, throttle de
   movimientos, flush antes del clic y gestos tap/doble/scroll/drag intactos. */
const fs = require("fs");
const vm = require("vm");
const path = require("path");

const html = fs.readFileSync(path.join(__dirname, "assets/panel.html"), "utf8");
const script = html.match(/<script>([\s\S]*)<\/script>/)[1];

let pass = 0, fail = 0;
function check(name, ok, extra) {
  if (ok) { pass++; console.log("PASS " + name); }
  else { fail++; console.log("FAIL " + name + (extra ? " :: " + extra : "")); }
}

// --- Reloj y timers falsos ---
let now = 1000000;
let timers = [];
function fakeSetTimeout(fn, ms) {
  const t = { fn, at: now + (ms || 0), id: timers.length + 1, cleared: false };
  timers.push(t); return t.id;
}
function fakeClearTimeout(id) {
  timers.forEach(t => { if (t.id === id) t.cleared = true; });
}
function advance(ms) {
  const end = now + ms;
  for (;;) {
    const due = timers.filter(t => !t.cleared && t.at <= end).sort((a, b) => a.at - b.at)[0];
    if (!due) break;
    now = Math.max(now, due.at); due.cleared = true; due.fn();
  }
  now = end;
}

// --- Stubs DOM ---
function makeEl(id) {
  const el = {
    id, style: {}, value: id === "sens" ? "1.6" : "", textContent: "", className: "",
    listeners: {}, attrs: {},
    classList: {
      _s: new Set(),
      add(c) { this._s.add(c); }, remove(c) { this._s.delete(c); },
      toggle(c, force) { if (force) this._s.add(c); else this._s.delete(c); },
      contains(c) { return this._s.has(c); }
    },
    addEventListener(ev, fn) { (this.listeners[ev] = this.listeners[ev] || []).push(fn); },
    getAttribute(k) { return this.attrs[k]; },
    setPointerCapture() {}, selectionStart: 0, setSelectionRange() {},
    getBoundingClientRect() { return { left: 0, top: 0, width: 390, height: 500 }; },
    fire(ev, e) { (this.listeners[ev] || []).forEach(fn => fn(e)); }
  };
  return el;
}
const els = {};
const cmdButtons = ["click", "back", "media_play"].map(c => {
  const b = makeEl("btn-" + c); b.attrs["data-cmd"] = c; return b;
});
const navButtons = ["padView", "kbView", "mediaView"].map(v => {
  const b = makeEl("nav-" + v); b.attrs["data-view"] = v;
  if (v === "padView") b.classList.add("active");
  return b;
});
let wsInstance = null;
class FakeWS {
  constructor(url) { this.url = url; this.readyState = 1; this.sent = []; this.bufferedAmount = 0; wsInstance = this; }
  send(s) { this.sent.push(JSON.parse(s)); }
  close() { this.readyState = 3; if (this.onclose) this.onclose(); }
}
const sandbox = {
  console, Map, Set, Array, JSON, Math, Number, Date: { now: () => now },
  setTimeout: fakeSetTimeout, clearTimeout: fakeClearTimeout,
  sessionStorage: { _m: {}, getItem(k) { return this._m[k] || null; },
    setItem(k, v) { this._m[k] = v; }, removeItem(k) { delete this._m[k]; } },
  location: { protocol: "http:", host: "172.20.10.10:8765" },
  WebSocket: FakeWS,
  requestAnimationFrame: fn => fakeSetTimeout(() => fn(now), 16),
  document: {
    documentElement: {},
    getElementById(id) { return els[id] || (els[id] = makeEl(id)); },
    querySelector(sel) { return navButtons[0]; },
    querySelectorAll(sel) {
      if (sel === "[data-cmd]") return cmdButtons;
      if (sel === "nav button") return navButtons;
      return [];
    },
    addEventListener() {}
  }
};
sandbox.window = sandbox;
vm.createContext(sandbox);
vm.runInContext(script, sandbox);

// Auth
wsInstance.onopen();
els.pinInput.value = "123456";
els.pinInput.fire("input", {});
check("envía auth con PIN", wsInstance.sent.some(m => m.t === "auth" && m.pin === "123456"));
wsInstance.onmessage({ data: JSON.stringify({ t: "auth_ok" }) });
wsInstance.sent.length = 0;

const pad = els.pad;
function ev(x, y, opts) {
  return Object.assign({ pointerId: 1, clientX: x, clientY: y, timeStamp: now,
    preventDefault() {} }, opts || {});
}
function moves() { return wsInstance.sent.filter(m => m.t === "move"); }
function sumMoves() {
  return moves().reduce((a, m) => ({ dx: a.dx + m.dx, dy: a.dy + m.dy }), { dx: 0, dy: 0 });
}

// Curva de aceleración (función pura expuesta en el contexto)
check("accelGain lento = 1", sandbox.accelGain(0.1) === 1 && sandbox.accelGain(0.25) === 1);
check("accelGain rápido <= 1.35", sandbox.accelGain(3) <= 1.35 && sandbox.accelGain(3) > 1.3);
check("accelGain monótona y continua",
  sandbox.accelGain(0.5) < sandbox.accelGain(1) && sandbox.accelGain(0.26) < 1.01);

// Movimiento lento sin coalesced (fallback): 10px en 100ms -> ganancia 1, sens 1.6
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(100, 100));
advance(100);
pad.fire("pointermove", ev(120, 100));
let s = sumMoves();
check("fallback sin coalesced: dx=32 (20px*1.6)", Math.abs(s.dx - 32) < 0.01, JSON.stringify(s));
pad.fire("pointerup", ev(120, 100));
advance(400); // que no quede tap fantasma (movedDist>=12)
check("arrastre lento no genera clic", !wsInstance.sent.some(m => m.t === "click"));

// Coalesced: 3 subeventos de 10px en un frame lento -> suma completa
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(0, 0));
advance(300);
const subs = [ev(10, 0), ev(20, 0), ev(30, 0)];
pad.fire("pointermove", ev(30, 0, { getCoalescedEvents: () => subs }));
s = sumMoves();
check("coalesced suma los 3 tramos (30px*1.6=48)", Math.abs(s.dx - 48) < 0.01, JSON.stringify(s));
pad.fire("pointerup", ev(30, 0));

// Throttle: ráfaga de moves en <8ms se coalesce; el resto sale al vencer
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(0, 0));
advance(200);
pad.fire("pointermove", ev(5, 0));       // sale ya (pasó el throttle)
const afterFirst = moves().length;
pad.fire("pointermove", ev(10, 0));      // dentro de 8ms: se acumula
pad.fire("pointermove", ev(15, 0));
check("throttle coalesce la ráfaga", moves().length === afterFirst,
  "moves=" + moves().length);
advance(10);
check("lo acumulado sale tras ~8ms", moves().length === afterFirst + 1);
s = sumMoves();
check("sin pérdida en la ráfaga (15px, con algo de aceleración)",
  s.dx >= 15 * 1.6 && s.dx <= 15 * 1.6 * 1.35, JSON.stringify(s));
pad.fire("pointerup", ev(15, 0));
advance(400);

// Flush antes del clic: move pendiente + tap -> move llega antes que click
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(50, 50));
advance(200);
pad.fire("pointermove", ev(53, 50));     // sale
pad.fire("pointermove", ev(55, 50));     // pendiente por throttle
pad.fire("pointerup", ev(55, 50));       // movedDist=5 <12 y rápido: tap tras 300ms
advance(350);
const types = wsInstance.sent.map(m => m.t);
check("flush de move antes del clic",
  types.indexOf("click") > 0 && types.lastIndexOf("move") < types.indexOf("click"),
  types.join(","));
s = sumMoves();
check("posición final completa antes del clic (5px*1.6=8)", Math.abs(s.dx - 8) < 0.5,
  JSON.stringify(s));

// Doble tap
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(10, 10)); advance(60); pad.fire("pointerup", ev(10, 10));
advance(120);
pad.fire("pointerdown", ev(10, 10)); advance(60); pad.fire("pointerup", ev(10, 10));
advance(400);
check("doble tap = double_click sin click suelto",
  wsInstance.sent.some(m => m.t === "double_click") &&
  !wsInstance.sent.some(m => m.t === "click"),
  wsInstance.sent.map(m => m.t).join(","));

// Scroll 2 dedos
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(100, 200));
pad.fire("pointerdown", ev(150, 200, { pointerId: 2 }));
advance(50);
pad.fire("pointermove", ev(100, 230, { pointerId: 1 }));
pad.fire("pointermove", ev(150, 230, { pointerId: 2 }));
check("scroll 2 dedos envía scroll", wsInstance.sent.some(m => m.t === "scroll"),
  wsInstance.sent.map(m => m.t).join(","));
pad.fire("pointerup", ev(100, 230));
pad.fire("pointerup", ev(150, 230, { pointerId: 2 }));
advance(400);
check("scroll no genera clic fantasma", !wsInstance.sent.some(m => m.t === "click"));

// Drag: mantener 520ms, mover, soltar
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(80, 80));
advance(600);
check("mantener = drag_start", wsInstance.sent.some(m => m.t === "drag_start"));
pad.fire("pointermove", ev(120, 80));
pad.fire("pointerup", ev(120, 80));
const dt2 = wsInstance.sent.map(m => m.t);
check("soltar = drag_end tras los moves",
  dt2.indexOf("drag_end") > dt2.lastIndexOf("move") && dt2.includes("drag_end"),
  dt2.join(","));
advance(400);
check("soltar tras arrastrar no genera clic fantasma",
  !wsInstance.sent.some(m => m.t === "click"));

// Segundo dedo durante el drag: drag_end antes que el scroll, sin clic
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(80, 80));
advance(600);
pad.fire("pointermove", ev(110, 80));
pad.fire("pointerdown", ev(160, 80, { pointerId: 2 }));
const dt3 = wsInstance.sent.map(m => m.t);
check("segundo dedo cierra el drag en vivo",
  dt3.includes("drag_start") && dt3.includes("drag_end") &&
  dt3.indexOf("drag_end") > dt3.lastIndexOf("move"), dt3.join(","));
advance(50);
pad.fire("pointermove", ev(110, 120));
pad.fire("pointermove", ev(160, 120, { pointerId: 2 }));
pad.fire("pointerup", ev(110, 120));
pad.fire("pointerup", ev(160, 120, { pointerId: 2 }));
advance(400);
check("scroll tras drag sin clic fantasma",
  !wsInstance.sent.some(m => m.t === "click"));

// pointercancel durante el drag: drag_end (levantar el dedo en la tablet)
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(80, 80));
advance(600);
pad.fire("pointermove", ev(120, 90));
pad.fire("pointercancel", ev(120, 90));
check("pointercancel = drag_end",
  wsInstance.sent.some(m => m.t === "drag_start") &&
  wsInstance.sent.some(m => m.t === "drag_end"));
advance(400);
check("pointercancel sin clic fantasma",
  !wsInstance.sent.some(m => m.t === "click"));

// Ayuda del panel: arrastre en vivo en español simple
check("ayuda describe el arrastre en vivo", html.includes("arrastrar en vivo"));
check("panel PC: clic derecho y teclado en vivo",
  html.includes("right_click") && html.includes("kbLive") && html.includes("EN VIVO"));

// Toque con 2 dedos = clic derecho
wsInstance.sent.length = 0;
pad.fire("pointerdown", ev(100, 200));
pad.fire("pointerdown", ev(150, 200, { pointerId: 2 }));
advance(80);
pad.fire("pointerup", ev(100, 200));
pad.fire("pointerup", ev(150, 200, { pointerId: 2 }));
advance(400);
check("toque 2 dedos = right_click sin click izquierdo",
  wsInstance.sent.some(m => m.t === "right_click") &&
  !wsInstance.sent.some(m => m.t === "click"),
  wsInstance.sent.map(m => m.t).join(","));

// ---- Teclado en vivo: diff puro ----
const de = sandbox.diffEdit;
check("diff escribir", JSON.stringify(de("hol", "hola")) === JSON.stringify({del:0, text:"a"}));
check("diff borrar", JSON.stringify(de("hola", "hol")) === JSON.stringify({del:1, text:""}));
check("diff autocorrección sustituye solo lo que cambia",
  JSON.stringify(de("hola", "Hola")) === JSON.stringify({del:1, text:"H"}) &&
  JSON.stringify(de("casa", "caza")) === JSON.stringify({del:1, text:"z"}),
  JSON.stringify(de("hola", "Hola")));
check("diff emoji no se parte",
  JSON.stringify(de("a", "a\u{1F600}")) === JSON.stringify({del:0, text:"\u{1F600}"}));
check("diff borrar emoji cuenta 1",
  JSON.stringify(de("a\u{1F600}", "a")) === JSON.stringify({del:1, text:""}));
check("diff intro", JSON.stringify(de("hola", "hola\n")) === JSON.stringify({del:0, text:"\n"}));

// Teclado en vivo de extremo a extremo en el panel
const kb = els.kbLive;
function typeKb(v) { kb.value = v; kb.fire("input", {}); }
wsInstance.sent.length = 0;
typeKb("h"); typeKb("ho"); typeKb("hol"); typeKb("hola");
let edits = wsInstance.sent.filter(m => m.t === "kb_edit");
check("cada tecla sale en vivo y en orden",
  edits.map(e => e.text).join("") === "hola" && edits.every(e => !e.del),
  JSON.stringify(edits));
wsInstance.sent.length = 0;
typeKb("Hola"); // autocorrector
edits = wsInstance.sent.filter(m => m.t === "kb_edit");
check("autocorrección borra e inserta",
  edits.length === 1 && edits[0].del === 1 && edits[0].text === "H",
  JSON.stringify(edits));
wsInstance.sent.length = 0;
typeKb("Hola\u{1F600}"); typeKb("Hola"); typeKb("Hola\n");
edits = wsInstance.sent.filter(m => m.t === "kb_edit");
check("emoji, su borrado e intro en vivo",
  edits.length === 3 && edits[0].text === "\u{1F600}" &&
  edits[1].del === 1 && edits[2].text === "\n",
  JSON.stringify(edits));
// Borrar con el espejo vacío (keydown directo)
kb.value = ""; sandbox.processKbLive && null;
wsInstance.sent.length = 0;
// kbLast quedó en "Hola\n": primero sincronizar espejo vacío sin enviar
kb.fire("input", {}); wsInstance.sent.length = 0;
kb.fire("keydown", { key: "Backspace", keyCode: 8, preventDefault() {} });
edits = wsInstance.sent.filter(m => m.t === "kb_edit");
check("borrar con espejo vacío manda del=1",
  edits.length === 1 && edits[0].del === 1, JSON.stringify(edits));

console.log("Panel: " + pass + " PASS, " + fail + " FAIL");
process.exit(fail ? 1 : 0);
