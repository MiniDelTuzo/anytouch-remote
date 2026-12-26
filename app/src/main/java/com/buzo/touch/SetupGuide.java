package com.buzo.touch;

import java.util.ArrayList;
import java.util.List;

/**
 * Asistente de primera vez (lógica pura, testeable).
 *
 * Realidad: una APK fuera de Play Store NO puede activar sola la
 * accesibilidad ni el overlay, y Android 13+ exige permitir los ajustes
 * restringidos a mano. Esto guía ese único trámite con los nombres de
 * menú de cada marca, un paso cada vez.
 */
public final class SetupGuide {
    private SetupGuide() { }

    public enum Step { RESTRICTED, ACCESSIBILITY, OVERLAY }

    /** Pasos que faltan, en orden. Vacío = todo listo, directo al QR. */
    public static List<Step> pendingSteps(int sdk, boolean accessibilityOk,
                                          boolean overlayOk) {
        List<Step> steps = new ArrayList<>();
        if (accessibilityOk && overlayOk) return steps;
        if (!accessibilityOk) {
            // Ajustes restringidos solo existen en Android 13+ (API 33) y
            // solo bloquean la accesibilidad: si ya está activa, sobra.
            if (sdk >= 33) steps.add(Step.RESTRICTED);
            steps.add(Step.ACCESSIBILITY);
        }
        if (!overlayOk) steps.add(Step.OVERLAY);
        return steps;
    }

    public static int totalSteps(int sdk) {
        return sdk >= 33 ? 3 : 2;
    }

    /** Número visible del paso (1..3, o 1..2 en Android <13). */
    public static int stepNumber(Step step, int sdk) {
        switch (step) {
            case RESTRICTED: return 1;
            case ACCESSIBILITY: return sdk >= 33 ? 2 : 1;
            default: return sdk >= 33 ? 3 : 2;
        }
    }

    public static String title(Step step, boolean es) {
        switch (step) {
            case RESTRICTED:
                return es ? "Permitir los ajustes restringidos"
                        : "Allow restricted settings";
            case ACCESSIBILITY:
                return es ? "Activar la accesibilidad de " + Brand.NAME
                        : "Turn on " + Brand.NAME + " accessibility";
            default:
                return es ? "Permitir el cursor sobre otras apps"
                        : "Allow the cursor over other apps";
        }
    }

    /** Por qué se pide, en una frase y sin jerga. */
    public static String why(Step step, boolean es) {
        switch (step) {
            case RESTRICTED:
                return es
                        ? "Android bloquea este permiso en apps instaladas fuera de Play Store. "
                          + "Esto solo le dice a tu tablet que confías en " + Brand.NAME + "."
                        : "Android blocks this permission for apps installed outside the Play Store. "
                          + "This just tells your tablet you trust " + Brand.NAME + ".";
            case ACCESSIBILITY:
                return es
                        ? "Es lo que permite que el iPhone haga clic, arrastre y escriba en la tablet. "
                          + "Solo actúa con tus comandos, en tu red local."
                        : "This lets the iPhone click, drag and type on the tablet. "
                          + "It only acts on your commands, on your local network.";
            default:
                return es
                        ? "Es solo para que veas la flecha del cursor encima de las demás apps."
                        : "This is only so you can see the cursor arrow on top of other apps.";
        }
    }

    public static String buttonLabel(Step step, boolean es) {
        switch (step) {
            case RESTRICTED:
                return es ? "Abrir la info de " + Brand.NAME : "Open " + Brand.NAME + " app info";
            case ACCESSIBILITY:
                return es ? "Abrir Accesibilidad" : "Open Accessibility settings";
            default:
                return es ? "Permitir el cursor" : "Allow the cursor";
        }
    }

    /** Qué tocar exactamente, con los nombres de menú de cada marca. */
    public static String instructions(Step step, DeviceProfile.Family family, boolean es) {
        switch (step) {
            case RESTRICTED: return restricted(family, es);
            case ACCESSIBILITY: return accessibility(family, es);
            default: return overlay(family, es);
        }
    }

    private static String restricted(DeviceProfile.Family f, boolean es) {
        String path;
        switch (f) {
            case XIAOMI:
                path = es ? "Ajustes → Aplicaciones → Administrar aplicaciones → " + Brand.NAME
                        : "Settings → Apps → Manage apps → " + Brand.NAME;
                break;
            case SAMSUNG:
                path = es ? "Ajustes → Aplicaciones → " + Brand.NAME
                        : "Settings → Apps → " + Brand.NAME;
                break;
            case PIXEL:
                path = es ? "Ajustes → Aplicaciones → Ver todas las aplicaciones → " + Brand.NAME
                        : "Settings → Apps → See all apps → " + Brand.NAME;
                break;
            case ONEPLUS_OPPO:
                path = es ? "Ajustes → Aplicaciones → Administración de aplicaciones → " + Brand.NAME
                        : "Settings → Apps → App management → " + Brand.NAME;
                break;
            case HUAWEI_HONOR:
                path = es ? "Ajustes → Aplicaciones y servicios → Aplicaciones → " + Brand.NAME
                        : "Settings → Apps & services → Apps → " + Brand.NAME;
                break;
            case MOTOROLA:
                path = es ? "Ajustes → Aplicaciones → Ver todas las aplicaciones → " + Brand.NAME
                        : "Settings → Apps → See all apps → " + Brand.NAME;
                break;
            default:
                path = es ? "Ajustes → Aplicaciones → " + Brand.NAME
                        : "Settings → Apps → " + Brand.NAME;
        }
        return es
                ? "El botón de abajo te lleva directo. Ahí toca los tres puntos ⋮ "
                  + "de arriba a la derecha y luego «Permitir ajustes restringidos». "
                  + "Confirma con tu PIN o huella si te lo pide.\nRuta a mano: " + path + " → ⋮"
                : "The button below takes you straight there. Tap the three dots ⋮ "
                  + "at the top right, then “Allow restricted settings”. "
                  + "Confirm with your PIN or fingerprint if asked.\nManual path: " + path + " → ⋮";
    }

