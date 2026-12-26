package com.buzo.touch;

/**
 * Máquina de estados del arrastre EN VIVO (v4), Java puro y probable en JVM.
 *
 * Modelo: al empezar, el «dedo» virtual se posa en el origen y se mantiene
 * un instante (INITIAL_HOLD_MS) para que la app agarre lo que haya debajo
 * (icono, texto, mapa). Después, cada segmento completado despacha el
 * siguiente hacia la última posición objetivo conocida: los movimientos que
 * llegan mientras un segmento está en vuelo se coalescen (solo importa el
 * punto más reciente, nunca se pierde el final). Si no hay movimiento, se
 * despachan segmentos de espera cortos para que el dedo siga puesto sin que
 * el sistema cancele el gesto. Al soltar (o cancelar), el segmento final
 * lleva el dedo al punto exacto y lo levanta (willContinue=false).
 *
 * Fallback honesto: si el sistema rechaza/cancela la continuación, se pasa
 * al comportamiento v3 (swipe completo al soltar) para ese arrastre, con
 * intento de levantar el dedo antes para que nunca quede «pegado».
 *
 * Todas las llamadas deben hacerse desde el mismo hilo (en Android, el
 * principal; los callbacks de gesto se entregan ahí).
 */
public final class DragStateMachine {
    public interface Sink {
        /**
         * Despacha un segmento de gesto. Devuelve false si el sistema lo
         * rechaza en el acto. El resultado asíncrono llega por
         * onSegmentCompleted/onSegmentCancelled con el mismo seq.
         */
        boolean dispatchSegment(int seq, float fromX, float fromY,
                                float toX, float toY, long durationMs,
                                boolean willContinue, boolean initial);
        /** Intento de levantar el dedo ya (tras un fallo), best effort. */
        void liftFinger(float x, float y);
        /** Fallback v3: swipe completo (o clic largo si longPress) al soltar. */
        void fallbackSwipe(float fromX, float fromY, float toX, float toY,
                           boolean longPress);
        /** El arrastre terminó del todo (dedo levantado o fallback hecho). */
        void onFinished();
    }

    // Pausa inicial con el dedo puesto: da tiempo a que la app «agarre»
    // (p. ej. el long-press que recoge un icono en el launcher ~400 ms).
    static final long INITIAL_HOLD_MS = 450;
    // Segmento de movimiento: corto para seguir al dedo sin retraso.
    static final long MOVE_SEGMENT_MS = 24;
    // Espera con el dedo quieto: mantiene el gesto vivo y acota el retraso
    // al soltar a este tiempo como máximo.
    static final long IDLE_HOLD_MS = 80;
    // Distancia máxima por segmento de movimiento (evita saltos imposibles).
    static final float MAX_SEGMENT_PX = 260f;
    // Por debajo de esto, soltar sin mover = clic largo (como en v3).
    static final float LONG_PRESS_MAX_DIST = 28f;
    static final long LONG_PRESS_TOTAL_MS = 650;

    private static final int IDLE = 0, LIVE = 1, ENDING = 2, FALLBACK = 3;
    private static final int KIND_INITIAL = 0, KIND_MOVE = 1,
            KIND_IDLE = 2, KIND_FINAL = 3;

    private final Sink sink;
    private int state = IDLE;
    private int nextSeq = 1;
    private int inFlightSeq = 0;
    private int inFlightKind = -1;
    private float originX, originY;
    private float targetX, targetY;
    private float lastEndX, lastEndY;   // fin del último segmento despachado
    private float inFlightEndX, inFlightEndY;
    private long startMs;
    private boolean movedLive;          // ya hubo segmento de movimiento en vivo
    private boolean pendingEnd;         // soltar/cancelar pedido con segmento en vuelo
    private boolean pendingCancel;      // el fin pedido es cancelación (solo levantar)
    private float endX, endY;

    public DragStateMachine(Sink sink) {
        this.sink = sink;
    }

    public synchronized boolean isActive() { return state != IDLE; }
    public synchronized boolean isLive() { return state == LIVE || state == ENDING; }
    public synchronized boolean isFallback() { return state == FALLBACK; }

