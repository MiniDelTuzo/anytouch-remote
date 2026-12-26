import com.buzo.touch.DragStateMachine;

import java.util.ArrayList;
import java.util.List;

/** Tests JVM de la máquina de estados del arrastre en vivo (v4). */
public class TestDrag {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    static final class Seg {
        int seq; float x1, y1, x2, y2; long dur; boolean cont, initial;
        public String toString() {
            return "#" + seq + " (" + x1 + "," + y1 + ")->(" + x2 + "," + y2
                    + ") " + dur + "ms cont=" + cont + " init=" + initial;
        }
    }

    static final class FakeSink implements DragStateMachine.Sink {
        final List<Seg> segs = new ArrayList<>();
        final List<String> events = new ArrayList<>();
        boolean failNext = false;       // rechazar el próximo segmento
        boolean failInitial = false;    // rechazar solo el inicial
        int finished = 0, lifts = 0, fallbacks = 0;
        float fbX1, fbY1, fbX2, fbY2; boolean fbLong;

        public boolean dispatchSegment(int seq, float x1, float y1, float x2, float y2,
                                       long dur, boolean cont, boolean initial) {
            if (failNext || (initial && failInitial)) {
                failNext = false;
                events.add("reject#" + seq);
                return false;
            }
            Seg s = new Seg();
            s.seq = seq; s.x1 = x1; s.y1 = y1; s.x2 = x2; s.y2 = y2;
            s.dur = dur; s.cont = cont; s.initial = initial;
            segs.add(s);
            events.add("seg" + s);
            return true;
        }
        public void liftFinger(float x, float y) { lifts++; events.add("lift"); }
        public void fallbackSwipe(float x1, float y1, float x2, float y2, boolean lp) {
            fallbacks++; fbX1 = x1; fbY1 = y1; fbX2 = x2; fbY2 = y2; fbLong = lp;
            events.add("fallback");
        }
        public void onFinished() { finished++; events.add("finished"); }
        Seg last() { return segs.get(segs.size() - 1); }
    }

    public static void main(String[] args) {
        // 1) Flujo completo: agarre -> moves coalescidos -> idle -> final
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            check("start aceptado", m.start(100, 100, 0, true));
            check("segmento inicial de agarre 450ms willContinue",
                    sink.segs.size() == 1 && sink.last().initial && sink.last().cont
                            && sink.last().dur == 450
                            && sink.last().x1 == 100 && sink.last().x2 == 100);
            // Varios moves durante el agarre: se coalescen al último punto
            m.moveTo(130, 110); m.moveTo(180, 140); m.moveTo(220, 160);
            check("moves durante un segmento no despachan nada",
                    sink.segs.size() == 1);
            m.onSegmentCompleted(sink.last().seq, 450);
            check("al completar, un solo segmento al punto más reciente",
                    sink.segs.size() == 2 && sink.last().x1 == 100 && sink.last().y1 == 100
                            && sink.last().x2 == 220 && sink.last().y2 == 160
                            && sink.last().cont && !sink.last().initial);
            m.onSegmentCompleted(sink.last().seq, 500);
            check("sin movimiento nuevo: segmento de espera con dedo puesto",
                    sink.segs.size() == 3 && sink.last().x1 == 220 && sink.last().x2 == 220
                            && sink.last().cont && sink.last().dur == 80);
            m.moveTo(300, 200);
            m.end(320, 210, 560); // soltar con la espera en vuelo
            check("end con segmento en vuelo no despacha aún", sink.segs.size() == 3);
            m.onSegmentCompleted(sink.last().seq, 580);
            check("segmento final al punto exacto, willContinue=false",
                    sink.segs.size() == 4 && sink.last().x2 == 320 && sink.last().y2 == 210
                            && !sink.last().cont);
            m.onSegmentCompleted(sink.last().seq, 650);
            check("termina una sola vez, sin fallback ni lift",
                    sink.finished == 1 && sink.fallbacks == 0 && sink.lifts == 0
                            && !m.isActive());
            int n = sink.segs.size();
            m.moveTo(0, 0); m.end(0, 0, 700); m.cancel(700);
            check("sin segmentos tras el final", sink.segs.size() == n && sink.finished == 1);
            check("puede empezar otro arrastre después", m.start(50, 50, 800, true));
            m.cancel(810);
            m.onSegmentCompleted(sink.last().seq, 1250);
            m.onSegmentCompleted(sink.last().seq, 1300);
            check("segundo arrastre cancelado termina limpio", sink.finished == 2);
        }

