package com.buzo.touch;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Detecta la IP IPv4 local (Wi-Fi o punto de acceso) para construir la URL. */
public final class NetUtil {
    private NetUtil() {}

    public static String localIp() {
        List<String> candidates = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName().toLowerCase();
                // Ignora datos móviles / VPN / interfaces virtuales conocidas
                if (name.startsWith("rmnet") || name.startsWith("tun") || name.startsWith("ppp")
                        || name.startsWith("dummy")) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()
                            && !addr.isLinkLocalAddress()) {
                        String ip = addr.getHostAddress();
                        int score = 0;
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.contains("swlan")) score += 10;
                        if (ip.startsWith("192.168.")) score += 5;
                        else if (ip.startsWith("10.")) score += 3;
                        else if (ip.startsWith("172.")) score += 2;
                        candidates.add(score + "|" + ip);
                    }
                }
            }
        } catch (Exception ignored) { }
        if (candidates.isEmpty()) return null;
        Collections.sort(candidates, (a, b) -> {
            int sa = Integer.parseInt(a.substring(0, a.indexOf('|')));
            int sb = Integer.parseInt(b.substring(0, b.indexOf('|')));
            return Integer.compare(sb, sa);
        });
        String best = candidates.get(0);
        return best.substring(best.indexOf('|') + 1);
    }
}
