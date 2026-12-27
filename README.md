<p align="center">
  <img src="docs/banner.svg" alt="AnyTouch Remote — tu móvil como touchpad, teclado y mando para tu tablet Android y tu PC Windows" width="100%">
</p>

<p align="center">
  <a href="https://github.com/MiniDelTuzo/anytouch-remote/actions/workflows/build.yml"><img alt="Build" src="https://github.com/MiniDelTuzo/anytouch-remote/actions/workflows/build.yml/badge.svg"></a>
  <a href="https://github.com/MiniDelTuzo/anytouch-remote/releases"><img alt="Release" src="https://img.shields.io/github/v/release/MiniDelTuzo/anytouch-remote?label=release&color=0284c7"></a>
  <img alt="Android 8+" src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white">
  <img alt="Windows 64 bits" src="https://img.shields.io/badge/Windows-64%20bits-0078d4?logo=windows&logoColor=white">
  <a href="LICENSE"><img alt="Licencia MIT" src="https://img.shields.io/badge/licencia-MIT-blue.svg"></a>
</p>

<p align="center">
  <strong>Usa tu iPhone como touchpad, teclado y mando multimedia de tu tablet Android o de tu PC Windows.</strong><br>
  Sin instalar nada en el iPhone, sin nube, sin cuentas y sin analítica: todo funciona en tu red local.
</p>

<p align="center">
  <img src="docs/mockup-app.svg" alt="AnyTouch Remote en la tablet Android" width="300">
  &nbsp;&nbsp;
  <img src="docs/mockup-panel.svg" alt="Panel de AnyTouch Remote en el iPhone" width="300">
</p>

