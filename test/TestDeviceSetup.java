import com.buzo.touch.DeviceProfile;
import com.buzo.touch.SetupGuide;
import java.util.List;

/** Tests JVM: detección por marca + lógica del asistente paso a paso. */
public class TestDeviceSetup {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
    static DeviceProfile.Family fam(String man, String brand) {
        return DeviceProfile.detect(man, brand, "Model", "15", 35).family;
    }
    public static void main(String[] args) {
        // Detección por marca
        check("Xiaomi", fam("Xiaomi", "Xiaomi") == DeviceProfile.Family.XIAOMI);
        check("Redmi", fam("Xiaomi", "Redmi") == DeviceProfile.Family.XIAOMI);
        check("POCO", fam("Xiaomi", "POCO") == DeviceProfile.Family.XIAOMI);
        check("Samsung", fam("samsung", "samsung") == DeviceProfile.Family.SAMSUNG);
        check("Pixel", fam("Google", "google") == DeviceProfile.Family.PIXEL);
        check("OnePlus", fam("OnePlus", "OnePlus") == DeviceProfile.Family.ONEPLUS_OPPO);
        check("OPPO", fam("OPPO", "OPPO") == DeviceProfile.Family.ONEPLUS_OPPO);
        check("realme", fam("realme", "realme") == DeviceProfile.Family.ONEPLUS_OPPO);
        check("Huawei", fam("HUAWEI", "HUAWEI") == DeviceProfile.Family.HUAWEI_HONOR);
        check("HONOR", fam("HONOR", "HONOR") == DeviceProfile.Family.HUAWEI_HONOR);
        check("Motorola", fam("motorola", "motorola") == DeviceProfile.Family.MOTOROLA);
        check("genérico", fam("Acme", "Acme") == DeviceProfile.Family.GENERIC);
        check("nulls no rompen", fam(null, null) == DeviceProfile.Family.GENERIC);

        DeviceProfile pad = DeviceProfile.detect("Xiaomi", "Xiaomi", "24091RPADG", "15", 35);
        check("Pad 7 nombre comercial", pad.displayName().equals("Xiaomi Pad 7"));
        check("Pad 7 línea detectada ES",
                pad.detectedLine(true).contains("Hemos detectado tu Xiaomi Pad 7")
                && pad.detectedLine(true).contains("Android 15")
                && pad.detectedLine(true).contains("HyperOS"));
        check("línea detectada EN", pad.detectedLine(false).startsWith("We detected your"));
        check("marca + modelo legible",
                DeviceProfile.detect("Google", "google", "Pixel 8", "14", 34)
                        .displayName().equals("Google Pixel 8"));
        check("skin Samsung", DeviceProfile.detect("samsung", "samsung", "SM-X710", "14", 34)
                .skinName().equals("One UI"));

        // Asistente: pasos según Android y permisos
        check("todo concedido = sin asistente",
                SetupGuide.pendingSteps(35, true, true).isEmpty());
        List<SetupGuide.Step> p = SetupGuide.pendingSteps(35, false, false);
        check("Android 15 sin permisos = 3 pasos en orden",
                p.size() == 3 && p.get(0) == SetupGuide.Step.RESTRICTED
                && p.get(1) == SetupGuide.Step.ACCESSIBILITY
                && p.get(2) == SetupGuide.Step.OVERLAY);
        p = SetupGuide.pendingSteps(32, false, false);
        check("Android 12 sin ajustes restringidos",
                p.size() == 2 && p.get(0) == SetupGuide.Step.ACCESSIBILITY);
        p = SetupGuide.pendingSteps(35, true, false);
        check("solo falta overlay", p.size() == 1 && p.get(0) == SetupGuide.Step.OVERLAY);
        p = SetupGuide.pendingSteps(35, false, true);
        check("overlay ok, faltan restringidos+accesibilidad",
                p.size() == 2 && p.get(0) == SetupGuide.Step.RESTRICTED);
        check("numeración Android 13+", SetupGuide.stepNumber(SetupGuide.Step.OVERLAY, 35) == 3
                && SetupGuide.totalSteps(35) == 3);
        check("numeración Android <13", SetupGuide.stepNumber(SetupGuide.Step.ACCESSIBILITY, 32) == 1
                && SetupGuide.totalSteps(32) == 2);

        // Instrucciones por marca, ES y EN, sin vacíos
        for (DeviceProfile.Family f : DeviceProfile.Family.values()) {
            for (SetupGuide.Step st : SetupGuide.Step.values()) {
                String es = SetupGuide.instructions(st, f, true);
                String en = SetupGuide.instructions(st, f, false);
                check("instrucciones " + f + "/" + st + " ES+EN",
                        es.length() > 40 && en.length() > 40
                        && SetupGuide.title(st, true).length() > 3
                        && SetupGuide.title(st, false).length() > 3
                        && SetupGuide.why(st, true).length() > 20
                        && SetupGuide.buttonLabel(st, false).length() > 3);
            }
        }
        check("Xiaomi accesibilidad = Ajustes adicionales",
                SetupGuide.instructions(SetupGuide.Step.ACCESSIBILITY,
                        DeviceProfile.Family.XIAOMI, true).contains("Ajustes adicionales"));
        check("Samsung accesibilidad sin Ajustes adicionales",
                !SetupGuide.instructions(SetupGuide.Step.ACCESSIBILITY,
                        DeviceProfile.Family.SAMSUNG, true).contains("Ajustes adicionales"));
        check("restringidos menciona tres puntos",
                SetupGuide.instructions(SetupGuide.Step.RESTRICTED,
                        DeviceProfile.Family.PIXEL, true).contains("⋮"));

        System.out.println("DeviceSetup: " + pass + " PASS, " + fail + " FAIL");
        if (fail > 0) System.exit(1);
    }
}
