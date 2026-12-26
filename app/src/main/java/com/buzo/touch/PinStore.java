package com.buzo.touch;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/** PIN de 6 dígitos persistente y regenerable. Nunca va en la URL/QR. */
public final class PinStore {
    private static final String PREFS = "buzo_touch";
    private static final String KEY = "pin";
    private static final SecureRandom RANDOM = new SecureRandom();

    private PinStore() {}

    public static synchronized String getOrCreate(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String pin = p.getString(KEY, null);
        if (pin == null || pin.length() != 6) {
            pin = generate();
            p.edit().putString(KEY, pin).apply();
        }
        return pin;
    }

    public static synchronized String regenerate(Context ctx) {
        String pin = generate();
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, pin).apply();
        return pin;
    }

    private static String generate() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }
}
