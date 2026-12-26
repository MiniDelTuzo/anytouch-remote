package com.buzo.touch;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Local HTTP + WebSocket (RFC 6455) server. Pure Java: no Android imports,
 * so the exact same code runs in the JVM test harness.
 *
 * Protocol (JSON text frames):
 *   client -> {"t":"auth","pin":"123456"}        server -> {"t":"auth_ok"} / {"t":"auth_fail"}
 *   client -> {"t":"move","dx":1.5,"dy":-2}      (no reply, low latency)
 *   client -> {"t":"scroll","dy":-40}            (no reply)
 *   client -> {"t":"click"|"double_click"|"long_click"|"drag_start"|"drag_end"|
 *                    "back"|"home"|"recents"|"notifications"|
 *                    "media_play"|"media_next"|"media_prev"|"vol_up"|"vol_down"|"mute"|
 *                    "key_backspace"|"key_enter"|"key_space"|"key_paste"}
 *   client -> {"t":"text","text":"hola"}
 *   server -> {"t":"result","ok":true,"msg":"..."} for commands that can fail.
 * Commands received before a successful auth are ignored (replied with auth_required).
 */
public final class WsServer {
    public interface Handler {
        /** Return a JSON reply to send back, or null for no reply. */
        String onCommand(String json, String type);
        /** Un panel autenticado se desconectó (v4: levantar el arrastre). */
        default void onClientDisconnected() { }
    }
    public interface PinProvider { String pin(); }
    public interface Logger { void log(String msg); }

    private static final Set<String> KNOWN = new HashSet<>();
    static {
        String[] types = {"move", "scroll", "click", "double_click", "long_click",
                "drag_start", "drag_end", "back", "home", "recents", "notifications",
                "media_play", "media_next", "media_prev", "vol_up", "vol_down", "mute",
                "key_backspace", "key_enter", "key_space", "key_paste", "text", "ping_cmd"};
        for (String t : types) KNOWN.add(t);
    }

    private final int port;
    private final String panelHtml;
    private final PinProvider pinProvider;
    private final Handler handler;
    private final Logger logger;
    private volatile boolean running;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private final Set<Socket> clients = new CopyOnWriteArraySet<>();
    private final AtomicInteger authedClients = new AtomicInteger();

    public WsServer(int port, String panelHtml, PinProvider pinProvider,
                    Handler handler, Logger logger) {
        this.port = port;
        this.panelHtml = panelHtml;
        this.pinProvider = pinProvider;
        this.handler = handler;
        this.logger = logger != null ? logger : m -> { };
    }

    public synchronized void start() throws IOException {
        if (running) return;
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(port));
        running = true;
        acceptThread = new Thread(this::acceptLoop, "buzo-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        logger.log("Servidor en puerto " + port);
    }

