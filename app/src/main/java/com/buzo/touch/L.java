package com.buzo.touch;

import java.util.Locale;

/** Idiomas de la app: español si el sistema está en español, inglés si no. */
public final class L {
    private L() { }

    public static boolean es() {
        String lang = Locale.getDefault().getLanguage();
        return lang != null && lang.toLowerCase(Locale.ROOT).startsWith("es");
    }

    /** ¿El idioma pedido por el panel es español? Sin dato: el del sistema. */
    public static boolean esLang(String lang) {
        if (lang == null || lang.isEmpty()) return es();
        return lang.toLowerCase(Locale.ROOT).startsWith("es");
    }

    public static String t(String es, String en) {
        return es() ? es : en;
    }

    public static String t(boolean es, String esText, String enText) {
        return es ? esText : enText;
    }
}
