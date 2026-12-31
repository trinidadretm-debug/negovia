<p align="center"><img src="docs/img/icono.png" width="112" alt="Ícono de Negovia"></p>

<h1 align="center">Negovia</h1>

<p align="center">Ingresos, gastos, cotizaciones, facturas y recibos para pequeños negocios de República Dominicana.<br>Android nativo, en español e inglés, y funciona sin internet.</p>

<p align="center"><a href="../../releases/latest"><b>Descargar el APK</b></a> · <a href="docs/GUIA.md"><b>Guía de uso</b></a></p>

<p align="center">
  <img src="docs/img/inicio.png" width="200" alt="Inicio">
  <img src="docs/img/editor.png" width="200" alt="Nueva factura">
  <img src="docs/img/enviar.png" width="200" alt="Enviar una factura">
  <img src="docs/img/recibo.png" width="200" alt="Recibo de pago">
</p>

## Qué hace

- **Ingresos y gastos** con categorías, fotos de recibos y balance del mes.
- **Cotizaciones** que el cliente firma en pantalla y se convierten en facturas pendientes de cobro.
- **Facturas** con ITBIS, descuentos, NCF, notas de crédito y vencimiento opcional.
- **PDF** con tu logo y tus colores, en español o inglés, para enviar por WhatsApp o correo.
- **Cobros y recibos** con código de barras, en 58 mm, 80 mm, carta o etiqueta.
- **Impresoras** térmicas y de etiquetas por Bluetooth o WiFi, y cualquier impresora de Android.
- **Reportes** por semana, mes o año, para imprimir, en PDF o CSV.
- **Copias cifradas** en un archivo o en tu Google Drive, a mano o automáticas.
- **Actualizaciones** desde este repositorio, con aviso dentro de la app.
- **Tablet**: menú lateral y varias columnas, en vista compacta o amplia.

La [guía de uso](docs/GUIA.md) explica cada función con capturas.

## Instalar

1. Descarga `Negovia-….apk` desde [Publicaciones](../../releases/latest) en un teléfono con Android 8.0 o más nuevo.
2. Ábrelo y permite la instalación si Android lo pide.

Huella SHA-256 del certificado de las publicaciones:

`A2:26:AF:D8:EB:6A:3A:6D:49:F3:1C:8A:5F:3B:FD:C5:AE:66:F9:32:C9:2F:E9:0E:44:85:38:28:EC:1D:8F:0B`

## Comprobantes fiscales

Negovia usa únicamente las secuencias NCF que tú registras, y no emite comprobantes electrónicos (e-CF). Confirma con la DGII o tu contador qué comprobantes debes usar.

## Permisos

| Permiso | Para qué |
|---|---|
| Internet y red | Impresoras WiFi, Google Drive y actualizaciones |
| Bluetooth | Impresoras de recibos |
| Cámara | Fotos de recibos y lector de códigos |
| Notificaciones | Avisar de versiones nuevas |
| Instalar paquetes | Abrir el instalador al actualizar |

Sin anuncios, sin analítica y sin cuentas propias.

## Compilar

Requiere JDK 17 o superior y el SDK de Android.

```sh
./gradlew assembleDebug testDebugUnitTest
```

Para firmar, crea `keystore/keystore.properties` con `file`, `alias` y `password`. Esa carpeta no se sube al repositorio. Google Drive necesita [un registro previo](docs/GOOGLE_DRIVE.md) con la huella del certificado, y las actualizaciones usan el repositorio indicado en `gradle.properties` (`negovia.updateRepo`).

Kotlin, Jetpack Compose, Room, Hilt, DataStore y WorkManager.