> **English summary:** AnyTouch Remote turns your iPhone into a touchpad,
> keyboard and media remote for an Android tablet **or a Windows PC**. The
> tablet app / PC program serves a local web panel; scan its QR code with
> the iPhone camera, enter the PIN in Safari, and control the device —
> smooth cursor, live drag, typing (live, letter by letter, on PC) and media
> keys. No cloud, no accounts, local network only. Spanish and English. See
> [English](#english) below, and [pc/README.md](pc/README.md) for Windows.

## Dos versiones, misma idea

| Plataforma | Qué instalas | Guía |
| --- | --- | --- |
| **Tablet Android** (8.0+) | APK en la tablet; en el iPhone no se instala nada | Esta página |
| **PC Windows** (64 bits) | Un `.exe` portable, sin instalador ni administrador | [pc/README.md](pc/README.md) |

En ambas: abres AnyTouch Remote en el dispositivo a controlar, escaneas el
QR con el iPhone, escribes el PIN en Safari y controlas por tu Wi-Fi local.
Al parar la app o cerrar el programa se apaga todo y nada se relanza solo.

## Características (Android)

| | |
| --- | --- |
| 🖱️ **Touchpad fluido** | Cursor que se desliza a ritmo de pantalla, clic, doble clic, clic largo, scroll con dos dedos y velocidad ajustable. |
| ✋ **Arrastrar en vivo** | Mantén pulsado, espera a que agarre y mueve: el icono, texto o mapa sigue a tu dedo en directo, como tu dedo en la tablet. |
| ⌨️ **Teclado** | Escribe desde el iPhone en el campo seleccionado de la tablet, con borrar, espacio, intro y pegar. En PC el teclado es en vivo, letra a letra. |
| 🎵 **Multimedia** | Play/pausa, anterior, siguiente, volumen y silencio. |
| 📱 **Guía según tu dispositivo** | La app detecta marca y modelo y, la primera vez, te guía paso a paso con los menús exactos de tu fabricante. Después: abrir la app → escanear el QR → PIN → funcionar. |
| 🌍 **Español e inglés** | App y panel según el idioma del sistema / navegador, con selector ES/EN en el panel. |
| 🔒 **Local y privado** | Servidor en tu tablet, QR sin PIN, PIN de 6 dígitos regenerable. Nada sale a internet. |
| ⏻ **Se apaga de verdad** | Al parar la app o forzar su cierre se apaga todo y nada se relanza solo. Solo vuelve al abrir AnyTouch Remote otra vez. |

### Y en PC Windows

Ratón real de Windows con arrastre en vivo, **teclado en vivo** (cada
carácter aparece al momento, con autocorrector, dictado, acentos y emoji),
atajos (Esc, flechas, copiar/pegar, Alt+Tab, tecla Windows) y multimedia.
Un solo `.exe` portable: descárgalo de Releases, ábrelo, escanea el QR y a
controlar. Guía completa, incluido el aviso de SmartScreen por no estar
firmado todavía, en **[pc/README.md](pc/README.md)**.

## Instalación en Android (una sola vez)

1. Descarga el APK desde
   [Releases](https://github.com/MiniDelTuzo/anytouch-remote/releases)
   e instálalo en la tablet Android (acepta instalar desde el
   navegador/archivos si lo pide).
2. Abre **AnyTouch Remote**. Detectará tu dispositivo y, si falta algún
   permiso, te mostrará el asistente con un paso cada vez y un botón grande
   que abre el ajuste correcto. Haz el paso, vuelve a la app y avanzará solo.
3. Conecta tablet e iPhone a la **misma Wi-Fi** (o la tablet al punto de
   acceso del iPhone).
4. Escanea el QR con la cámara del iPhone, escribe el PIN de 6 dígitos en
   Safari y a controlar.

### Por qué pide permisos (y por qué no se pueden activar solos)

Una app instalada fuera de Play Store **no puede** activar sola la
accesibilidad ni el cursor sobre otras apps, y Android 13+ exige además
«Permitir ajustes restringidos» a mano. Es una protección de Android, no un
capricho: por eso la primera vez hay 2–3 pasos guiados. Solo se hacen una vez.

| Paso | Para qué | Dónde (el asistente te lleva) |
| --- | --- | --- |
| Ajustes restringidos (Android 13+) | Que Android deje activar la accesibilidad en una app fuera de Play Store | Info de la app → ⋮ → «Permitir ajustes restringidos» |
| Accesibilidad | Clics, gestos, arrastre y escritura en la tablet | Ajustes → Accesibilidad → Aplicaciones instaladas → AnyTouch Remote |
| Cursor sobre otras apps | Ver la flecha flotante | Ajustes → Acceso especial → Mostrar sobre otras aplicaciones |

Rutas por marca (el asistente muestra la tuya automáticamente):

- **Xiaomi / Redmi / POCO (HyperOS/MIUI)**: accesibilidad en *Ajustes →
  Ajustes adicionales → Accesibilidad → Aplicaciones instaladas*.
- **Samsung (One UI)**: *Ajustes → Accesibilidad → Aplicaciones instaladas*;
  cursor en *Ajustes → Aplicaciones → AnyTouch Remote → Aparecer encima*.
- **Google Pixel**: *Ajustes → Accesibilidad → Aplicaciones instaladas*;
  cursor en *Ajustes → Aplicaciones → Acceso especial*.
- **OnePlus / OPPO / realme (OxygenOS/ColorOS)**: *Ajustes → Ajustes
  adicionales → Accesibilidad → Aplicaciones instaladas*.
- **Huawei / HONOR (EMUI/MagicOS)**: *Ajustes → Funciones de accesibilidad →
  Accesibilidad → Aplicaciones instaladas*.
- **Motorola y resto**: *Ajustes → Accesibilidad → Aplicaciones instaladas*.

> Las rutas pueden variar según la versión del sistema y el idioma. Si tu
> marca esconde un ajuste en otro sitio, abre un *issue* con tu dispositivo
> y la ruta correcta y lo añadimos a la guía.

## Uso en Android

En PC los gestos son equivalentes con ratón real; ver [pc/README.md](pc/README.md#uso).

| Gesto / botón | Acción en la tablet |
| --- | --- |
| 1 dedo arrastrando | Mueve el cursor (velocidad ajustable) |
| Toque corto | Clic donde está el cursor |
| Doble toque | Doble clic |
| Mantener, esperar a que agarre, mover y soltar | Arrastrar **en vivo** |
| Mantener sin mover | Clic largo |
| 2 dedos | Scroll |
| Atrás / Inicio / Recientes / Notificaciones | Acciones del sistema |
| Teclado → Enviar texto | Inserta el texto en el campo seleccionado |
| Multimedia | Play/pausa, anterior, siguiente, volumen, silencio |

Para escribir, toca primero en la tablet el campo donde quieres escribir y
luego envía el texto desde el iPhone.

Para apagarlo todo: «Parar AnyTouch Remote» en la app, «Parar» en la
notificación, cerrar la app de recientes o forzar su cierre.

## Privacidad y seguridad

- Solo red local (puerto 8765 en Android, 8766 en PC): el servidor vive en
  tu tablet o en tu PC; no hay nube,
  cuentas ni analítica, y nada sale a internet.
- El QR contiene solo la URL, **nunca el PIN**. El PIN se teclea en el panel,
  se puede regenerar y tras 5 fallos se cierra la conexión.
- La accesibilidad solo actúa con tus comandos desde el panel autenticado.
- HTTP sin cifrar dentro de tu Wi-Fi: no lo uses en redes públicas o
  compartidas.
- ¿Has encontrado un problema de seguridad? Lee [SECURITY.md](SECURITY.md)
  y repórtalo en privado.

## Limitaciones honestas

- No es un ratón Bluetooth real: es un cursor flotante + gestos de
  accesibilidad. En navegador, vídeos y apps normales va bien; algunos
  juegos pueden no responder igual.
- El arrastre en vivo espera un instante a que la app agarre (como mantener
  el dedo puesto); algunas apps pueden tratar los gestos de accesibilidad de
  forma distinta a un dedo real.
- El teclado escribe en el campo enfocado vía accesibilidad; algunos campos
  (contraseñas, ciertas apps) pueden rechazarlo y el panel avisa.
- La latencia depende de tu Wi-Fi. Con el punto de acceso del iPhone debería
  funcionar, pero la vía segura es la misma Wi-Fi.
- La guía por marca cubre las rutas habituales de cada fabricante; no está
  verificada en todos los modelos y versiones.
- En PC: el `.exe` no está firmado todavía (SmartScreen avisa la primera
  vez), la pantalla de bloqueo y los avisos UAC no se pueden controlar, y
  algunos juegos con anti-cheat pueden ignorar la entrada sintética. Ver
  [pc/README.md](pc/README.md#limitaciones-honestas).

## Compilar desde el código

Requisitos: JDK 17, Android SDK (platform `android-34`, build-tools
`34.0.0`), Node y Python 3 para los tests. Sin Gradle: `aapt2 + javac + d8 +
zipalign + apksigner`. La única dependencia, ZXing core, no se versiona en
el repo: `build.sh` la descarga de Maven Central y verifica su SHA-256.

```bash
./test/run_tests.sh   # servidor, suavizado, arrastre, dispositivo/asistente y panel
./build.sh            # genera AnyTouch-Remote-v5.apk en esta carpeta
```

Puedes apuntar a tu toolchain con `JAVA_HOME` y `ANDROID_SDK`/`ANDROID_HOME`,
y la salida con `OUT_APK`.

Para PC (Go 1.23+):

```bash
cd pc && ./build.sh   # tests Go + panel + exe Windows + zip en pc/dist/
```

### Firma

Si no hay keystore + `signing.properties`, el script genera una clave local
de desarrollo y avisa. Un APK firmado con otra clave no se puede instalar
encima de una versión anterior sin desinstalar, así que para publicar
actualizaciones conserva siempre tu keystore de release (nunca lo subas al
repo: ya está en `.gitignore`).

El workflow de GitHub Actions prueba y compila Android y PC en cada push/PR
y, en tags `v*`, publica una Release con el APK y el zip de PC. **Ese APK de
CI se firma con una clave de desarrollo generada en CI**, no con una clave
personal de release: sirve para probar, pero no para actualizar encima de
una instalación firmada con otra clave sin desinstalar antes. **El `.exe` de
PC no está firmado**, así que SmartScreen avisará la primera vez
(«Más información» → «Ejecutar de todas formas»).

## Roadmap

- [ ] Scroll suave con inercia y zoom con dos dedos
- [ ] Copiar y pegar entre el iPhone y la tablet
- [ ] Botones rápidos (captura, brillo, bloquear, apps favoritas)
- [ ] Teclado en vivo en Android, letra a letra (en PC ya lo es)
- [ ] Firmar el `.exe` de PC para quitar el aviso de SmartScreen

## Contribuir

Los informes de dispositivos reales son oro: marca, modelo, versión de
Android y la ruta exacta de los ajustes. Lee
[CONTRIBUTING.md](CONTRIBUTING.md) y el
[código de conducta](CODE_OF_CONDUCT.md).

## English

AnyTouch Remote turns your iPhone into a touchpad, keyboard and media remote
for an Android tablet or a Windows PC (see [pc/README.md](pc/README.md);
the PC build is a portable unsigned `.exe` with a live, letter-by-letter
keyboard, so SmartScreen warns on first run). On Android, install the APK
on the tablet, open it, and follow the
one-time guided setup (the app detects your device brand and shows the exact
menus: restricted settings on Android 13+, accessibility, and display over
other apps — Android does not let sideloaded apps enable these by themselves).
Then scan the QR code with your iPhone camera, enter the 6-digit PIN in
Safari, and control the tablet over your local Wi-Fi: smooth cursor, live
drag, typing, media keys. No cloud, no accounts, no analytics. Stopping or
force-closing the app turns everything off; it only runs again when you open
it. Build with `./build.sh` (JDK 17 + Android SDK 34; the ZXing dependency is
downloaded from Maven Central and hash-verified), test with
`./test/run_tests.sh`; build the PC version with `cd pc && ./build.sh`.
CI/release APKs are development-signed and the PC exe is unsigned; see
[Firma](#firma).

## Licencia

[MIT](LICENSE). Componentes de terceros: ver [THIRD_PARTY.md](THIRD_PARTY.md).
