# AnyTouch Remote — Android + PC

Primera versión pública conjunta de **AnyTouch Remote**: usa tu iPhone como
touchpad, teclado y mando multimedia de tu **tablet Android** o de tu
**PC Windows**, todo en tu red local, sin nube ni cuentas. En el iPhone no
se instala nada: escaneas el QR, escribes el PIN en Safari y a controlar.

## Android (v5)

- **Guía según tu dispositivo**: la app detecta marca y modelo
  (Xiaomi/Redmi/POCO, Samsung, Pixel, OnePlus/OPPO/realme, Huawei/HONOR,
  Motorola y genérico) y la primera vez te guía paso a paso con los menús
  exactos de tu fabricante: ajustes restringidos (Android 13+),
  accesibilidad y cursor. Si ya está todo concedido, directo al QR.
- Cursor fluido, **arrastre en vivo**, teclado, multimedia, QR + PIN,
  español e inglés, arranque al abrir la app y apagado total al pararla o
  forzar su cierre.

**Instalación:** descarga el APK de esta release, instálalo en la tablet,
ábrelo y sigue el asistente si aparece.

> Nota de firma: instala siempre APKs firmados con la misma clave para
> actualizar encima sin desinstalar. Los artefactos de CI usan firma de
> desarrollo y no sirven para actualizar una instalación de release.

## PC Windows (v1)

- **Ratón real de Windows** con arrastre en vivo, clic derecho, scroll con
  dos dedos y multimedia.
- **Teclado en vivo**: cada carácter aparece al momento en el PC, sin botón
  «Enviar»; autocorrector, dictado, acentos y emoji, más atajos (Esc,
  flechas, copiar/pegar, Alt+Tab, tecla Windows).
- Portable: un solo `.exe`, sin instalador ni administrador. Al abrirlo
  arranca solo; al salir o cerrar su ventana se apaga todo.

**Instalación:** descarga el zip de PC de esta release, descomprímelo y abre
`AnyTouch-Remote-PC.exe`. PC e iPhone en la misma Wi-Fi, escanea el QR y
escribe el PIN.

> Aviso de SmartScreen: el `.exe` aún no está firmado, así que Windows
> avisará la primera vez («Windows protegió tu PC»). Si lo descargaste de
> este repositorio, pulsa «Más información» → «Ejecutar de todas formas», y
> permite la red privada si el firewall pregunta.

## Privacidad

Solo red local en ambas versiones: sin nube, sin cuentas y sin analítica.
El QR nunca contiene el PIN. No lo uses en redes públicas o compartidas.
