# wddashboard para Android

Lanzador flotante y dashboard para Android sincronizado con WebDAV: enlaces,
notas y mensajes guardados en el servidor WebDAV que configure el usuario,
con burbuja flotante, navegador interno y acceso rápido a aplicaciones y
contactos.

## Cómo funciona

- Aplicación Kotlin con Jetpack Compose (Material 3), un solo módulo `app`.
- Los datos se sincronizan con el servidor WebDAV elegido por el usuario
  (OkHttp); las imágenes e iconos se cargan con Coil, con caché en memoria
  y en disco y sin fundido cruzado, para que la cuadrícula responda al
  instante también en dispositivos antiguos.
- El favicon de un enlace se pide directamente al sitio enlazado
  (`/favicon.ico`), sin pasar por servicios de terceros.

## Privacidad

- Sin telemetría, sin analítica, sin informes de fallos a terceros, sin
  comprobación de actualizaciones, sin configuración remota y sin servidor
  del desarrollador: no hay Firebase ni servicios de Google en la APK.
- La aplicación solo se conecta a lo que el usuario selecciona o abre: su
  servidor WebDAV configurado y las URL de sus enlaces.
- Copia de seguridad de Android desactivada (`allowBackup=false`), para que
  ajustes, historial y contraseñas no suban a la nube de Google.
- El registro de diagnóstico local está desactivado por defecto y solo se
  activa si el usuario lo enciende en los ajustes; nunca sale del teléfono.

## Compilación y publicación

- GitHub Actions (`.github/workflows/android-apk.yml`) compila la APK de
  publicación en cada push a `main`, con minificación y reducción de
  recursos (R8) y compresión de PNG.
- Al lanzar el workflow a mano o al subir una etiqueta `v*`, además publica
  la APK en una GitHub Release con la etiqueta de la versión
  (`v<versionName>`), actualizándola si ya existe.
- Firma: si existe `my-upload-key.jks` (o la ruta de `KEYSTORE_PATH`) se usa
  esa clave con las contraseñas de las variables de entorno; si no, la APK
  se firma con la clave de depuración, por lo que al cambiar de firma puede
  hacer falta desinstalar la versión anterior antes de instalar.

Versión actual: 1.1.

— Ángel
