package com.buzo.touch;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Servicio en primer plano: servidor HTTP/WebSocket local (puerto 8765),
 * posición del cursor y ejecución de comandos del panel del iPhone.
 *
 * Modelo v2 (): arranca al abrir la app y solo vive mientras
 * la app/servicio está en marcha. Al parar, cerrar la tarea o forzar cierre
 * se apaga todo y NADA lo relanza solo (sin boot, sin accesibilidad, sin
 * START_STICKY). Solo vuelve al abrir BuzoTouch otra vez.
 */
public class TouchService extends Service implements WsServer.Handler {
    public static final int PORT = 8765;
    public static final String ACTION_START = "com.buzo.touch.START";
    public static final String ACTION_STOP = "com.buzo.touch.STOP";
    private static final String CHANNEL = "buzo_touch";
    private static final int NOTIF_ID = 42;

    public static volatile TouchService instance;
    public static volatile boolean serverRunning = false;
    public static volatile String currentIp = null;

    private WsServer server;
    private CursorOverlay cursor;
    private WifiManager.WifiLock wifiLock;
    private final Handler main = new Handler(Looper.getMainLooper());

    // Posición OBJETIVO del cursor (float): los clics usan esta exacta;
    // el dibujo la sigue suavizado en CursorOverlay (v3).
    private float posX = -1, posY = -1;
    private Point cachedScreen = null;
    private float pendingScroll = 0;
    private boolean scrollScheduled = false;

    // Arrastre en vivo (v4): máquina de estados pura + sink Android.
    // Todo se toca en el hilo principal (comandos, callbacks de gesto y
    // desconexiones se publican ahí).
    private final DragStateMachine drag = new DragStateMachine(new DragSink());
    private Runnable pendingAfterDrag = null;
    private boolean pendingDragStart = false;
    private int watchdogSeq = 0;
    private final Runnable dragWatchdog = () -> {
        int seq = watchdogSeq;
        if (seq != 0) drag.segmentTimedOut(seq, android.os.SystemClock.uptimeMillis());
    };

    public static int authedClients() {
        TouchService s = instance;
        return (s != null && s.server != null) ? s.server.authedClientCount() : 0;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        cursor = new CursorOverlay(this);
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopEverything();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        startForegroundCompat();
        startServer();
        ensurePos();
        cursor.show(posX, posY);
        // NOT_STICKY: si el sistema o el usuario matan el servicio, no resucita solo.
        return START_NOT_STICKY;
    }