    /** Empieza el arrastre en (x,y). liveAvailable=false => directo a fallback. */
    public synchronized boolean start(float x, float y, long nowMs, boolean liveAvailable) {
        if (state != IDLE) return false;
        originX = targetX = lastEndX = x;
        originY = targetY = lastEndY = y;
        startMs = nowMs;
        movedLive = false;
        pendingEnd = false;
        pendingCancel = false;
        if (!liveAvailable) {
            state = FALLBACK;
            return true;
        }
        state = LIVE;
        if (!dispatch(KIND_INITIAL, x, y, x, y, INITIAL_HOLD_MS, true, true)) {
            // El dedo nunca se posó: fallback limpio al soltar, sin lift.
            state = FALLBACK;
            inFlightSeq = 0;
        }
        return true;
    }

    /** Nueva posición objetivo (coalesce: solo cuenta la última). */
    public synchronized void moveTo(float x, float y) {
        if (state == LIVE && !pendingEnd) {
            targetX = x;
            targetY = y;
        } else if (state == FALLBACK) {
            targetX = x;
            targetY = y;
        }
    }

    /** El usuario suelta en (x,y): levantar ahí (o fallback si no hay vivo). */
    public synchronized void end(float x, float y, long nowMs) {
        if (state == IDLE || state == ENDING) return;
        targetX = x;
        targetY = y;
        if (state == FALLBACK) {
            finishWithFallback(x, y);
            return;
        }
        pendingEnd = true;
        pendingCancel = false;
        endX = x;
        endY = y;
        if (inFlightSeq == 0) dispatchFinal(nowMs);
    }

    /**
     * Cancelación limpia (desconexión, parar, segundo dedo, clic, rotación):
     * levantar el dedo donde esté, sin fallback ni swipe extra.
     */
    public synchronized void cancel(long nowMs) {
        if (state == IDLE || state == ENDING) return;
        if (state == FALLBACK) {
            state = IDLE;
            sink.onFinished();
            return;
        }
        pendingEnd = true;
        pendingCancel = true;
        endX = targetX;
        endY = targetY;
        if (inFlightSeq == 0) dispatchFinal(nowMs);
    }

    public synchronized void onSegmentCompleted(int seq, long nowMs) {
        if (seq != inFlightSeq || state == IDLE || state == FALLBACK) return;
        inFlightSeq = 0;
        lastEndX = inFlightEndX;
        lastEndY = inFlightEndY;
        if (state == ENDING) {
            state = IDLE;
            sink.onFinished();
            return;
        }
        if (pendingEnd) {
            dispatchFinal(nowMs);
            return;
        }
        pumpNext();
    }

    public synchronized void onSegmentCancelled(int seq, long nowMs) {
        if (seq != inFlightSeq || state == IDLE || state == FALLBACK) return;
        inFlightSeq = 0;
        // El sistema ya levantó el dedo: no hay que levantar nada más.
        if (state == ENDING) {
            state = IDLE;
            sink.onFinished();
            return;
        }
        if (pendingEnd) {
            if (pendingCancel) {
                state = IDLE;
                sink.onFinished();
            } else {
                // Soltó y el gesto se canceló: completar como en v3.
                finishWithFallback(endX, endY);
            }
            return;
        }
        state = FALLBACK;
    }

    /** El callback nunca llegó: no dejar el dedo pegado ni la máquina colgada. */
    public synchronized void segmentTimedOut(int seq, long nowMs) {
        if (seq != inFlightSeq || state == IDLE || state == FALLBACK) return;
        int kind = inFlightKind;
        inFlightSeq = 0;
        // El segmento en vuelo es el último despachado: su fin es el punto
        // desde el que la continuación de levantamiento debe arrancar.
        sink.liftFinger(inFlightEndX, inFlightEndY);
        if (state == ENDING || kind == KIND_FINAL) {
            if (pendingEnd && !pendingCancel && state != ENDING) {
                finishWithFallback(endX, endY);
            } else {
                state = IDLE;
                sink.onFinished();
            }
            return;
        }
        if (pendingEnd) {
            if (pendingCancel) {
                state = IDLE;
                sink.onFinished();
            } else {
                finishWithFallback(endX, endY);
            }
            return;
        }
        state = FALLBACK;
    }

