import com.buzo.touch.JsonMini;
import com.buzo.touch.WsServer;

import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Arnés JVM: ejecuta el MISMO WsServer/JsonMini del APK fuera de Android.
 * Uso: java Harness <panel.html> <puerto> <pin> <fichero-comandos>
 */
public class Harness {
    public static void main(String[] args) throws Exception {
        String html = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        int port = Integer.parseInt(args[1]);
        String pin = args[2];
        String logFile = args[3];
        Writer log = new OutputStreamWriter(new FileOutputStream(logFile, false),
                StandardCharsets.UTF_8);

        WsServer server = new WsServer(port, html, () -> pin, (json, type) -> {
            synchronized (log) {
                try {
                    log.write(type + " " + json + "\n");
                    log.flush();
                } catch (Exception ignored) { }
            }
            System.out.println("CMD " + type + " " + json);
            if ("text".equals(type)) {
                String text = JsonMini.getString(json, "text");
                return JsonMini.result(text != null && !text.isEmpty(),
                        text != null ? "Texto enviado a la tablet" : "Texto vacío");
            }
            // Como en Android: éxito sin mensaje = sin respuesta (menos ruido en el panel)
            return null;
        }, System.out::println);

        server.start();
        System.out.println("HARNESS_READY port=" + port);
        Thread.sleep(Long.MAX_VALUE);
    }
}