    private void startForegroundCompat() {
        Notification notif = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, notif);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, Brand.NAME, NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(L.t(Brand.NAME + " en marcha: panel local del touchpad",
                    Brand.NAME + " running: local touchpad panel"));
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, TouchService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String ip = currentIp != null ? currentIp : NetUtil.localIp();
        String text = ip != null
                ? "Panel: http://" + ip + ":" + PORT
                : L.t("Esperando Wi-Fi… abre " + Brand.NAME, "Waiting for Wi-Fi… open " + Brand.NAME);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return b.setContentTitle(L.t(Brand.NAME + " en marcha", Brand.NAME + " running"))
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, L.t("Parar", "Stop"), stopPi).build())
                .build();
    }

    private void refreshNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification());
    }

    private synchronized void startServer() {
        if (server != null && server.isRunning()) return;
        try {
            String html = readAsset("panel.html");
            server = new WsServer(PORT, html,
                    () -> PinStore.getOrCreate(this), this, null);
            server.start();
            serverRunning = true;
            currentIp = NetUtil.localIp();
            acquireWifiLock();
            refreshNotification();
        } catch (Exception e) {
            serverRunning = false;
        }
    }

    private String readAsset(String name) throws Exception {
        try (InputStream is = getAssets().open(name);
             BufferedReader r = new BufferedReader(
                     new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) != -1) sb.append(buf, 0, n);
            return sb.toString();
        }
    }

    private void acquireWifiLock() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return;
            int mode = Build.VERSION.SDK_INT >= 29
                    ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    : WifiManager.WIFI_MODE_FULL;
            wifiLock = wm.createWifiLock(mode, Brand.NAME);
            wifiLock.setReferenceCounted(false);
            wifiLock.acquire();
        } catch (Exception ignored) { }
    }

    private void stopEverything() {
        serverRunning = false;
        // Levantar el dedo del arrastre antes de apagar (el segmento final
        // lo despacha accesibilidad, que sigue viva aunque este servicio pare).
        pendingAfterDrag = null;
        pendingDragStart = false;
        if (drag.isActive()) drag.cancel(android.os.SystemClock.uptimeMillis());
        if (server != null) { server.stop(); server = null; }
        if (cursor != null) { cursor.setDragging(false); cursor.hide(); }
        if (wifiLock != null) {
            try { if (wifiLock.isHeld()) wifiLock.release(); } catch (Exception ignored) { }
            wifiLock = null;
        }
    }

    /** Si el usuario cierra BuzoTouch desde recientes, se apaga todo. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopEverything();
        stopForeground(true);
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    /** Invalida las sesiones del panel (PIN regenerado). */
    public static void kickPanels() {
        TouchService s = instance;
        if (s != null && s.server != null) s.server.kickAll();
    }

    @Override
    public void onDestroy() {
        stopEverything();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        main.post(() -> {
            cancelDragThen(null); // rotar a mitad de arrastre: levantar el dedo
            cachedScreen = null; // rotación: recalcular tamaño y saltar sin interpolar
            clampPos();
            if (cursor != null && serverRunning) cursor.snapTo(posX, posY);
        });
    }

    // ---------- Posición / pantalla ----------
    private Point screenSize() {
        // Cacheado: consultar las métricas en cada "move" (hasta ~120/s) era
        // trabajo inútil en el camino caliente. Se invalida al rotar.
        if (cachedScreen != null) return cachedScreen;
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            Rect b = wm.getMaximumWindowMetrics().getBounds();
            cachedScreen = new Point(b.width(), b.height());
        } else {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            cachedScreen = new Point(dm.widthPixels, dm.heightPixels);
        }
        return cachedScreen;
    }

    private void ensurePos() {
        if (posX < 0 || posY < 0) {
            Point s = screenSize();
            posX = s.x / 2f;
            posY = s.y / 2f;
        }
        clampPos();
    }

    private void clampPos() {
        Point s = screenSize();
        posX = Math.max(0, Math.min(posX, s.x - 1));
        posY = Math.max(0, Math.min(posY, s.y - 1));
    }

    // ---------- Arrastre en vivo (v4) ----------
    private final class DragSink implements DragStateMachine.Sink {
        @Override
        public boolean dispatchSegment(int seq, float fromX, float fromY,
                                       float toX, float toY, long durationMs,
                                       boolean willContinue, boolean initial) {
            BuzoAccessibilityService a = acc();
            if (a == null) return false;
            boolean ok = a.dispatchDragSegment(fromX, fromY, toX, toY,
                    durationMs, willContinue, initial,
                    new AccessibilityService.GestureResultCallback() {
                        @Override
                        public void onCompleted(android.accessibilityservice.GestureDescription g) {
                            drag.onSegmentCompleted(seq,
                                    android.os.SystemClock.uptimeMillis());
                        }
                        @Override
                        public void onCancelled(android.accessibilityservice.GestureDescription g) {
                            drag.onSegmentCancelled(seq,
                                    android.os.SystemClock.uptimeMillis());
                        }
                    });
            if (ok) {
                // Watchdog: si el callback nunca llega, no dejar el dedo
                // pegado ni la máquina colgada.
                watchdogSeq = seq;
                main.removeCallbacks(dragWatchdog);
                main.postDelayed(dragWatchdog, durationMs + 1500);
            }
            return ok;
        }

        @Override
        public void liftFinger(float x, float y) {
            BuzoAccessibilityService a = acc();
            if (a != null) a.liftDragFinger(x, y);
        }

        @Override
        public void fallbackSwipe(float fromX, float fromY, float toX, float toY,
                                  boolean longPress) {
            BuzoAccessibilityService a = acc();
            if (a == null) return;
            if (longPress) {
                a.longPress(fromX, fromY);
            } else {
                double dist = Math.hypot(toX - fromX, toY - fromY);
                long dur = (long) Math.max(380, Math.min(1100, 380 + dist * 0.55));
                a.swipe(fromX, fromY, toX, toY, dur);
            }
        }

        @Override
        public void onFinished() {
            watchdogSeq = 0;
            main.removeCallbacks(dragWatchdog);
            BuzoAccessibilityService a = acc();
            if (a != null) a.clearDragStroke();
            if (cursor != null) {
                cursor.setDragging(false);
                if (serverRunning) cursor.flash();
            }
            Runnable after = pendingAfterDrag;
            pendingAfterDrag = null;
            boolean restart = pendingDragStart;
            pendingDragStart = false;
            if (after != null && serverRunning) after.run();
            if (restart && serverRunning) startDrag();
        }
    }

    private void startDrag() {
        ensurePos();
        if (drag.isActive()) {
            // Nuevo drag_start con uno en curso: cerrar el anterior y
            // arrancar este cuando el dedo se haya levantado.
            pendingDragStart = true;
            drag.cancel(android.os.SystemClock.uptimeMillis());
            return;
        }
        if (cursor != null) cursor.setDragging(true);
        drag.start(posX, posY, android.os.SystemClock.uptimeMillis(), acc() != null);
    }

    /** Cancela el arrastre (levanta el dedo) y ejecuta {@code after} al terminar. */
    private void cancelDragThen(Runnable after) {
        if (!drag.isActive()) {
            if (after != null) after.run();
            return;
        }
        if (after != null) {
            Runnable prev = pendingAfterDrag;
            pendingAfterDrag = prev == null ? after : () -> { prev.run(); after.run(); };
        }
        drag.cancel(android.os.SystemClock.uptimeMillis());
    }

    @Override
    public void onClientDisconnected() {
        // Panel cerrado/perdido a mitad de arrastre: levantar el dedo.
        main.post(() -> cancelDragThen(null));
    }

    // ---------- Comandos ----------
    private BuzoAccessibilityService acc() { return BuzoAccessibilityService.instance; }

    private String needAccessibility(boolean es) {
        return JsonMini.result(false, L.t(es,
                "Falta el permiso de Accesibilidad en la tablet. Ábrelo en " + Brand.NAME + " y actívalo.",
                "Accessibility permission is missing on the tablet. Open " + Brand.NAME + " and turn it on."));
    }

    @Override
    public String onCommand(String json, String type) {
        boolean es = L.esLang(JsonMini.getString(json, "lang"));
        switch (type) {
            case "move": {
                double dx = JsonMini.getDouble(json, "dx", 0);
                double dy = JsonMini.getDouble(json, "dy", 0);
                main.post(() -> {
                    ensurePos();
                    posX += (float) dx;
                    posY += (float) dy;
                    clampPos();
                    if (cursor != null) cursor.move(posX, posY);
                    // En vivo: el dedo virtual sigue a la posición objetivo.
                    if (drag.isActive()) drag.moveTo(posX, posY);
                });
                return null;
            }
            case "scroll": {
                double dy = JsonMini.getDouble(json, "dy", 0);
                // Segundo dedo / scroll a mitad de arrastre: levantar primero.
                main.post(() -> cancelDragThen(() -> queueScroll((float) dy)));
                return null;
            }
            case "click":
            case "double_click":
            case "long_click": {
                if (acc() == null) return needAccessibility(es);
                main.post(() -> cancelDragThen(() -> {
                    ensurePos();
                    BuzoAccessibilityService a = acc();
                    if (a == null) return;
                    if ("click".equals(type)) a.tap(posX, posY);
                    else if ("double_click".equals(type)) a.doubleTap(posX, posY);
                    else a.longPress(posX, posY);
                    if (cursor != null) cursor.flash();
                }));
                return null;
            }
            case "drag_start": {
                main.post(this::startDrag);
                return null;
            }
            case "drag_end": {
                boolean noAcc = acc() == null;
                main.post(() -> {
                    ensurePos();
                    drag.end(posX, posY, android.os.SystemClock.uptimeMillis());
                });
                return noAcc ? needAccessibility(es) : null;
            }
            case "back":
            case "home":
            case "recents":
            case "notifications": {
                if (acc() == null) return needAccessibility(es);
                int action = "back".equals(type) ? AccessibilityService.GLOBAL_ACTION_BACK
                        : "home".equals(type) ? AccessibilityService.GLOBAL_ACTION_HOME
                        : "recents".equals(type) ? AccessibilityService.GLOBAL_ACTION_RECENTS
                        : AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS;
                main.post(() -> cancelDragThen(
                        () -> { if (acc() != null) acc().global(action); }));
                return null;
            }
            case "text": {
                if (acc() == null) return needAccessibility(es);
                String text = JsonMini.getString(json, "text");
                if (text == null || text.isEmpty()) return JsonMini.result(false, L.t(es, "Texto vacío", "Empty text"));
                // La accesibilidad debe ejecutarse en el hilo principal; esperamos el resultado.
                return runOnMainForResult(es, () -> acc().insertText(text));
            }
            case "key_backspace": {
                if (acc() == null) return needAccessibility(es);
                return runOnMainForResult(es, () -> acc().backspace());
            }
            case "key_enter": {
                if (acc() == null) return needAccessibility(es);
                return runOnMainForResult(es, () -> acc().enter());
            }
            case "key_space": {
                if (acc() == null) return needAccessibility(es);
                return runOnMainForResult(es, () -> acc().insertText(" "));
            }
            case "key_paste": {
                if (acc() == null) return needAccessibility(es);
                return runOnMainForResult(es, () -> {
                    ClipboardManager cm = (ClipboardManager)
                            getSystemService(Context.CLIPBOARD_SERVICE);
                    ClipData clip = cm != null ? cm.getPrimaryClip() : null;
                    if (clip == null || clip.getItemCount() == 0) {
                        return new BuzoAccessibilityService.Res(false,
                                "El portapapeles de la tablet está vacío o Android no deja leerlo desde aquí. Copia el texto en la tablet y prueba otra vez.",
                                "The tablet clipboard is empty or Android will not let us read it from here. Copy the text on the tablet and try again.");
                    }
                    CharSequence t = clip.getItemAt(0).coerceToText(this);
                    if (t == null || t.length() == 0) {
                        return new BuzoAccessibilityService.Res(false,
                                "El portapapeles de la tablet no tiene texto.",
                                "The tablet clipboard has no text.");
                    }
                    return acc().insertText(t.toString());
                });
            }
            case "media_play":
                mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                return null;
            case "media_next":
                mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
                return null;
            case "media_prev":
                mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                return null;
            case "vol_up":
                volume(AudioManager.ADJUST_RAISE);
                return null;
            case "vol_down":
                volume(AudioManager.ADJUST_LOWER);
                return null;
            case "mute":
                volume(AudioManager.ADJUST_TOGGLE_MUTE);
                return null;
            default:
                return JsonMini.result(false, L.t(es, "Comando desconocido: ", "Unknown command: ") + type);
        }
    }

    private interface ResSupplier { BuzoAccessibilityService.Res get(); }

    /** Ejecuta en el hilo principal y espera (máx. 2,5 s) para poder responder al panel. */
    private String runOnMainForResult(boolean es, ResSupplier supplier) {
        final BuzoAccessibilityService.Res[] box = new BuzoAccessibilityService.Res[1];
        final Object lock = new Object();
        main.post(() -> {
            Runnable run = () -> {
                BuzoAccessibilityService.Res r;
                try {
                    r = supplier.get();
                } catch (Exception e) {
                    r = new BuzoAccessibilityService.Res(false, "Error en la tablet: " + e.getMessage(),
                            "Tablet error: " + e.getMessage());
                }
                synchronized (lock) { box[0] = r; lock.notifyAll(); }
            };
            // Escribir a mitad de arrastre: levantar el dedo primero.
            cancelDragThen(run);
        });
        synchronized (lock) {
            long deadline = System.currentTimeMillis() + 2500;
            while (box[0] == null) {
                long wait = deadline - System.currentTimeMillis();
                if (wait <= 0) break;
                try { lock.wait(wait); } catch (InterruptedException e) { break; }
            }
        }
        if (box[0] == null) return JsonMini.result(false, L.t(es,
                "La tablet no respondió. Prueba otra vez.",
                "The tablet did not respond. Try again."));
        // No mostrar toast en el panel si el mensaje va vacío (borrar/intro/espacio ok)
        if (box[0].ok && (box[0].msg == null || box[0].msg.isEmpty())) return null;
        return JsonMini.result(box[0].ok, box[0].msgFor(es));
    }

    private void queueScroll(float dy) {
        pendingScroll += dy;
        if (scrollScheduled) return;
        scrollScheduled = true;
        main.postDelayed(() -> {
            scrollScheduled = false;
            float total = pendingScroll;
            pendingScroll = 0;
            BuzoAccessibilityService a = acc();
            if (a == null || Math.abs(total) < 4) return;
            ensurePos();
            Point s = screenSize();
            float dist = Math.max(-650, Math.min(650, total));
            float startY = posY;
            float endY = posY + dist;
            if (endY < 40) { startY += (40 - endY); endY = 40; }
            if (endY > s.y - 40) { startY -= (endY - (s.y - 40)); endY = s.y - 40; }
            startY = Math.max(40, Math.min(startY, s.y - 40));
            a.swipe(posX, startY, posX, endY, 150);
        }, 70);
    }

    private void mediaKey(int keyCode) {
        main.post(() -> {
            cancelDragThen(null);
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            long now = android.os.SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
        });
    }

    private void volume(int direction) {
        main.post(() -> {
            cancelDragThen(null);
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction,
                        AudioManager.FLAG_SHOW_UI);
            }
        });
    }
}