    private static String accessibility(DeviceProfile.Family f, boolean es) {
        String path;
        switch (f) {
            case XIAOMI:
                path = es ? "Ajustes → Ajustes adicionales → Accesibilidad → "
                        + "Aplicaciones instaladas → " + Brand.NAME
                        : "Settings → Additional settings → Accessibility → "
                        + "Installed apps → " + Brand.NAME;
                break;
            case SAMSUNG:
                path = es ? "Ajustes → Accesibilidad → Aplicaciones instaladas → " + Brand.NAME
                        : "Settings → Accessibility → Installed apps → " + Brand.NAME;
                break;
            case PIXEL:
                path = es ? "Ajustes → Accesibilidad → Aplicaciones instaladas → " + Brand.NAME
                        : "Settings → Accessibility → Installed apps → " + Brand.NAME;
                break;
            case ONEPLUS_OPPO:
                path = es ? "Ajustes → Ajustes adicionales → Accesibilidad → "
                        + "Aplicaciones instaladas → " + Brand.NAME
                        : "Settings → Additional settings → Accessibility → "
                        + "Installed apps → " + Brand.NAME;
                break;
            case HUAWEI_HONOR:
                path = es ? "Ajustes → Funciones de accesibilidad → Accesibilidad → "
                        + "Aplicaciones instaladas → " + Brand.NAME
                        : "Settings → Accessibility features → Accessibility → "
                        + "Installed apps → " + Brand.NAME;
                break;
            case MOTOROLA:
                path = es ? "Ajustes → Accesibilidad → Aplicaciones instaladas → " + Brand.NAME
                        : "Settings → Accessibility → Installed apps → " + Brand.NAME;
                break;
            default:
                path = es ? "Ajustes → Accesibilidad → Aplicaciones instaladas → " + Brand.NAME
                        : "Settings → Accessibility → Installed apps → " + Brand.NAME;
        }
        return es
                ? "El botón de abajo abre Accesibilidad. Busca «" + Brand.NAME + "» en la lista, "
                  + "entra y activa el interruptor (acepta el aviso que salga).\nRuta a mano: " + path
                : "The button below opens Accessibility. Find “" + Brand.NAME + "” in the list, "
                  + "open it and turn the switch on (accept the prompt).\nManual path: " + path;
    }

    private static String overlay(DeviceProfile.Family f, boolean es) {
        String path;
        switch (f) {
            case XIAOMI:
                path = es ? "Ajustes → Aplicaciones → Permisos → "
                        + "Mostrar sobre otras aplicaciones → " + Brand.NAME
                        : "Settings → Apps → Permissions → "
                        + "Display over other apps → " + Brand.NAME;
                break;
            case SAMSUNG:
                path = es ? "Ajustes → Aplicaciones → " + Brand.NAME + " → Aparecer encima"
                        : "Settings → Apps → " + Brand.NAME + " → Appear on top";
                break;
            case PIXEL:
                path = es ? "Ajustes → Aplicaciones → Acceso especial → "
                        + "Mostrar sobre otras aplicaciones → " + Brand.NAME
                        : "Settings → Apps → Special app access → "
                        + "Display over other apps → " + Brand.NAME;
                break;
            case ONEPLUS_OPPO:
                path = es ? "Ajustes → Aplicaciones → Acceso especial → "
                        + "Mostrar sobre otras aplicaciones → " + Brand.NAME
                        : "Settings → Apps → Special app access → "
                        + "Display over other apps → " + Brand.NAME;
                break;
            case HUAWEI_HONOR:
                path = es ? "Ajustes → Aplicaciones y servicios → Acceso especial → "
                        + "Mostrar sobre otras aplicaciones → " + Brand.NAME
                        : "Settings → Apps & services → Special access → "
                        + "Display over other apps → " + Brand.NAME;
                break;
            case MOTOROLA:
                path = es ? "Ajustes → Aplicaciones → Acceso especial → "
                        + "Mostrar sobre otras aplicaciones → " + Brand.NAME
                        : "Settings → Apps → Special app access → "
                        + "Display over other apps → " + Brand.NAME;
                break;
            default:
                path = es ? "Ajustes → Aplicaciones → Acceso especial → "
                        + "Mostrar sobre otras aplicaciones → " + Brand.NAME
                        : "Settings → Apps → Special app access → "
                        + "Display over other apps → " + Brand.NAME;
        }
        return es
                ? "El botón de abajo te lleva directo a " + Brand.NAME + ": activa el interruptor "
                  + "de «Mostrar sobre otras aplicaciones».\nRuta a mano: " + path
                : "The button below takes you straight to " + Brand.NAME + ": turn on "
                  + "“Display over other apps”.\nManual path: " + path;
    }
}
