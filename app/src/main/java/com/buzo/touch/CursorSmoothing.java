package com.buzo.touch;

/**
 * Suavizado exponencial del cursor dibujado hacia su posición objetivo.
 * Sin imports de Android: la misma clase se prueba en la JVM (test/).
 *
 * La posición OBJETIVO (donde hacen clic los gestos) se actualiza al instante
 * con cada comando "move"; solo la posición DIBUJADA se interpola, a ritmo de
 * pantalla (Choreographer en CursorOverlay), para que el movimiento se vea
 * fluido aunque los comandos lleguen a ráfagas por la Wi-Fi.
 */
public final class CursorSmoothing {
    /**
     * Constante de tiempo del suavizado. Con tau=26 ms el cursor dibujado
     * recorre ~63% de la distancia en 26 ms y ~95% en 78 ms: fluido sin
     * sensación de «flotar» ni retraso apreciable al parar.
     */
    public static final double TAU_MS = 26.0;

    /** Por debajo de esta distancia (px) se salta al objetivo y se para el bucle. */
    public static final float SNAP_PX = 0.5f;

    private CursorSmoothing() { }

    /** Fracción de la distancia a recorrer en dtMs. Siempre en [0,1): sin overshoot. */
    public static double alpha(double dtMs, double tauMs) {
        if (dtMs <= 0 || tauMs <= 0) return 0.0;
        double a = 1.0 - Math.exp(-dtMs / tauMs);
        if (a < 0.0) return 0.0;
        if (a > 1.0) return 1.0;
        return a;
    }

    /**
     * Avanza {@code pos} (x,y) hacia {@code target} (x,y) según el tiempo real
     * transcurrido. Modifica pos in situ. Devuelve true si ya llegó (snap
     * aplicado, pos == target) y el bucle de dibujo puede pararse.
     */
    public static boolean step(float[] pos, float[] target, double dtMs, double tauMs) {
        float dx = target[0] - pos[0];
        float dy = target[1] - pos[1];
        double dist = Math.hypot(dx, dy);
        if (dist < SNAP_PX) {
            pos[0] = target[0];
            pos[1] = target[1];
            return true;
        }
        double a = alpha(dtMs, tauMs);
        pos[0] += (float) (dx * a);
        pos[1] += (float) (dy * a);
        // Tras el paso puede quedar a menos de SNAP: cerrar exacto.
        if (Math.hypot(target[0] - pos[0], target[1] - pos[1]) < SNAP_PX) {
            pos[0] = target[0];
            pos[1] = target[1];
            return true;
        }
        return false;
    }
}
