# Registrar Negovia para usar Google Drive

Lo hace **una sola vez** quien publica la app, con su cuenta de Google. No hay claves que copiar en el código: Google reconoce la app por su nombre de paquete y su certificado.

1. Entra en [Google Cloud Console](https://console.cloud.google.com/) y crea un proyecto, por ejemplo «Negovia».
2. En **APIs y servicios › Biblioteca**, busca **Google Drive API** y actívala.
3. En **Google Auth Platform › Branding**, escribe el nombre de la app y tu correo de contacto.
4. En **Audience**, elige **External** y luego **Publish app**. Si queda en «Testing», Google corta el permiso a los 7 días.
5. En **Data Access**, agrega el permiso `https://www.googleapis.com/auth/drive.file`. Solo da acceso a los archivos que crea la app.
6. En **Clients › Create client**, elige **Android** y escribe:
   - Nombre del paquete: `com.negovia.app`
   - Huella SHA-1: `C7:EB:E1:7B:74:50:CE:67:75:4E:28:4C:11:3B:85:78:DD:83:DE:F9`
7. Espera unos minutos y toca **Conectar con Google Drive** en la app.

La huella corresponde al certificado de las publicaciones oficiales de este repositorio. Si compilas con otro certificado, usa la suya.
