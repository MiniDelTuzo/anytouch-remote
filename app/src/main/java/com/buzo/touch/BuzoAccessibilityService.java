package com.buzo.touch;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Despacha gestos (tap, doble tap, pulsación larga, swipe), acciones globales
 * y escritura en el campo enfocado. Es el "ratón" real de BuzoTouch.
 */
public class BuzoAccessibilityService extends AccessibilityService {
    public static volatile BuzoAccessibilityService instance;

    public static final class Res {
        public final boolean ok;
        public final String msg;    // español
        public final String msgEn;  // inglés (null = usar msg)
        public Res(boolean ok, String msg) { this(ok, msg, null); }
        public Res(boolean ok, String msg, String msgEn) {
            this.ok = ok; this.msg = msg; this.msgEn = msgEn;
        }
        public String msgFor(boolean es) {
            return es || msgEn == null ? msg : msgEn;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        if (instance == this) instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    // ---------- Gestos ----------
    private boolean dispatch(GestureDescription gesture) {
        try {
            return dispatchGesture(gesture, null, null);
        } catch (Exception e) {
            return false;
        }
    }

    private static GestureDescription stroke(float x1, float y1, float x2, float y2,
                                             long startMs, long durationMs) {
        Path p = new Path();
        p.moveTo(x1, y1);
        if (x1 != x2 || y1 != y2) p.lineTo(x2, y2);
        else p.lineTo(x1 + 0.1f, y1 + 0.1f);
        GestureDescription.Builder b = new GestureDescription.Builder();
        b.addStroke(new GestureDescription.StrokeDescription(p, startMs, Math.max(1, durationMs)));
        return b.build();
    }

    public boolean tap(float x, float y) {
        return dispatch(stroke(x, y, x, y, 0, 60));
    }

    public boolean doubleTap(float x, float y) {
        Path p1 = new Path(); p1.moveTo(x, y); p1.lineTo(x + 0.1f, y + 0.1f);
        Path p2 = new Path(); p2.moveTo(x, y); p2.lineTo(x + 0.1f, y + 0.1f);
        GestureDescription.Builder b = new GestureDescription.Builder();
        b.addStroke(new GestureDescription.StrokeDescription(p1, 0, 55));
        b.addStroke(new GestureDescription.StrokeDescription(p2, 140, 55));
        return dispatch(b.build());
    }

    public boolean longPress(float x, float y) {
        return dispatch(stroke(x, y, x, y, 0, 650));
    }

    public boolean swipe(float x1, float y1, float x2, float y2, long durationMs) {
        return dispatch(stroke(x1, y1, x2, y2, 0, durationMs));
    }

    // ---------- Arrastre en vivo (v4): segmentos continuados ----------
    // Último segmento despachado con willContinue=true; el siguiente se crea
    // con continueStroke() para que el dedo virtual siga puesto entre gestos.
    private GestureDescription.StrokeDescription lastDragStroke;

    /**
     * Despacha un segmento del arrastre en vivo. El inicial posa el dedo en
     * (x1,y1); los siguientes continúan el anterior (su inicio debe ser el
     * fin del previo) y el final (willContinue=false) levanta el dedo.
     * El callback se entrega en el hilo principal.
     */
    public boolean dispatchDragSegment(float x1, float y1, float x2, float y2,
                                       long durationMs, boolean willContinue,
                                       boolean initial, GestureResultCallback callback) {
        try {
            Path p = new Path();
            p.moveTo(x1, y1);
            if (x1 != x2 || y1 != y2) p.lineTo(x2, y2);
            // Sin lineTo si es espera: trazo de longitud cero = dedo quieto,
            // y el punto final coincide exacto con el inicio del siguiente.
            GestureDescription.StrokeDescription stroke;
            if (initial) {
                stroke = new GestureDescription.StrokeDescription(
                        p, 0, Math.max(1, durationMs), willContinue);
            } else {
                if (lastDragStroke == null) return false;
                stroke = lastDragStroke.continueStroke(
                        p, 0, Math.max(1, durationMs), willContinue);
            }
            GestureDescription.Builder b = new GestureDescription.Builder();
            b.addStroke(stroke);
            boolean ok = dispatchGesture(b.build(), callback,
                    new android.os.Handler(android.os.Looper.getMainLooper()));
            if (ok) lastDragStroke = stroke;
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    /** Levanta el dedo del arrastre ya, best effort (tras un fallo/timeout). */
    public boolean liftDragFinger(float x, float y) {
        if (lastDragStroke == null) return false;
        try {
            Path p = new Path();
            p.moveTo(x, y);
            GestureDescription.StrokeDescription stroke =
                    lastDragStroke.continueStroke(p, 0, 30, false);
            GestureDescription.Builder b = new GestureDescription.Builder();
            b.addStroke(stroke);
            boolean ok = dispatchGesture(b.build(), null,
                    new android.os.Handler(android.os.Looper.getMainLooper()));
            lastDragStroke = null;
            return ok;
        } catch (Exception e) {
            lastDragStroke = null;
            return false;
        }
    }

    public void clearDragStroke() {
        lastDragStroke = null;
    }

    public boolean global(int action) {
        try { return performGlobalAction(action); } catch (Exception e) { return false; }
    }

    // ---------- Texto ----------
    private AccessibilityNodeInfo findEditable() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused != null) {
            if (focused.isEditable()) return focused;
            AccessibilityNodeInfo child = searchEditable(focused, true);
            if (child != null) return child;
        }
        return searchEditable(root, true);
    }

    private AccessibilityNodeInfo searchEditable(AccessibilityNodeInfo node, boolean onlyFocused) {
        if (node == null) return null;
        if (node.isEditable() && (!onlyFocused || node.isFocused())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = searchEditable(node.getChild(i), onlyFocused);
            if (found != null) return found;
        }
        return null;
    }

    private static String nodeText(AccessibilityNodeInfo node) {
        CharSequence t = node.getText();
        if (t == null) return "";
        CharSequence hint = null;
        if (Build.VERSION.SDK_INT >= 26) hint = node.getHintText();
        if (hint != null && hint.toString().equals(t.toString())
                && node.getTextSelectionStart() < 0) {
            return "";
        }
        return t.toString();
    }

    private Res setNodeText(AccessibilityNodeInfo node, String newText, int cursor) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText);
        boolean ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!ok) {
            return new Res(false, "Ese campo no acepta texto por accesibilidad. Tócalo en la tablet y prueba otra vez.",
                    "That field does not accept text via accessibility. Tap it on the tablet and try again.");
        }
        Bundle sel = new Bundle();
        int c = Math.max(0, Math.min(cursor, newText.length()));
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, c);
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, c);
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
        return new Res(true, "Texto enviado a la tablet", "Text sent to the tablet");
    }

    public Res insertText(String insert) {
        AccessibilityNodeInfo node = findEditable();
        if (node == null) {
            return new Res(false, "No hay ningún campo de texto seleccionado en la tablet. Toca primero el campo donde quieres escribir.",
                    "No text field is selected on the tablet. Tap the field where you want to type first.");
        }
        String cur = nodeText(node);
        int start = node.getTextSelectionStart();
        int end = node.getTextSelectionEnd();
        if (start < 0 || end < 0 || start > cur.length() || end > cur.length()) {
            start = end = cur.length();
        }
        if (start > end) { int tmp = start; start = end; end = tmp; }
        String next = cur.substring(0, start) + insert + cur.substring(end);
        return setNodeText(node, next, start + insert.length());
    }

    public Res backspace() {
        AccessibilityNodeInfo node = findEditable();
        if (node == null) {
            return new Res(false, "No hay ningún campo de texto seleccionado en la tablet.",
                    "No text field is selected on the tablet.");
        }
        String cur = nodeText(node);
        int start = node.getTextSelectionStart();
        int end = node.getTextSelectionEnd();
        if (start < 0 || end < 0 || start > cur.length() || end > cur.length()) {
            start = end = cur.length();
        }
        if (start > end) { int tmp = start; start = end; end = tmp; }
        if (start == end) {
            if (start == 0) return new Res(false, "Nada que borrar", "Nothing to delete");
            start = start - 1;
        }
        String next = cur.substring(0, start) + cur.substring(end);
        Res r = setNodeText(node, next, start);
        return r.ok ? new Res(true, "") : r;
    }

    public Res enter() {
        AccessibilityNodeInfo node = findEditable();
        if (node == null) {
            return new Res(false, "No hay ningún campo de texto seleccionado en la tablet.",
                    "No text field is selected on the tablet.");
        }
        if (Build.VERSION.SDK_INT >= 30) {
            boolean ok = node.performAction(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
            if (ok) return new Res(true, "");
        }
        // Fallback: salto de línea (campos multilínea)
        Res r = insertText("\n");
        return r.ok ? new Res(true, "") : new Res(false,
                "Ese campo no acepta Intro por accesibilidad. Pulsa Intro en el teclado de la tablet.",
                "That field does not accept Enter via accessibility. Press Enter on the tablet keyboard.");
    }
}
