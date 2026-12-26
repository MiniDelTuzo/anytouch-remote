package com.buzo.touch;

/** Minimal JSON reader/writer for flat objects. Pure Java (also used by JVM tests). */
public final class JsonMini {
    private JsonMini() {}

    public static String getString(String json, String key) {
        if (json == null) return null;
        int i = findKey(json, key);
        if (i < 0) return null;
        i = skipWs(json, i);
        if (i >= json.length() || json.charAt(i) != '"') return null;
        StringBuilder sb = new StringBuilder();
        i++;
        while (i < json.length()) {
            char c = json.charAt(i++);
            if (c == '"') return sb.toString();
            if (c == '\\' && i < json.length()) {
                char e = json.charAt(i++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (i + 4 <= json.length()) {
                            try {
                                int cp = Integer.parseInt(json.substring(i, i + 4), 16);
                                i += 4;
                                // Surrogate pair
                                if (Character.isHighSurrogate((char) cp)
                                        && i + 6 <= json.length()
                                        && json.charAt(i) == '\\' && json.charAt(i + 1) == 'u') {
                                    int lo = Integer.parseInt(json.substring(i + 2, i + 6), 16);
                                    if (Character.isLowSurrogate((char) lo)) {
                                        sb.append((char) cp).append((char) lo);
                                        i += 6;
                                        break;
                                    }
                                }
                                sb.append((char) cp);
                            } catch (NumberFormatException ex) {
                                return null;
                            }
                        }
                        break;
                    default: sb.append(e); break;
                }
            } else {
                sb.append(c);
            }
        }
        return null;
    }

    public static double getDouble(String json, String key, double def) {
        if (json == null) return def;
        int i = findKey(json, key);
        if (i < 0) return def;
        i = skipWs(json, i);
        int start = i;
        while (i < json.length() && "-+0123456789.eE".indexOf(json.charAt(i)) >= 0) i++;
        if (start == i) return def;
        try { return Double.parseDouble(json.substring(start, i)); }
        catch (NumberFormatException e) { return def; }
    }

    public static boolean getBool(String json, String key, boolean def) {
        if (json == null) return def;
        int i = findKey(json, key);
        if (i < 0) return def;
        i = skipWs(json, i);
        if (json.startsWith("true", i)) return true;
        if (json.startsWith("false", i)) return false;
        return def;
    }

    private static int findKey(String json, String key) {
        String needle = "\"" + key + "\"";
        int from = 0;
        while (true) {
            int idx = json.indexOf(needle, from);
            if (idx < 0) return -1;
            int i = skipWs(json, idx + needle.length());
            if (i < json.length() && json.charAt(i) == ':') return i + 1;
            from = idx + needle.length();
        }
    }

    private static int skipWs(String s, int i) {
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\n'
                || s.charAt(i) == '\r' || s.charAt(i) == '\t')) i++;
        return i;
    }

    public static String escape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String result(boolean ok, String msg) {
        return "{\"t\":\"result\",\"ok\":" + ok + ",\"msg\":\"" + escape(msg) + "\"}";
    }
}