    // ---------- Internos ----------
    private boolean dispatch(int kind, float fromX, float fromY,
                             float toX, float toY, long durationMs,
                             boolean willContinue, boolean initial) {
        int seq = nextSeq++;
        inFlightSeq = seq;
        inFlightKind = kind;
        inFlightEndX = toX;
        inFlightEndY = toY;
        boolean ok;
        try {
            ok = sink.dispatchSegment(seq, fromX, fromY, toX, toY,
                    Math.max(1, durationMs), willContinue, initial);
        } catch (Exception e) {
            ok = false;
        }
        // Si devuelve false, el llamador decide el fallback/lift.
        return ok;
    }

    private void pumpNext() {
        float dx = targetX - lastEndX;
        float dy = targetY - lastEndY;
        double dist = Math.hypot(dx, dy);
        if (dist > 0.5) {
            float toX = targetX, toY = targetY;
            if (dist > MAX_SEGMENT_PX) {
                float k = (float) (MAX_SEGMENT_PX / dist);
                toX = lastEndX + dx * k;
                toY = lastEndY + dy * k;
                dist = MAX_SEGMENT_PX;
            }
            long dur = Math.max(MOVE_SEGMENT_MS,
                    Math.min(140, Math.round(dist * 0.35)));
            if (dispatch(KIND_MOVE, lastEndX, lastEndY, toX, toY, dur, true, false)) {
                movedLive = true;
            } else {
                liveDispatchFailed();
            }
        } else {
            if (!dispatch(KIND_IDLE, lastEndX, lastEndY, lastEndX, lastEndY,
                    IDLE_HOLD_MS, true, false)) {
                liveDispatchFailed();
            }
        }
    }

    private void dispatchFinal(long nowMs) {
        state = ENDING;
        double distTotal = Math.hypot(endX - originX, endY - originY);
        double distSeg = Math.hypot(endX - lastEndX, endY - lastEndY);
        long dur;
        if (pendingCancel) {
            dur = 40;
        } else if (distTotal < LONG_PRESS_MAX_DIST) {
            // Sin mover: que el total con el dedo puesto sea un clic largo.
            dur = Math.max(40, Math.min(LONG_PRESS_TOTAL_MS,
                    LONG_PRESS_TOTAL_MS - (nowMs - startMs)));
        } else if (!movedLive) {
            // Soltó durante la pausa de agarre: mover con calma, como el
            // swipe de v3, para que la app siga el arrastre.
            dur = Math.max(180, Math.min(800, Math.round(180 + distSeg * 0.4)));
        } else {
            dur = Math.max(50, Math.min(400, Math.round(50 + distSeg * 0.25)));
        }
        if (!dispatch(KIND_FINAL, lastEndX, lastEndY, endX, endY, dur, false, false)) {
            inFlightSeq = 0;
            sink.liftFinger(lastEndX, lastEndY);
            if (pendingCancel) {
                state = IDLE;
                sink.onFinished();
            } else {
                finishWithFallback(endX, endY);
            }
        }
    }

    /** Un segmento en vivo fue rechazado en el acto: levantar y a fallback. */
    private void liveDispatchFailed() {
        inFlightSeq = 0;
        sink.liftFinger(lastEndX, lastEndY);
        if (pendingEnd) {
            if (pendingCancel) {
                state = IDLE;
                sink.onFinished();
            } else {
                finishWithFallback(endX, endY);
            }
            return;
        }
        state = FALLBACK;
    }

    private void finishWithFallback(float x, float y) {
        state = IDLE;
        boolean longPress = Math.hypot(x - originX, y - originY) < LONG_PRESS_MAX_DIST;
        sink.fallbackSwipe(originX, originY, x, y, longPress);
        sink.onFinished();
    }
}
