# AnyTouch Remote para PC (Windows)

Usa tu iPhone como **touchpad, teclado en vivo y mando multimedia** de tu PC
Windows. En el iPhone no se instala nada: escaneas un QR, escribes un PIN en
Safari y controlas el PC por tu red local. Sin nube, sin cuentas y sin
analítica.

> **English summary:** AnyTouch Remote for PC turns your iPhone into a
> touchpad, live keyboard and media remote for a Windows PC. Download the
> portable `.exe` from Releases, run it, scan the QR code with your iPhone
> camera, enter the PIN in Safari, and control the PC over your local Wi-Fi.
> No cloud, no accounts. The executable is not code-signed yet, so Windows
> SmartScreen warns on first run (see below).

## Qué hace

- **Touchpad con ratón real de Windows**: movimiento fluido, toque = clic,
  doble toque, clic derecho (toque con dos dedos o botón), scroll con dos
  dedos y **arrastre en vivo real** con el botón izquierdo mantenido.
- **Teclado en vivo**: cada carácter aparece al momento en el PC, sin botón
  «Enviar». Borrar e Intro también en vivo, y funcionan autocorrector,
  dictado, acentos y emoji. Atajos: Esc, flechas, Tab, copiar/cortar/pegar,
  seleccionar todo, deshacer, Alt+Tab y tecla Windows.
- **Multimedia**: play/pausa, anterior, siguiente, volumen y silencio, más
  atrás/adelante del navegador.
- **Arranque y apagado limpios**: al abrir el programa arranca solo y muestra
  QR, URL, PIN y estado; al salir o cerrar su ventana se apaga todo. Nada
  queda en segundo plano ni se autoarranca con Windows.
- **Portable**: un solo `.exe`, sin instalador y sin permisos de
  administrador.

## Instalación en Windows

1. Descarga el zip de PC desde
   [Releases](https://github.com/MiniDelTuzo/anytouch-remote/releases) y
   descomprímelo donde quieras.
2. Abre `AnyTouch-Remote-PC.exe`.
3. **Aviso de SmartScreen la primera vez:** el programa aún no está firmado
   con un certificado, así que Windows muestra «Windows protegió tu PC». Es
   el aviso habitual para programas nuevos sin firmar, no una detección de
   virus. Si lo descargaste de este repositorio, pulsa **«Más información» →
   «Ejecutar de todas formas»**.
4. **Firewall:** si Windows pregunta, permite el acceso en **redes privadas**
   (tu Wi-Fi de casa). No hace falta permitir redes públicas.
5. Conecta el iPhone a la **misma Wi-Fi** que el PC, escanea el QR con la
   cámara, escribe el PIN de 6 dígitos en Safari y a controlar.

El PIN cambia en cada arranque y nunca va dentro del QR.

## Uso

| Gesto / botón | Acción en el PC |
| --- | --- |
| 1 dedo arrastrando | Mueve el ratón |
| Toque corto | Clic izquierdo |
| Doble toque | Doble clic |
| Toque con 2 dedos o botón derecho | Clic derecho |
| Mantener, mover y soltar | Arrastrar en vivo (botón izquierdo mantenido) |
| 2 dedos arrastrando | Scroll vertical y horizontal |
| Teclado | Escribe en vivo en la ventana activa |
| Multimedia | Play/pausa, anterior, siguiente, volumen, silencio |

Para apagarlo todo: botón **Salir** en la página de control del PC o cerrar
la ventana del programa.

## Privacidad y seguridad

- Solo red local (puerto 8766): el servidor vive en tu PC; no hay nube,
  cuentas ni analítica, y nada sale a internet.
- El QR contiene solo la URL, **nunca el PIN**. El PIN se teclea en el panel
  y tras 5 fallos se cierra la conexión.
- La página de control (con el PIN y el botón Salir) solo se puede abrir
  desde el propio PC (`127.0.0.1`); el iPhone no puede ver el PIN ni parar
  el programa.
- HTTP sin cifrar dentro de tu Wi-Fi: no lo uses en redes públicas o
  compartidas.
- ¿Has encontrado un problema de seguridad? Lee
  [../SECURITY.md](../SECURITY.md) y repórtalo en privado.

## Limitaciones honestas

- El `.exe` **no está firmado** todavía: SmartScreen avisa la primera vez,
  como se explica arriba.
- La pantalla de bloqueo y los avisos de permisos de Windows (UAC) no se
  pueden controlar: es una protección del propio Windows.
- Algunos juegos con anti-cheat o ratón «raw» pueden ignorar la entrada
  sintética.
- La latencia depende de tu Wi-Fi; PC e iPhone deben estar en la misma red
  local (no funciona con datos móviles ni desde otra red).
- Windows 64 bits (amd64).

## Compilar desde el código

Requisitos: Go 1.23+ y Node para los tests del panel (Python 3 para el test
de extremo a extremo). La única dependencia,
[`github.com/skip2/go-qrcode`](https://github.com/skip2/go-qrcode), va
vendorizada en `vendor/` con su licencia.

```bash
cd pc
./build.sh   # vet + tests Go + test del panel + exe Windows + zip en pc/dist/
```

O a mano:

```bash
go test ./...
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags "-s -w" -o AnyTouch-Remote-PC.exe .
```

El workflow de GitHub Actions prueba y compila el PC en cada push/PR y, en
tags `v*`, adjunta el zip de PC a la Release junto al APK de Android. Ese
`.exe` de CI tampoco está firmado, así que SmartScreen avisará igual.

## Licencia

[MIT](../LICENSE). Componentes de terceros: ver
[../THIRD_PARTY.md](../THIRD_PARTY.md).
