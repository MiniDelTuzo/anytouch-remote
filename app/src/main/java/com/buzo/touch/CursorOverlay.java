package com.buzo.touch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Cursor flotante (flecha) sobre las demás apps. La punta es el punto de clic.
 *
 * v3 (fluidez): overlay transparente a pantalla completa (NOT_TOUCHABLE /
 * NOT_FOCUSABLE, no bloquea toques) que dibuja la flecha en coordenadas float
 * con aceleración hardware. Ya no se hace updateViewLayout por movimiento
 * (relayout + píxel entero = tirones en v2): la posición objetivo se actualiza
 * al instante y la dibujada la sigue con suavizado exponencial a ritmo de
 * pantalla (Choreographer + delta-time real, ver CursorSmoothing), invalidando
 * solo la zona del cursor. El bucle se para al llegar (sin gasto en reposo).
 *
 * Nota: un overlay a pantalla completa puede salir en capturas de pantalla y
 * algunos contenidos protegidos (DRM) pueden negarse a reproducirse con
 * overlays encima; es el mismo compromiso que cualquier cursor flotante.
 */
public final class CursorOverlay {
    private final Context ctx;
    private final WindowManager wm;
    private CursorView view;

    public CursorOverlay(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public boolean canShow() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx);
    }

    public boolean isShowing() { return view != null; }

    /** Muestra el cursor directamente en (x,y), sin interpolación inicial. */
    public synchronized void show(float x, float y) {
        if (view != null) {
            view.snapTo(x, y);
            return;
        }
        if (!canShow()) return;
        CursorView v = new CursorView(ctx);
        v.snapTo(x, y);
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = 0;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(v, params);
            view = v;
        } catch (Exception e) {
            view = null;
        }
    }

    /** Nueva posición objetivo: el dibujo la sigue suavizado a ritmo de pantalla. */
    public synchronized void move(float x, float y) {
        if (view == null) {
            show(x, y);
            return;
        }
        view.setTarget(x, y);
    }

    /** Salto inmediato sin interpolación (p. ej. tras rotar la tablet). */
    public synchronized void snapTo(float x, float y) {
        if (view == null) {
            show(x, y);
            return;
        }
        view.snapTo(x, y);
    }

    public synchronized void flash() {
        if (view != null) view.flash();
    }

    /** Estado arrastrando (v4): anillo ámbar alrededor de la punta. */
    public synchronized void setDragging(boolean dragging) {
        if (view != null) view.setDragging(dragging);
    }

    public synchronized void hide() {
        if (view != null) {
            view.stopLoop();
            try { wm.removeView(view); } catch (Exception ignored) { }
            view = null;
        }
    }

    private static final class CursorView extends View implements Choreographer.FrameCallback {
        private final float density;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dragRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final Rect dirty = new Rect();

        // Objetivo exacto (clics) y posición dibujada (interpolada), en px float.
        private final float[] target = {0f, 0f};
        private final float[] drawn = {0f, 0f};
        private float flashX, flashY;
        private long flashStartMs = 0;
        private boolean dragging = false;
        private boolean loopRunning = false;
        private long lastFrameNs = 0;

        CursorView(Context c) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            setLayerType(LAYER_TYPE_HARDWARE, null);
            fill.setColor(Color.WHITE);
            fill.setStyle(Paint.Style.FILL);
            stroke.setColor(Color.rgb(2, 32, 54));
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(2.2f * density);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            ring.setColor(Color.rgb(56, 189, 248));
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(3f * density);
            dragRing.setColor(Color.rgb(245, 158, 11));
            dragRing.setStyle(Paint.Style.STROKE);
            dragRing.setStrokeWidth(3f * density);
            shadow.setColor(Color.argb(90, 0, 0, 0));
            shadow.setStyle(Paint.Style.FILL);
            // Flecha clásica con la punta EXACTA en (0,0) = punto de clic.
            float d = density;
            arrow.moveTo(0, 0);
            arrow.lineTo(0, 24 * d);
            arrow.lineTo(7.5f * d, 17.5f * d);
            arrow.lineTo(11.5f * d, 27 * d);
            arrow.lineTo(15.5f * d, 25.2f * d);
            arrow.lineTo(11.8f * d, 16 * d);
            arrow.lineTo(20 * d, 16 * d);
            arrow.close();
        }

        synchronized void setTarget(float x, float y) {
            target[0] = x;
            target[1] = y;
            ensureLoop();
        }

        synchronized void snapTo(float x, float y) {
            target[0] = drawn[0] = x;
            target[1] = drawn[1] = y;
            invalidateCursorZone(x, y, x, y);
        }

        synchronized void flash() {
            flashX = target[0];
            flashY = target[1];
            flashStartMs = System.currentTimeMillis();
            ensureLoop();
            invalidateCursorZone(flashX, flashY, flashX, flashY);
        }

        synchronized void setDragging(boolean d) {
            if (dragging == d) return;
            dragging = d;
            invalidateCursorZone(drawn[0], drawn[1], drawn[0], drawn[1]);
        }

        synchronized void stopLoop() {
            if (loopRunning) {
                Choreographer.getInstance().removeFrameCallback(this);
                loopRunning = false;
            }
            lastFrameNs = 0;
        }

        private void ensureLoop() {
            if (!loopRunning) {
                loopRunning = true;
                lastFrameNs = 0;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        @Override
        public void doFrame(long frameTimeNs) {
            float oldX, oldY;
            boolean arrived;
            boolean flashActive;
            synchronized (this) {
                if (!loopRunning) return;
                double dtMs = lastFrameNs == 0
                        ? 16.7
                        : (frameTimeNs - lastFrameNs) / 1_000_000.0;
                lastFrameNs = frameTimeNs;
                // dt acotado: un parón largo no debe dar un salto raro,
                // y un dt diminuto no debe congelar el cursor.
                if (dtMs < 1.0) dtMs = 1.0;
                if (dtMs > 50.0) dtMs = 50.0;
                oldX = drawn[0];
                oldY = drawn[1];
                arrived = CursorSmoothing.step(drawn, target, dtMs, CursorSmoothing.TAU_MS);
                flashActive = flashStartMs > 0
                        && System.currentTimeMillis() - flashStartMs < 340;
                if (arrived && !flashActive) {
                    loopRunning = false;
                    lastFrameNs = 0;
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
            invalidateCursorZone(oldX, oldY, drawn[0], drawn[1]);
            if (flashActive) invalidateCursorZone(flashX, flashY, flashX, flashY);
        }

        /** Invalida solo el rectángulo que cubre flecha + anillo en ambas posiciones. */
        private void invalidateCursorZone(float x1, float y1, float x2, float y2) {
            float pad = 34f * density; // anillo de clic llega a ~28dp de la punta
            int left = (int) Math.floor(Math.min(x1, x2) - pad);
            int top = (int) Math.floor(Math.min(y1, y2) - pad);
            int right = (int) Math.ceil(Math.max(x1, x2) + pad);
            int bottom = (int) Math.ceil(Math.max(y1, y2) + pad);
            dirty.set(left, top, right, bottom);
            invalidate(dirty);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            synchronized (this) {
                if (w > 0 && h > 0) {
                    target[0] = Math.max(0, Math.min(target[0], w - 1));
                    target[1] = Math.max(0, Math.min(target[1], h - 1));
                    drawn[0] = Math.max(0, Math.min(drawn[0], w - 1));
                    drawn[1] = Math.max(0, Math.min(drawn[1], h - 1));
                }
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float d = density;
            float x = drawn[0];
            float y = drawn[1];

            long elapsed = flashStartMs > 0 ? System.currentTimeMillis() - flashStartMs : -1;
            if (elapsed >= 0 && elapsed < 320) {
                float t = elapsed / 320f;
                ring.setAlpha((int) (230 * (1 - t)));
                canvas.drawCircle(flashX + 2 * d, flashY + 2 * d, (6 + 20 * t) * d, ring);
            }

            if (dragging) {
                // Anillo ámbar: se está arrastrando en vivo. No tapa la punta.
                canvas.drawCircle(x + 2 * d, y + 2 * d, 13 * d, dragRing);
            }

            canvas.save();
            canvas.translate(x + 1.5f * d, y + 2f * d);
            canvas.drawPath(arrow, shadow);
            canvas.restore();
            canvas.save();
            canvas.translate(x, y);
            canvas.drawPath(arrow, fill);
            canvas.drawPath(arrow, stroke);
            canvas.restore();
        }
    }
}
