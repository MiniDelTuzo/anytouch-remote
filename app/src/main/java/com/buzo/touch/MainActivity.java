package com.buzo.touch;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;

/**
 * Pantalla principal: dispositivo detectado, asistente de primera vez por
 * marca, estado, URL + QR y PIN. ES/EN según el idioma del sistema.
 * v2: al abrir la app el servidor arranca solo (sin botón «Iniciar»).
 * Solo vive mientras la app/servicio está en marcha; al parar o forzar
 * cierre se apaga todo y nada lo relanza hasta abrir la app otra vez.
 */
public class MainActivity extends Activity {
    private static final int BG = Color.rgb(11, 18, 32);
    private static final int CARD = Color.rgb(15, 27, 48);
    private static final int BORDER = Color.rgb(30, 58, 95);
    private static final int TEXT = Color.rgb(232, 238, 247);
    private static final int MUTED = Color.rgb(148, 163, 184);
    private static final int ACCENT = Color.rgb(2, 132, 199);
    private static final int GREEN = Color.rgb(52, 211, 153);
    private static final int AMBER = Color.rgb(251, 191, 36);

    private TextView statusView, urlView, pinView, hintView;
    private LinearLayout wizardBox;
    private String lastWizardKey = "";
    private final DeviceProfile device = DeviceProfile.detect(
            Build.MANUFACTURER, Build.BRAND, Build.MODEL,
            Build.VERSION.RELEASE, Build.VERSION.SDK_INT);
    /** True solo si el usuario pulsó «Parar» en esta visita: no rearrancar al volver de Ajustes. */
    private boolean stoppedByUserThisVisit = false;
    private ImageView qrView;
    private Button toggleBtn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String lastQrKey = "";

    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Al abrir (o reabrir) BuzoTouch, todo arranca solo: QR listo sin tocar nada.
        if (!stoppedByUserThisVisit && !TouchService.serverRunning) {
            startServer();
        }
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresher);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable cardBg(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), BORDER);
        return g;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(15);
        b.setTextColor(primary ? Color.WHITE : TEXT);
        b.setAllCaps(false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? ACCENT : Color.rgb(18, 35, 60));
        g.setCornerRadius(dp(14));
        if (!primary) g.setStroke(dp(1), BORDER);
        b.setBackground(g);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text(Brand.NAME, 30, TEXT, true);
        root.addView(title);
        TextView sub = text(L.t(
                "Usa tu iPhone como touchpad, teclado y mando multimedia de esta tablet. "
                + "Al abrir esta app se enciende solo; al pararla o forzar su cierre, se apaga todo.",
                "Use your iPhone as a touchpad, keyboard and media remote for this tablet. "
                + "Opening this app turns it on; stopping it or force-closing turns everything off."),
                15, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(8));
        root.addView(sub);

        // Dispositivo detectado: la guía usa los menús exactos de esta marca
        TextView deviceView = text("📱 " + device.detectedLine(L.es()), 14, TEXT, true);
        deviceView.setPadding(dp(14), dp(10), dp(14), dp(10));
        deviceView.setBackground(cardBg(CARD, 14));
        root.addView(deviceView);

        // Asistente de primera vez (solo si falta algún permiso; si no, ni se ve)
        wizardBox = new LinearLayout(this);
        wizardBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(wizardBox);

        // Tarjeta estado + QR + URL + PIN
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBg(CARD, 20));
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(14);
        card.setLayoutParams(cardLp);
        root.addView(card);

        statusView = text(L.t("● Parado", "● Stopped"), 16, AMBER, true);
        statusView.setGravity(Gravity.CENTER);
        card.addView(statusView);

        qrView = new ImageView(this);
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(dp(230), dp(230));
        qrLp.topMargin = dp(14);
        qrView.setLayoutParams(qrLp);
        qrView.setBackground(cardBg(Color.WHITE, 16));
        qrView.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.addView(qrView);

        TextView qrLabel = text(L.t("Escanea el QR con la cámara del iPhone",
                "Scan the QR code with your iPhone camera"), 13, MUTED, false);
        qrLabel.setGravity(Gravity.CENTER);
        qrLabel.setPadding(0, dp(8), 0, 0);
        card.addView(qrLabel);

        urlView = text("http://—", 19, TEXT, true);
        urlView.setGravity(Gravity.CENTER);
        urlView.setTextIsSelectable(true);
        urlView.setPadding(0, dp(10), 0, 0);
        card.addView(urlView);

        TextView pinLabel = text(L.t("PIN para el panel (no va en el QR)",
                "Panel PIN (not inside the QR code)"), 13, MUTED, false);
        pinLabel.setGravity(Gravity.CENTER);
        pinLabel.setPadding(0, dp(14), 0, 0);
        card.addView(pinLabel);

        pinView = text("······", 40, TEXT, true);
        pinView.setGravity(Gravity.CENTER);
        pinView.setLetterSpacing(0.35f);
        card.addView(pinView);

        hintView = text("", 13, AMBER, false);
        hintView.setGravity(Gravity.CENTER);
        hintView.setPadding(0, dp(6), 0, 0);
        card.addView(hintView);

        toggleBtn = button(L.t("Parar " + Brand.NAME, "Stop " + Brand.NAME), true);
        toggleBtn.setOnClickListener(v -> toggleServer());
        root.addView(toggleBtn);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button copyBtn = button(L.t("Copiar URL", "Copy URL"), false);
        copyBtn.setOnClickListener(v -> copyUrl());
        Button regenBtn = button(L.t("Nuevo PIN", "New PIN"), false);
        regenBtn.setOnClickListener(v -> {
            PinStore.regenerate(this);
            TouchService.kickPanels(); // sesiones abiertas dejan de valer
            Toast.makeText(this, L.t("PIN nuevo generado. El iPhone tendrá que escribirlo otra vez.",
                    "New PIN generated. The iPhone will need to enter it again."),
                    Toast.LENGTH_LONG).show();
            refresh();
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half.topMargin = dp(8);
        half.rightMargin = dp(4);
        copyBtn.setLayoutParams(half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half2.topMargin = dp(8);
        half2.leftMargin = dp(4);
        regenBtn.setLayoutParams(half2);
        row.addView(copyBtn);
        row.addView(regenBtn);
        root.addView(row);

        // Pasos
        TextView stepsTitle = text(L.t("Cómo se usa", "How to use it"), 17, TEXT, true);
        stepsTitle.setPadding(0, dp(22), 0, dp(6));
        root.addView(stepsTitle);
        TextView steps = text(L.t(
                "Hecha la configuración de arriba una sola vez, ya no hay que iniciar nada:\n\n"
                + "1. Abre " + Brand.NAME + " en la tablet: se enciende solo y el QR de arriba ya funciona.\n\n"
                + "2. Escanea el QR con el iPhone (misma Wi-Fi o punto de acceso del iPhone) y escribe el PIN en Safari.\n\n"
                + "3. Sal a la app que quieras controlar: mientras " + Brand.NAME + " siga en marcha, el ratón, el teclado y la música funcionan.\n\n"
                + "Para apagarlo todo: «Parar " + Brand.NAME + "» aquí, «Parar» en la notificación, cerrar la app de recientes o forzar su cierre. No se vuelve a encender solo: solo al abrir " + Brand.NAME + " otra vez.\n\n"
                + "Todo funciona en tu red local: sin nube, sin cuentas y sin salir a internet.",
                "Once the one-time setup above is done, there is nothing to start:\n\n"
                + "1. Open " + Brand.NAME + " on the tablet: it turns on by itself and the QR code above works.\n\n"
                + "2. Scan the QR code with your iPhone (same Wi-Fi or iPhone hotspot) and enter the PIN in Safari.\n\n"
                + "3. Switch to the app you want to control: while " + Brand.NAME + " is running, mouse, keyboard and media work.\n\n"
                + "To turn everything off: “Stop " + Brand.NAME + "” here, “Stop” in the notification, swipe the app away from recents or force-close it. It never restarts by itself: only when you open " + Brand.NAME + " again.\n\n"
                + "Everything runs on your local network: no cloud, no accounts, no internet."),
                14, MUTED, false);
        steps.setLineSpacing(dp(2), 1.15f);
        root.addView(steps);

        return scroll;
    }

    private String currentUrl() {
        String ip = TouchService.currentIp;
        if (ip == null || !TouchService.serverRunning) {
            String detected = NetUtil.localIp();
            if (detected != null) ip = detected;
        }
        return ip != null ? "http://" + ip + ":" + TouchService.PORT : null;
    }

    private boolean accessibilityOk() {
        return BuzoAccessibilityService.instance != null;
    }

    private boolean overlayOk() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    /**
     * Asistente paso a paso: una tarjeta con el paso que toca ahora, el botón
     * que abre el ajuste correcto y los ya hechos marcados. Al volver de
     * Ajustes, refresh() lo detecta y avanza solo. Sin pasos pendientes, ni
     * se ve: directo al QR (plug and play tras la primera vez).
     */
    private void refreshWizard() {
        boolean es = L.es();
        java.util.List<SetupGuide.Step> pending = SetupGuide.pendingSteps(
                Build.VERSION.SDK_INT, accessibilityOk(), overlayOk());
        String key = pending.toString() + "|" + es + "|" + device.family;
        if (key.equals(lastWizardKey)) return;
        lastWizardKey = key;
        wizardBox.removeAllViews();
        if (pending.isEmpty()) {
            wizardBox.setVisibility(View.GONE);
            return;
        }
        wizardBox.setVisibility(View.VISIBLE);

        TextView title = text(L.t(
                "Primera vez: " + pending.size() + (pending.size() == 1
                        ? " paso y listo" : " pasos, una sola vez"),
                "First time: " + pending.size() + (pending.size() == 1
                        ? " step and you are done" : " one-time steps")),
                19, TEXT, true);
        title.setPadding(0, dp(18), 0, dp(2));
        wizardBox.addView(title);
        TextView intro = text(L.t(
                "Android no deja que una app active estos permisos sola, así que te guío "
                + "con los menús exactos de tu " + device.displayName()
                + ". Haz el paso, vuelve aquí y sigo yo.",
                "Android does not let an app turn these permissions on by itself, so I will "
                + "guide you with the exact menus on your " + device.displayName()
                + ". Do the step, come back here and I will carry on."),
                14, MUTED, false);
        intro.setPadding(0, dp(2), 0, dp(10));
        wizardBox.addView(intro);

        // Pasos ya hechos (solo los que existían en este Android)
        if (Build.VERSION.SDK_INT >= 33 && accessibilityOk()) {
            wizardBox.addView(doneLine(L.t("✓ Ajustes restringidos permitidos",
                    "✓ Restricted settings allowed")));
        }
        if (accessibilityOk()) {
            wizardBox.addView(doneLine(L.t("✓ Accesibilidad activada",
                    "✓ Accessibility on")));
        }
        if (overlayOk() && !pending.isEmpty()) {
            wizardBox.addView(doneLine(L.t("✓ Cursor permitido",
                    "✓ Cursor allowed")));
        }

        SetupGuide.Step step = pending.get(0);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBg(CARD, 18));
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.setLayoutParams(lp);

        TextView stepNo = text(L.t(
                "PASO " + SetupGuide.stepNumber(step, Build.VERSION.SDK_INT)
                        + " DE " + SetupGuide.totalSteps(Build.VERSION.SDK_INT),
                "STEP " + SetupGuide.stepNumber(step, Build.VERSION.SDK_INT)
                        + " OF " + SetupGuide.totalSteps(Build.VERSION.SDK_INT)),
                12, GREEN, true);
        card.addView(stepNo);
        TextView stepTitle = text(SetupGuide.title(step, es), 18, TEXT, true);
        stepTitle.setPadding(0, dp(4), 0, dp(6));
        card.addView(stepTitle);
        TextView why = text(SetupGuide.why(step, es), 14, MUTED, false);
        why.setLineSpacing(dp(2), 1.15f);
        card.addView(why);
        TextView how = text(SetupGuide.instructions(step, device.family, es),
                14, TEXT, false);
        how.setLineSpacing(dp(2), 1.2f);
        how.setPadding(0, dp(10), 0, dp(4));
        card.addView(how);
        Button go = button(SetupGuide.buttonLabel(step, es), true);
        go.setTextSize(17);
        go.setPadding(dp(14), dp(16), dp(14), dp(16));
        go.setOnClickListener(v -> openStepSettings(step));
        card.addView(go);
        TextView back = text(L.t(
                "Cuando lo hagas, vuelve a " + Brand.NAME + ": lo compruebo solo y pasamos al siguiente.",
                "When you are done, come back to " + Brand.NAME + ": I will check it and move to the next step."),
                13, MUTED, false);
        back.setPadding(0, dp(10), 0, 0);
        card.addView(back);
        wizardBox.addView(card);
    }

    private TextView doneLine(String s) {
        TextView t = text(s, 14, GREEN, true);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    /** Abre el ajuste correcto; si el fabricante lo bloquea, cae a Ajustes. */
    private void openStepSettings(SetupGuide.Step step) {
        java.util.List<Intent> tries = new java.util.ArrayList<>();
        Uri pkg = Uri.parse("package:" + getPackageName());
        switch (step) {
            case RESTRICTED:
                tries.add(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
                break;
            case ACCESSIBILITY:
                tries.add(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                break;
            case OVERLAY:
                tries.add(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg));
                tries.add(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
                tries.add(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
                break;
        }
        tries.add(new Intent(Settings.ACTION_SETTINGS));
        for (Intent i : tries) {
            try {
                startActivity(i);
                Toast.makeText(this, SetupGuide.instructions(step, device.family, L.es())
                        .split("\n")[0], Toast.LENGTH_LONG).show();
                return;
            } catch (Exception ignored) { }
        }
    }

    private void refresh() {
        refreshWizard();
        boolean running = TouchService.serverRunning;
        int clients = TouchService.authedClients();
        if (running && clients > 0) {
            statusView.setText(L.t("● iPhone conectado", "● iPhone connected"));
            statusView.setTextColor(GREEN);
        } else if (running) {
            statusView.setText(L.t("● Esperando al iPhone…", "● Waiting for your iPhone…"));
            statusView.setTextColor(GREEN);
        } else {
            statusView.setText(L.t("● Parado", "● Stopped"));
            statusView.setTextColor(AMBER);
        }
        toggleBtn.setText(running
                ? L.t("Parar " + Brand.NAME, "Stop " + Brand.NAME)
                : L.t("Volver a iniciar", "Start again"));

        String url = currentUrl();
        urlView.setText(url != null ? url
                : L.t("Sin Wi-Fi: conecta la tablet a una red",
                      "No Wi-Fi: connect the tablet to a network"));
        pinView.setText(PinStore.getOrCreate(this));

        if (url != null && !url.equals(lastQrKey)) {
            lastQrKey = url;
            Bitmap qr = makeQr(url);
            if (qr != null) qrView.setImageBitmap(qr);
        }

        boolean accOk = accessibilityOk();
        boolean ovOk = overlayOk();
        if (running && !accOk) {
            hintView.setText(L.t(
                    "En marcha, pero termina la configuración de arriba para poder hacer clic.",
                    "Running, but finish the setup above so clicks work."));
        } else if (running && !ovOk) {
            hintView.setText(L.t(
                    "En marcha. Falta el último paso para ver la flecha del cursor.",
                    "Running. One last step to see the cursor arrow."));
        } else if (!running) {
            hintView.setText(L.t(
                    "Parado: el QR no funcionará hasta que abras " + Brand.NAME + " otra vez.",
                    "Stopped: the QR code will not work until you open " + Brand.NAME + " again."));
        } else {
            hintView.setText(L.t(
                    "Escanea el QR con el iPhone y escribe el PIN. Nada más que iniciar.",
                    "Scan the QR code with your iPhone and enter the PIN. Nothing else to start."));
        }
    }

    private Bitmap makeQr(String content) {
        try {
            int size = 640;
            com.google.zxing.common.BitMatrix matrix =
                    new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    bmp.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private void toggleServer() {
        if (TouchService.serverRunning) {
            stoppedByUserThisVisit = true;
            Intent stop = new Intent(this, TouchService.class).setAction(TouchService.ACTION_STOP);
            startService(stop);
            Toast.makeText(this, L.t(Brand.NAME + " parado. Se encenderá al abrir la app otra vez.",
                    Brand.NAME + " stopped. It will turn on when you open the app again."),
                    Toast.LENGTH_SHORT).show();
        } else {
            stoppedByUserThisVisit = false;
            startServer();
        }
        handler.postDelayed(this::refresh, 400);
    }

    /** Arranque automático al abrir la app (y solo entonces). */
    private void startServer() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
        Intent start = new Intent(this, TouchService.class).setAction(TouchService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(start);
        else startService(start);
        handler.postDelayed(this::refresh, 400);
    }

    private void copyUrl() {
        String url = currentUrl();
        if (url == null) {
            Toast.makeText(this, L.t("Todavía no hay IP: conecta la tablet a la Wi-Fi.",
                    "No IP address yet: connect the tablet to Wi-Fi."),
                    Toast.LENGTH_LONG).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(Brand.NAME, url));
        Toast.makeText(this, L.t("URL copiada: ", "URL copied: ") + url, Toast.LENGTH_SHORT).show();
    }
}
