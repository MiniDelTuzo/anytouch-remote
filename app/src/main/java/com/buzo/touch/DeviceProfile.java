package com.buzo.touch;

import java.util.Locale;

/**
 * Detección del dispositivo (clase pura, testeable): fabricante, modelo y
 * familia/skin para dar las instrucciones exactas de cada marca.
 */
public final class DeviceProfile {
    public enum Family {
        XIAOMI, SAMSUNG, PIXEL, ONEPLUS_OPPO, HUAWEI_HONOR, MOTOROLA, GENERIC
    }

    public final Family family;
    public final String manufacturer;
    public final String brand;
    public final String model;
    public final String androidRelease;
    public final int sdk;

    private DeviceProfile(Family family, String manufacturer, String brand,
                          String model, String androidRelease, int sdk) {
        this.family = family;
        this.manufacturer = clean(manufacturer);
        this.brand = clean(brand);
        this.model = clean(model);
        this.androidRelease = clean(androidRelease);
        this.sdk = sdk;
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static boolean has(String hay, String... needles) {
        for (String n : needles) {
            if (hay.contains(n)) return true;
        }
        return false;
    }

    public static DeviceProfile detect(String manufacturer, String brand, String model,
                                       String androidRelease, int sdk) {
        String m = (clean(manufacturer) + " " + clean(brand)).toLowerCase(Locale.ROOT);
        Family f;
        if (has(m, "xiaomi", "redmi", "poco")) f = Family.XIAOMI;
        else if (has(m, "samsung")) f = Family.SAMSUNG;
        else if (has(m, "google", "pixel")) f = Family.PIXEL;
        else if (has(m, "oneplus", "oppo", "realme", "oplus")) f = Family.ONEPLUS_OPPO;
        else if (has(m, "huawei", "honor")) f = Family.HUAWEI_HONOR;
        else if (has(m, "motorola", "moto")) f = Family.MOTOROLA;
        else f = Family.GENERIC;
        return new DeviceProfile(f, manufacturer, brand, model, androidRelease, sdk);
    }

    /** Nombre comercial conocido para códigos de modelo frecuentes. */
    private String marketingModel() {
        String code = model.toUpperCase(Locale.ROOT).replace(" ", "");
        if (code.startsWith("24091RPAD") || code.startsWith("2410CRP4")) return "Xiaomi Pad 7";
        if (code.startsWith("24018RPAC")) return "Xiaomi Pad 7 Pro";
        if (code.startsWith("23043RP34")) return "Xiaomi Pad 6";
        return null;
    }

    /** «Xiaomi Pad 7», «Samsung SM-X710», «Google Pixel 8»… sin duplicar marca. */
    public String displayName() {
        String marketing = marketingModel();
        if (marketing != null) return marketing;
        String make = !brand.isEmpty() ? brand : manufacturer;
        if (make.isEmpty()) return model.isEmpty() ? "Android" : model;
        String prettyMake = make.substring(0, 1).toUpperCase(Locale.ROOT)
                + make.substring(1);
        if (model.isEmpty()) return prettyMake;
        if (model.toLowerCase(Locale.ROOT).startsWith(make.toLowerCase(Locale.ROOT))) {
            return model;
        }
        return prettyMake + " " + model;
    }

    /** Skin del fabricante, para que el usuario reconozca sus menús. */
    public String skinName() {
        switch (family) {
            case XIAOMI: return "HyperOS/MIUI";
            case SAMSUNG: return "One UI";
            case PIXEL: return "Android (Pixel)";
            case ONEPLUS_OPPO: return "OxygenOS/ColorOS";
            case HUAWEI_HONOR: return "EMUI/MagicOS";
            case MOTOROLA: return "Android (Motorola)";
            default: return "Android";
        }
    }

    /** «Hemos detectado tu Xiaomi Pad 7 · Android 15 · HyperOS/MIUI» */
    public String detectedLine(boolean es) {
        StringBuilder sb = new StringBuilder();
        sb.append(es ? "Hemos detectado tu " : "We detected your ");
        sb.append(displayName());
        if (!androidRelease.isEmpty()) sb.append(" · Android ").append(androidRelease);
        sb.append(" · ").append(skinName());
        return sb.toString();
    }
}