        // 2) Soltar durante el agarre, lejos: final con calma al punto exacto
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            m.moveTo(500, 100);
            m.end(500, 100, 200);
            m.onSegmentCompleted(sink.last().seq, 450);
            check("soltar en el agarre: final largo al punto exacto",
                    sink.last().x2 == 500 && !sink.last().cont && sink.last().dur >= 180);
            m.onSegmentCompleted(sink.last().seq, 900);
            check("...y termina sin fallback", sink.finished == 1 && sink.fallbacks == 0);
        }

        // 3) Mantener sin mover = clic largo (total >= 650ms con dedo puesto)
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(200, 200, 1000, true);
            m.end(205, 202, 1100); // suelta a los 100ms de posar el dedo
            m.onSegmentCompleted(sink.last().seq, 1450);
            check("sin mover: final completa hasta clic largo",
                    !sink.last().cont && sink.last().dur >= 200);
            m.onSegmentCompleted(sink.last().seq, 1650);
            check("clic largo en vivo sin fallback", sink.finished == 1 && sink.fallbacks == 0);
        }

        // 4) Inicial rechazado / sin accesibilidad: fallback v3 al soltar
        {
            FakeSink sink = new FakeSink();
            sink.failInitial = true;
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            check("inicial rechazado -> fallback, sin lift (dedo nunca se posó)",
                    m.isFallback() && sink.lifts == 0);
            m.moveTo(300, 100);
            m.end(340, 120, 500);
            check("fallback swipe origen->final al soltar",
                    sink.fallbacks == 1 && sink.fbX1 == 100 && sink.fbX2 == 340
                            && sink.fbY2 == 120 && !sink.fbLong && sink.finished == 1);
        }
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, false); // sin accesibilidad
            m.end(105, 100, 600);
            check("sin accesibilidad: fallback clic largo si no se movió",
                    sink.fallbacks == 1 && sink.fbLong && sink.segs.isEmpty());
        }

        // 5) Segmento de movimiento rechazado: lift + fallback al soltar
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            m.moveTo(200, 100);
            sink.failNext = true;
            m.onSegmentCompleted(sink.last().seq, 450); // el move se rechaza
            check("move rechazado: lift inmediato y fallback",
                    sink.lifts == 1 && m.isFallback() && sink.finished == 0);
            m.moveTo(400, 100);
            m.end(420, 100, 900);
            check("...y swipe v3 al soltar, dedo no pegado",
                    sink.fallbacks == 1 && sink.fbX2 == 420 && sink.finished == 1);
        }

        // 6) Segmento cancelado por el sistema: fallback sin lift
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            m.moveTo(200, 100);
            m.onSegmentCompleted(sink.last().seq, 450);
            m.onSegmentCancelled(sink.last().seq, 470);
            check("cancelado por sistema -> fallback, sin lift (ya está levantado)",
                    m.isFallback() && sink.lifts == 0);
            m.end(260, 100, 600);
            check("...y fallback al soltar", sink.fallbacks == 1 && sink.finished == 1);
        }

        // 7) Cancelación (desconexión/segundo dedo/clic/parar): solo levantar
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            m.moveTo(200, 100);
            m.onSegmentCompleted(sink.last().seq, 450);
            m.cancel(470);
            m.onSegmentCompleted(sink.last().seq, 500);
            check("cancelar: segmento final de levantamiento, sin fallback",
                    !sink.last().cont && sink.last().x2 == 200 && sink.fallbacks == 0);
            m.onSegmentCompleted(sink.last().seq, 540);
            check("cancelar termina limpio", sink.finished == 1 && !m.isActive());
        }
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, false);
            m.moveTo(300, 100);
            m.cancel(300);
            check("cancelar en fallback: fin sin swipe",
                    sink.finished == 1 && sink.fallbacks == 0 && !m.isActive());
        }

        // 8) Final rechazado: lift + fallback inmediato (ya soltó)
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            m.moveTo(200, 100);
            m.onSegmentCompleted(sink.last().seq, 450);
            m.end(240, 100, 500);
            sink.failNext = true;
            m.onSegmentCompleted(sink.last().seq, 530); // el final se rechaza
            check("final rechazado: lift + fallback inmediato + fin",
                    sink.lifts == 1 && sink.fallbacks == 1 && sink.fbX2 == 240
                            && sink.finished == 1 && !m.isActive());
        }

        // 9) Timeout: callback que nunca llega
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            m.moveTo(200, 100);
            m.onSegmentCompleted(sink.last().seq, 450);
            m.segmentTimedOut(sink.last().seq, 2500);
            check("timeout en vivo: lift y fallback, no colgado",
                    sink.lifts == 1 && m.isFallback());
            m.end(220, 100, 2600);
            check("timeout: fallback al soltar", sink.fallbacks == 1 && sink.finished == 1);
        }
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(100, 100, 0, true);
            m.moveTo(200, 100);
            m.onSegmentCompleted(sink.last().seq, 450);
            m.end(200, 100, 500);
            m.onSegmentCompleted(sink.last().seq, 530); // despacha el final
            m.segmentTimedOut(sink.last().seq, 2600);
            check("timeout en el final: lift y fin, sin fallback",
                    sink.lifts == 1 && sink.fallbacks == 0 && sink.finished == 1);
        }

        // 10) Segmento acotado y callbacks viejos ignorados
        {
            FakeSink sink = new FakeSink();
            DragStateMachine m = new DragStateMachine(sink);
            m.start(0, 0, 0, true);
            int initialSeq = sink.last().seq;
            m.moveTo(2000, 0);
            m.onSegmentCompleted(initialSeq, 450);
            double segDist = Math.hypot(sink.last().x2 - sink.last().x1,
                    sink.last().y2 - sink.last().y1);
            check("segmento de movimiento acotado a 260px", segDist <= 260.01);
            int n = sink.segs.size();
            m.onSegmentCompleted(initialSeq, 500); // callback viejo
            m.onSegmentCancelled(initialSeq, 500);
            check("callbacks viejos ignorados", sink.segs.size() == n && m.isLive());
            check("start con arrastre en curso rechazado", !m.start(0, 0, 600, true));
            m.cancel(600);
            m.onSegmentCompleted(sink.last().seq, 700);
            m.onSegmentCompleted(sink.last().seq, 750);
            check("cierre tras acotar", sink.finished == 1);
        }

        System.out.println("Drag: " + pass + " PASS, " + fail + " FAIL");
        System.exit(fail == 0 ? 0 : 1);
    }
}
