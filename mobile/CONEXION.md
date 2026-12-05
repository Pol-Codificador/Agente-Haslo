# Conexión móvil integrada en Haslo

## Uso

1. Abre Haslo en Windows y entra en **Conexiones → Haslo Móvil**.
2. Pulsa **Iniciar conexión**. Haslo inicia cloudflared sin ventana y espera que el túnel esté conectado.
3. En Android, pulsa **Vincular mi PC · Escanear QR** desde el chat o abre **Conexión → Escanear QR de mi PC**. No necesitas una PC previamente vinculada.
4. Autoriza la cámara y apunta al QR de Windows. El enlace se usa dentro de Android, sin abrir un navegador.
5. Para otro teléfono o si venció el código, pulsa **Renovar QR**. Cada código dura cinco minutos y sirve una sola vez.

La PC y ambos clientes necesitan Internet. El backend continúa escuchando en localhost: no hace falta abrir puertos del router, configurar Tailscale ni cambiar HASLO_BIND_HOST. La URL cambia al reiniciar el túnel; se actualiza escaneando un QR nuevo. Los Quick Tunnels no garantizan disponibilidad ni son un servicio de producción permanente.

## Desconexión

- **Windows → Desconectar:** cierra el túnel para todos los teléfonos e invalida códigos pendientes. Conserva la lista de dispositivos.
- **Windows → Revocar acceso:** elimina la credencial del teléfono seleccionado. Tendrá que vincularse de nuevo.
- **Android → Desconectar y desvincular:** intenta revocar su propio token en la PC y elimina la sesión local. Si no hay red, indica que se puede revocar desde Windows.
- **X de Windows / Apagar Haslo:** muestra una confirmación indicando que cerrar apagará el servidor y desconectará los teléfonos.

## Protección

El QR contiene la URL HTTPS y un código temporal; nunca la clave API. El teléfono recibe un token aleatorio que se almacena como hash SHA-256 en la PC y cifrado con Android Keystore en Android. Los ajustes sensibles del escritorio y la administración de dispositivos requieren acceso local. El teléfono puede usar las capacidades existentes de chats, archivos, automatizaciones, capturas y herramientas de la PC mediante su token. No comparte acceso por conocer únicamente la URL.

## Verificación sin generar APK

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd mobile
.\gradlew.bat testDebugUnitTest validateSigningRelease signingReport
```

La firma release usa el certificado proporcionado por el equipo. La versión queda en 1.0.1 (versionCode 2). Para actualizar una instalación deben coincidir el package `pe.edu.unsa.haslo` y el certificado; una instalación debug firmada en otra PC puede necesitar reinstalación. No se cambia ni regenera la firma recibida.

Prueba del escritorio y backend:

```powershell
.\.venv\Scripts\python.exe -m unittest discover -s tests -q
ctest --test-dir build/haslo --output-on-failure
.\.venv\Scripts\python.exe desktop/smoke_mobile_tunnel.py
```

La última prueba abre un túnel real con datos temporales, comprueba autenticación, revocación y aislamiento de ajustes, y lo cierra al terminar. No imprime URLs, códigos ni tokens. La cámara, la instalación y la conexión desde un teléfono físico requieren verificación en dispositivo.

## Chats y dictado

Los clientes comparten historial y adjuntos. La sincronización ocurre mientras la app está abierta, sin pedir otra respuesta al agente. El micrófono transcribe al borrador: el usuario debe pulsar Enviar. Las imágenes se abren en un visor en memoria; no se guardan automáticamente.