    public synchronized void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) { }
        for (Socket s : clients) {
            try { s.close(); } catch (IOException ignored) { }
        }
        clients.clear();
        authedClients.set(0);
    }

    /** Cierra todas las sesiones del panel (p. ej. al regenerar el PIN). */
    public void kickAll() {
        for (Socket s : clients) {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    public boolean isRunning() { return running; }
    public int authedClientCount() { return authedClients.get(); }
    public int port() { return port; }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                s.setTcpNoDelay(true);
                clients.add(s);
                Thread t = new Thread(() -> handleClient(s), "buzo-client");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (running) logger.log("accept: " + e.getMessage());
            }
        }
    }

    private void handleClient(Socket socket) {
        boolean authed = false;
        try {
            socket.setSoTimeout(0);
            // TCP_NODELAY ya se activa al aceptar; el buffer evita un syscall
            // por byte al leer frames pequeños de "move" a alta frecuencia.
            InputStream in = new BufferedInputStream(socket.getInputStream(), 8192);
            OutputStream out = socket.getOutputStream();
            String head = readHttpHead(in);
            if (head == null) return;
            String[] lines = head.split("\r\n");
            if (lines.length == 0) return;
            String[] req = lines[0].split(" ");
            if (req.length < 2) return;
            String method = req[0];
            String path = req[1];
            Map<String, String> headers = new HashMap<>();
            for (int i = 1; i < lines.length; i++) {
                int c = lines[i].indexOf(':');
                if (c > 0) headers.put(lines[i].substring(0, c).trim().toLowerCase(Locale.ROOT),
                        lines[i].substring(c + 1).trim());
            }
            String upgrade = headers.getOrDefault("upgrade", "");
            if ("websocket".equalsIgnoreCase(upgrade) && path.startsWith("/ws")) {
                String key = headers.get("sec-websocket-key");
                if (key == null) { writeHttp(out, 400, "text/plain", "bad ws"); return; }
                String accept = wsAccept(key);
                String resp = "HTTP/1.1 101 Switching Protocols\r\n"
                        + "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
                out.write(resp.getBytes(StandardCharsets.US_ASCII));
                out.flush();
                authed = wsLoop(in, out);
            } else if ("GET".equals(method) && (path.equals("/") || path.startsWith("/?")
                    || path.equals("/index.html"))) {
                writeHttp(out, 200, "text/html; charset=utf-8", panelHtml);
            } else if ("GET".equals(method) && path.equals("/ping")) {
                writeHttp(out, 200, "application/json", "{\"ok\":true,\"app\":\"" + Brand.NAME + "\"}");
            } else if ("GET".equals(method) && path.equals("/favicon.ico")) {
                writeHttp(out, 204, "text/plain", "");
            } else {
                writeHttp(out, 404, "text/plain; charset=utf-8", "No encontrado");
            }
        } catch (Exception e) {
            logger.log("cliente: " + e.getMessage());
        } finally {
            if (authed) {
                authedClients.updateAndGet(v -> Math.max(0, v - 1));
                try { handler.onClientDisconnected(); } catch (Exception ignored) { }
            }
            clients.remove(socket);
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    /** Returns true if the connection had authenticated (for the counter). */
    private boolean wsLoop(InputStream in, OutputStream out) throws IOException {
        boolean authed = false;
        int authAttempts = 0;
        ByteArrayOutputStream fragments = new ByteArrayOutputStream();
        boolean fragmenting = false;
        while (running) {
            Frame f = readFrame(in);
            if (f == null) break;
            switch (f.opcode) {
                case 0x8: // close
                    sendFrame(out, 0x8, new byte[0]);
                    return authed;
                case 0x9: // ping
                    sendFrame(out, 0xA, f.payload);
                    break;
                case 0xA: // pong
                    break;
                case 0x1: // text
                case 0x0: // continuation
                    if (f.opcode == 0x1) { fragments.reset(); fragmenting = !f.fin; }
                    fragments.write(f.payload);
                    if (!f.fin) break;
                    fragmenting = false;
                    String msg = new String(fragments.toByteArray(), StandardCharsets.UTF_8);
                    fragments.reset();
                    String type = JsonMini.getString(msg, "t");
                    if (type == null) break;
                    if ("auth".equals(type)) {
                        String pin = JsonMini.getString(msg, "pin");
                        String expected = pinProvider.pin();
                        if (!authed && pin != null && expected != null
                                && constantTimeEquals(pin, expected)) {
                            authed = true;
                            authedClients.incrementAndGet();
                            sendText(out, "{\"t\":\"auth_ok\"}");
                        } else if (authed) {
                            sendText(out, "{\"t\":\"auth_ok\"}");
                        } else {
                            authAttempts++;
                            sendText(out, "{\"t\":\"auth_fail\"}");
                            if (authAttempts >= 5) {
                                sendFrame(out, 0x8, new byte[0]);
                                return authed;
                            }
                        }
                        break;
                    }
                    if (!authed) {
                        sendText(out, "{\"t\":\"auth_required\"}");
                        break;
                    }
                    if (!KNOWN.contains(type)) {
                        sendText(out, JsonMini.result(false, "Comando desconocido: " + type));
                        break;
                    }
                    if ("ping_cmd".equals(type)) {
                        sendText(out, "{\"t\":\"pong_cmd\"}");
                        break;
                    }
                    String reply = handler.onCommand(msg, type);
                    if (reply != null) sendText(out, reply);
                    break;
                default:
                    break;
            }
        }
        return authed;
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) diff |= a.charAt(i) ^ b.charAt(i);
        return diff == 0;
    }

    private static String wsAccept(String key) throws Exception {
        String magic = key.trim() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        byte[] digest = sha1.digest(magic.getBytes(StandardCharsets.US_ASCII));
        return Base64.getEncoder().encodeToString(digest);
    }

    private static String readHttpHead(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int matched = 0;
        int b;
        while ((b = in.read()) != -1) {
            buf.write(b);
            if (buf.size() > 16384) return null;
            if ((matched == 0 || matched == 2) && b == '\r') matched++;
            else if ((matched == 1 || matched == 3) && b == '\n') matched++;
            else matched = (b == '\r') ? 1 : 0;
            if (matched == 4) break;
        }
        if (buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static void writeHttp(OutputStream out, int code, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String status = code == 200 ? "OK" : code == 204 ? "No Content"
                : code == 404 ? "Not Found" : "Bad Request";
        String head = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }

    private static final class Frame {
        boolean fin;
        int opcode;
        byte[] payload;
    }

    private static Frame readFrame(InputStream in) throws IOException {
        int b0 = in.read();
        if (b0 == -1) return null;
        int b1 = in.read();
        if (b1 == -1) return null;
        Frame f = new Frame();
        f.fin = (b0 & 0x80) != 0;
        f.opcode = b0 & 0x0F;
        boolean masked = (b1 & 0x80) != 0;
        long len = b1 & 0x7F;
        if (len == 126) {
            int hi = in.read(), lo = in.read();
            if (hi == -1 || lo == -1) return null;
            len = (hi << 8) | lo;
        } else if (len == 127) {
            len = 0;
            for (int i = 0; i < 8; i++) {
                int x = in.read();
                if (x == -1) return null;
                len = (len << 8) | x;
            }
        }
        if (len > 1_000_000) return null; // sanity cap
        byte[] mask = new byte[4];
        if (masked) {
            if (!readFully(in, mask)) return null;
        }
        byte[] payload = new byte[(int) len];
        if (!readFully(in, payload)) return null;
        if (masked) {
            for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];
        }
        f.payload = payload;
        return f;
    }

    private static boolean readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n == -1) return false;
            off += n;
        }
        return true;
    }

    private static synchronized void sendText(OutputStream out, String text) throws IOException {
        sendFrame(out, 0x1, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendFrame(OutputStream out, int opcode, byte[] payload) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        buf.write(0x80 | opcode);
        if (payload.length < 126) {
            buf.write(payload.length);
        } else if (payload.length < 65536) {
            buf.write(126);
            buf.write((payload.length >> 8) & 0xFF);
            buf.write(payload.length & 0xFF);
        } else {
            buf.write(127);
            for (int i = 7; i >= 0; i--) buf.write((int) ((payload.length >> (8 * i)) & 0xFF));
        }
        buf.write(payload);
        synchronized (out) {
            out.write(buf.toByteArray());
            out.flush();
        }
    }
}
