# Guía de uso de Negovia

Todas las capturas son de la app, con un negocio y clientes ficticios. Los nombres en **negrita** son los que verás en la pantalla.

**Contenido**

1. [Instalar y empezar](#1-instalar-y-empezar)
2. [Inicio](#2-inicio)
3. [Registrar ingresos y gastos](#3-registrar-ingresos-y-gastos)
4. [Movimientos](#4-movimientos)
5. [Clientes](#5-clientes)
6. [Crear facturas y cotizaciones](#6-crear-facturas-y-cotizaciones)
7. [Trabajar con una cotización](#7-trabajar-con-una-cotización)
8. [Trabajar con una factura](#8-trabajar-con-una-factura)
9. [Enviar por WhatsApp o correo](#9-enviar-por-whatsapp-o-correo)
10. [Cobrar y dar el recibo](#10-cobrar-y-dar-el-recibo)
11. [Buscar y escanear](#11-buscar-y-escanear)
12. [Reportes](#12-reportes)
13. [Datos de la empresa y logo](#13-datos-de-la-empresa-y-logo)
14. [Facturación, NCF y diseño del PDF](#14-facturación-ncf-y-diseño-del-pdf)
15. [Listas: categorías, productos, métodos y cuentas](#15-listas-categorías-productos-métodos-y-cuentas)
16. [Impresoras](#16-impresoras)
17. [Mensajes, idioma, tema y bloqueo](#17-mensajes-idioma-tema-y-bloqueo)
18. [Copias de seguridad y Google Drive](#18-copias-de-seguridad-y-google-drive)
19. [Actualizaciones](#19-actualizaciones)
20. [Tablet](#20-tablet)
21. [Preguntas frecuentes](#21-preguntas-frecuentes)

---

## 1. Instalar y empezar

1. Descarga el archivo `Negovia-….apk` desde [Publicaciones](../../../releases/latest) y ábrelo.
2. Si Android lo pide, permite instalar aplicaciones desde el navegador o el gestor de archivos que usaste.
3. Al abrir la app, escribe el nombre de tu negocio. Ese nombre sale en tus documentos.
4. Toca **Completar los demás datos** para poner RNC, teléfono y logo, o **Hacerlo después**.

Necesita Android 8.0 o más nuevo. Funciona sin internet: solo Google Drive, las actualizaciones y las impresoras WiFi usan la red.

## 2. Inicio

<img src="img/inicio.png" width="280" alt="Pantalla de inicio">

- El balance del mes es lo que entró menos lo que salió. Las flechas cambian de mes; al tocar el nombre del mes eliges otro.
- **Por semana** compara ingresos y gastos. **Reportes** abre el detalle.
- **Por cobrar** suma las facturas pendientes y avisa cuántas están vencidas. Tócalo para verlas.
- **Últimos movimientos** muestra lo más reciente del mes; **Ver todos** abre la lista completa.
- Si manejas dólares aparece un botón para cambiar de moneda. RD$ y US$ nunca se suman entre sí.

## 3. Registrar ingresos y gastos

<img src="img/registrar.png" width="280" alt="Registrar un gasto">

1. Toca **Registrar** y elige **Gasto** o **Ingreso**.
2. Escribe el monto y elige la categoría. **+ Nueva** crea una sin salir de la pantalla.
3. Completa descripción, fecha y método de pago. Puedes agregar fotos del recibo.
4. Toca **Guardar gasto** o **Guardar ingreso**.

Las facturas que cobras se registran solas como ingreso. No las anotes otra vez aquí.

## 4. Movimientos

<img src="img/movimientos.png" width="280" alt="Lista de movimientos">

Desde **Inicio › Ver todos** puedes buscar por descripción o monto y filtrar por tipo, período y categoría. Toca un movimiento para editarlo o eliminarlo. Al eliminar tienes unos segundos para **Deshacer**.

Un ingreso que viene de un cobro solo se quita anulando el cobro en su factura.

## 5. Clientes

<img src="img/clientes.png" width="280" alt="Lista de clientes"> <img src="img/cliente.png" width="280" alt="Detalle de un cliente">

- **Agregar** crea un cliente. El RNC o la cédula hace falta para facturas de crédito fiscal.
- **Idioma de sus documentos** define si sus PDF y mensajes salen en español o en inglés, sin importar el idioma de tu app.
- **Cliente ocasional** ya viene creado para vender sin pedir datos. Puedes cambiarle el nombre, pero no eliminarlo.
- La lista dice cuánto debe cada uno. Al abrirlo ves su historial y puedes crearle un documento.

## 6. Crear facturas y cotizaciones

<img src="img/editor.png" width="280" alt="Editor de documentos">

1. En **Documentos** toca **Crear** y elige **Factura** o **Cotización**.
2. Viene puesto **Cliente ocasional**. Toca **Cambiar** para elegir o crear otro. Los comprobantes que exigen RNC (como el B01, o el B02 desde RD$ 250,000) necesitan un cliente identificado.
3. Agrega productos o servicios de tu catálogo, o escribe uno nuevo. Cada línea tiene cantidad, precio, descuento e ITBIS (18 %, 16 % o exento).
4. Ajusta fechas, descuento general, notas e idioma del documento. Apaga **Con fecha de vencimiento** si la factura no debe vencer: el PDF y el mensaje dejan de mencionarla.
5. Toca **Emitir y enviar**.

El borrador se guarda solo mientras escribes: si cierras la app, sigue en **Documentos**. El número se asigna al emitir.

## 7. Trabajar con una cotización

<img src="img/cotizacion.png" width="280" alt="Cotización enviada"> <img src="img/firmar.png" width="280" alt="Firma del cliente">

- **Firmar con el cliente**: el cliente firma con el dedo y la cotización queda aceptada.
- **Marcar como aceptada** o **Marcar como rechazada**: si te respondió por otro medio.
- **Convertir en factura**: con la cotización aceptada, crea la factura ya emitida y **pendiente de cobro**. Las dos quedan vinculadas.
- **Editar** conserva el número. Si estaba firmada, la firma se quita porque el contenido cambió.
- **Duplicar** hace una nueva con los mismos datos.

## 8. Trabajar con una factura

<img src="img/factura.png" width="280" alt="Detalle de una factura">

| Estado | Qué significa |
|---|---|
| Pendiente | Emitida, sin cobrar |
| Pago parcial | Cobraste una parte |
| Pagada | Saldo en cero |
| Vencida | Pasó la fecha y aún tiene saldo |
| Anulada | Conserva su número, ya no cuenta |

- **Editar** cambia una factura emitida y conserva su número. El total no puede quedar por debajo de lo cobrado.
- Una factura **con NCF** no se edita: se corrige con **Hacer nota de crédito**.
- **Anular** (menú **⋮**) conserva el número y el historial. Exige anular antes sus cobros.
- **Eliminar** aparece en el menú **⋮** cuando el documento ya está anulado, y lo quita del registro para siempre. Su número no se vuelve a usar. Un documento **con NCF** se queda anulado: no se elimina.

<img src="img/eliminar.png" width="280" alt="Eliminar una factura anulada">

## 9. Enviar por WhatsApp o correo

<img src="img/enviar.png" width="280" alt="Enviar una factura"> <img src="img/pdf.png" width="280" alt="Factura en PDF">

1. En el documento toca **Ver y enviar** y revisa el PDF.
2. Elige **WhatsApp** o **Correo**, y corrige el mensaje si quieres.
3. Toca **Abrir en WhatsApp** o **Abrir en el correo**. El PDF va adjunto; el envío final lo haces tú allí.
4. Al volver, confirma si lo enviaste para marcarlo como enviado.

También puedes compartir con otra aplicación, guardar el PDF en el teléfono o imprimirlo. **Idioma del PDF y del mensaje** crea una copia en el otro idioma con el mismo número.

## 10. Cobrar y dar el recibo

<img src="img/cobro.png" width="280" alt="Registrar un cobro"> <img src="img/recibo.png" width="280" alt="Recibo de pago">

1. En la factura toca **Registrar cobro**.
2. Escribe lo recibido. Si es menos que el saldo, se guarda como pago parcial.
3. Elige método, fecha y referencia, y guarda.
4. La app registra el ingreso y crea el recibo con su código de barras.

El recibo sale en 58 mm, 80 mm, carta o etiqueta. Puedes imprimirlo o compartirlo como PDF o imagen. Para corregir un cobro, usa **Anular cobro** en la factura: el ingreso se quita y el saldo vuelve.

## 11. Buscar y escanear

<img src="img/documentos.png" width="280" alt="Lista de documentos">

**Documentos** busca por cliente, número o NCF, y filtra por tipo, estado o **Por cobrar**. El ícono de escanear lee el código de barras de un recibo y lo abre. También puedes escribir el número.

## 12. Reportes

<img src="img/reportes.png" width="280" alt="Reporte mensual">

- Abre con el **mes en curso**. Arriba cambias a **Semana**, **Año** o **Fechas**, y con las flechas pasas de un período a otro.
- Muestra ingresos, gastos, balance, categorías e ITBIS facturado.
- **Imprimir** usa cualquier impresora de Android, **Emitir PDF** crea el archivo para compartir y **Exportar CSV** sirve para Excel.

## 13. Datos de la empresa y logo

<img src="img/empresa.png" width="280" alt="Datos de la empresa">

En **Configuración › Editar datos de la empresa**. Toca **Cargar logo** (PNG, JPG o WebP, hasta 5 MB), recórtalo y guarda. Los cambios se aplican a documentos nuevos: los emitidos conservan los datos y el logo que tenían.

## 14. Facturación, NCF y diseño del PDF

<img src="img/facturacion.png" width="280" alt="Facturación y diseño del PDF">

- Próximo número de facturas, cotizaciones y notas de crédito.
- ITBIS por defecto, si las facturas nuevas llevan vencimiento, días para pagar, días de validez de las cotizaciones, notas y condiciones.
- Color de facturas y de cotizaciones, incluso tomado de tu logo.
- **Comprobantes**: elige **Ninguno** o **NCF**. Con NCF, agrega las secuencias que te autorizó la DGII (tipo, desde, hasta y vencimiento). La app no inventa comprobantes, y bloquea los vencidos o agotados.

La factura electrónica (e-CF) aparece desactivada porque requiere un proveedor autorizado. Confirma con tu contador qué comprobante te corresponde.

## 15. Listas: categorías, productos, métodos y cuentas

<img src="img/categorias.png" width="280" alt="Categorías"> <img src="img/productos.png" width="280" alt="Productos y servicios">

- **Categorías**: nombre, color, ícono y orden. Si una está en uso, al eliminarla mueves sus movimientos a otra o la archivas. **Otros** no se elimina.
- **Productos y servicios**: tu catálogo con precio e ITBIS.
- **Métodos de pago**: agrega, cambia o quita los que uses.
- **Cuentas para cobrar**: las que marques salen en tus facturas.

## 16. Impresoras

<img src="img/impresora.png" width="280" alt="Impresora de recibos">

| Impresora | Cómo se conecta |
|---|---|
| Térmica de rollo 58 u 80 mm (ESC/POS) | Bluetooth o WiFi |
| Etiquetas adhesivas o stickers (TSPL) | Bluetooth o WiFi |
| Hoja carta, WiFi o USB | Servicio de impresión de Android |

1. En **Configuración › Impresora de recibos** elige **Bluetooth** o **WiFi o red**.
2. Bluetooth: vincúlala primero en los ajustes del teléfono y tócala en la lista. WiFi: usa **Buscar en la red** o escribe su dirección IP.
3. Elige **Recibos** o **Etiquetas**, y el tamaño si es etiqueta.
4. Toca **Imprimir prueba**.

## 17. Mensajes, idioma, tema y bloqueo

<img src="img/config.png" width="280" alt="Configuración"> <img src="img/mensajes.png" width="280" alt="Mensajes"> <img src="img/oscuro.png" width="280" alt="Tema oscuro">

- **Mensajes de WhatsApp y correo**: edita el texto por tipo de documento e idioma. `{cliente}`, `{numero}`, `{total}` y `{vencimiento}` se reemplazan solos.
- **Idioma**: español, inglés o automático.
- **Moneda**: peso dominicano o dólar como moneda principal. Cada documento o movimiento puede usar la otra.
- **Tema**: claro, oscuro o automático.
- **Bloqueo con huella**: también acepta el PIN del teléfono.

## 18. Copias de seguridad y Google Drive

<img src="img/respaldo.png" width="280" alt="Copia de seguridad">

La copia va cifrada con una contraseña que eliges tú. **Sin esa contraseña nadie puede abrirla**: guárdala en un lugar seguro.

**En un archivo.** Escribe la contraseña y toca **Guardar copia**. Para recuperarla, en **Restaurar una copia** elige el archivo.

**En Google Drive.**

1. Toca **Conectar con Google Drive** y elige tu cuenta.
2. Crea la contraseña de las copias.
3. **Respaldar ahora** sube una copia en el momento.
4. Activa **Copia automática** y elige cada cuánto: 12 horas, día, 3 días, semana, 15 días o mes. Puedes limitarla a WiFi.
5. **Restaurar la más reciente** recupera la última; **Ver todas las copias de Drive** te deja escoger otra.

Se conservan las 10 más recientes. Negovia solo ve los archivos que ella crea en tu Drive.

> Si aparece «Esta versión de la app aún no está registrada en Google Cloud», falta el registro que hace una sola vez quien publica la app: [cómo registrarla](GOOGLE_DRIVE.md).

## 19. Actualizaciones

<img src="img/actualizaciones.png" width="280" alt="Actualizaciones">

- Con **Buscar automáticamente**, la app revisa una vez al día y te avisa con una notificación y un aviso en Inicio.
- **Buscar actualización** lo hace en el momento.
- **Descargar e instalar** baja la versión nueva, comprueba que lleve el certificado de Negovia y abre el instalador de Android. Tus datos se conservan.

## 20. Tablet

<img src="img/tablet-amplia.png" width="640" alt="Vista amplia">

<img src="img/tablet-compacta.png" width="420" alt="Vista compacta">

En pantallas grandes el menú pasa al lado izquierdo, Inicio usa dos paneles y las listas usan varias columnas. En **Configuración › Vista en tablet** eliges:

- **Automática**: compacta en tablets pequeñas y amplia en las grandes.
- **Compacta**: menú de solo íconos y más contenido a la vista.
- **Amplia**: menú con nombres y más espacio.

## 21. Preguntas frecuentes

**¿La app corrige la ortografía?** Las sugerencias las da el teclado de tu teléfono. En descripciones, notas y mensajes también corrige solo; en nombres y códigos únicamente sugiere.

**¿Una factura emitida cuenta como ingreso?** No, hasta que registras el cobro.

**¿Puedo cambiar de teléfono?** Sí. Haz una copia, instala Negovia en el nuevo y restáurala. La impresora, el bloqueo y la conexión con Drive se configuran otra vez.

**¿Alguien más ve mis datos?** Se guardan en tu teléfono. Salen solo cuando tú compartes un documento o activas la copia en tu propio Google Drive.

**¿Qué pasa si desinstalo la app?** Se borran los datos del teléfono. Haz una copia antes.
