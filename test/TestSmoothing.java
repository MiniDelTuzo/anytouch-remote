import com.buzo.touch.CursorSmoothing;

/** Tests JVM del suavizado del cursor (misma clase que el APK). */
public class TestSmoothing {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        double tau = CursorSmoothing.TAU_MS;

        // alpha: rango, monotonía, dt=0
        check("alpha dt=0 es 0", CursorSmoothing.alpha(0, tau) == 0);
        check("alpha en [0,1)", CursorSmoothing.alpha(16.7, tau) > 0
                && CursorSmoothing.alpha(16.7, tau) < 1);
        check("alpha crece con dt", CursorSmoothing.alpha(33, tau)
                > CursorSmoothing.alpha(16.7, tau));
        check("alpha(tau) ~ 63%", Math.abs(CursorSmoothing.alpha(tau, tau) - 0.632) < 0.01);

        // Convergencia a 60 Hz: llega y hace snap exacto en tiempo razonable
        float[] pos = {0f, 0f};
        float[] target = {300f, 400f};
        boolean arrived = false;
        int frames = 0;
        double prevDist = Math.hypot(300, 400);
        boolean monotonic = true, noOvershoot = true;
        while (!arrived && frames < 120) {
            arrived = CursorSmoothing.step(pos, target, 16.7, tau);
            frames++;
            double d = Math.hypot(target[0] - pos[0], target[1] - pos[1]);
            if (d > prevDist + 0.001) monotonic = false;
            if (pos[0] > target[0] + 0.001 || pos[1] > target[1] + 0.001) noOvershoot = false;
            prevDist = d;
        }
        check("converge a 60Hz", arrived);
        check("snap exacto al llegar", pos[0] == 300f && pos[1] == 400f);
        check("distancia monótona decreciente", monotonic);
        check("sin overshoot", noOvershoot);
        // 500px con tau=26ms: ~95% en 78ms, snap (<0.5px) hacia ~180ms = ~11 frames
        check("llega en <=20 frames a 60Hz (fue " + frames + ")", frames <= 20);
        check("no llega de golpe en 1 frame", frames > 3);

        // dt variable (120 Hz y frames irregulares): mismo tiempo total, mismo resultado aprox
        float[] a = {0f, 0f}, b = {0f, 0f};
        float[] t2 = {100f, 0f};
        for (int i = 0; i < 6; i++) CursorSmoothing.step(a, t2, 16.7, tau);   // ~100ms
        for (int i = 0; i < 12; i++) CursorSmoothing.step(b, t2, 8.33, tau);  // ~100ms
        check("independiente del refresco (60 vs 120Hz)",
                Math.abs(a[0] - b[0]) < 1.5f);
        check("a los ~100ms va por ~98% del camino", a[0] > 95f && a[0] < 100f);

        // Objetivo móvil: persigue sin quedarse atrás de forma absurda
        float[] p = {0f, 0f};
        float[] tg = {0f, 0f};
        for (int i = 0; i < 60; i++) { // objetivo a 600 px/s durante 1s a 60Hz
            tg[0] += 10f;
            CursorSmoothing.step(p, tg, 16.7, tau);
        }
        double lag = tg[0] - p[0];
        check("persiguiendo a 600px/s el retraso es <40px (fue " + Math.round(lag) + ")",
                lag > 0 && lag < 40);

        // Snap inmediato si ya está cerca; dt enorme no rompe
        float[] p2 = {10f, 10f};
        check("snap si distancia <0.5px",
                CursorSmoothing.step(p2, new float[]{10.3f, 10.2f}, 16.7, tau)
                        && p2[0] == 10.3f);
        float[] p3 = {0f, 0f};
        CursorSmoothing.step(p3, new float[]{100f, 0f}, 5000, tau);
        check("dt enorme no pasa del objetivo", p3[0] <= 100f && p3[0] > 99f);

        System.out.println("Smoothing: " + pass + " PASS, " + fail + " FAIL");
        if (fail > 0) System.exit(1);
    }
}
