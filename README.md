<div align="center">

<img src="assets/haslo-symbol.png" alt="Logo de Haslo" width="220">

# Haslo

**Tu computadora y tus proyectos, conectados con tu app móvil.**

C++20 · Qt · Python · Kotlin · Jetpack Compose

</div>

## Qué hace

Haslo combina una aplicación nativa de Windows con una app Android. Al vincularlas, puedes continuar los chats de tu PC desde el teléfono y ver sus respuestas, imágenes y avisos. Android también permite crear chats que se guardan solo en el teléfono y consultar Gemini directamente con una clave propia.

- Chats individuales con contexto, historial, títulos automáticos e importación de contexto.
- Proyectos que agrupan conversaciones y carpetas de trabajo.
- Sincronización de mensajes, proyectos y avisos mientras los clientes están abiertos y conectados.
- Conexión móvil mediante QR y enlace HTTPS temporal administrado desde Windows.
- Visor de imágenes en Android, con ampliación y desplazamiento, sin guardarlas en la galería.
- Dictado de voz a texto: el usuario revisa el borrador y pulsa Enviar.
- Markdown legible, listas, negritas, cursivas, subrayado compatible y bloques de código con Copiar.
- Respuestas sin nombre del modelo en el chat; se muestra la duración disponible.
- Varias claves de Gemini y GLM, comprobación, edición y cambio de proveedor según disponibilidad.
- Herramientas locales para archivos, terminal, documentos, navegador, capturas y monitores.
- Google Classroom, Drive y Calendar mediante OAuth, y calendario DUTIC mediante iCal.
- Memoria persistente, recordatorios y bandeja de avisos sincronizada.
- Temas claro y oscuro; menús y confirmaciones nativos en escritorio.
- Accesos a notas, recordatorios, archivos y monitores desde **Inicio**. Usa **Apagar Haslo** o la **X** para cerrar la app, el servidor y el enlace móvil.

## Arquitectura

```mermaid
flowchart LR
    PC[Haslo Windows · Qt] -->|localhost| API[Python · FastAPI]
    Android[Haslo Android · Compose] -->|HTTPS + token| Tunnel[Enlace temporal]
    Android --> Local[(Chats locales)]
    Android -->|Clave del teléfono| Gemini[Gemini API]
    Tunnel --> API
    API --> DB[(SQLite · chats, proyectos y avisos)]
    API --> AI[Gemini / GLM]
    API --> Tools[Herramientas de Windows]
    API --> Education[Google / DUTIC]
```

El escritorio sigue MVC con una vista Qt, un controlador y un adaptador HTTP. Android separa las vistas Compose, el controlador y los modos de conexión. Los chats de PC se guardan en el backend de Windows y se sincronizan por HTTP. Los chats locales de Android se guardan en el teléfono.

| Parte | Ubicación | Tecnología |
|---|---|---|
| Escritorio nativo | `desktop/` | C++20, Qt Widgets y Network |
| Backend | `agent_core/` | Python, FastAPI, SQLite |
| Android | `mobile/` | Kotlin, Compose, OkHttp |
| Emparejamiento | `agent_core/mobile_auth.py` | Código temporal y token |
| Conexión externa | `agent_core/mobile_tunnel.py` | cloudflared administrado por Haslo |
| Sincronización y vistas de imágenes | `agent_core/live_sync.py` | HTTP autenticado |
| Avisos | `agent_core/notifications.py` | Bandeja persistente |
| Compilación Windows | `build_haslo.ps1` | CMake, PyInstaller, despliegue Qt |

Consulta [la arquitectura Qt](desktop/README.md) y [la matriz académica](desktop/SILABO.md) para distinguir uso real y demostraciones de los temas del curso.

## Ejecutar y compilar Windows

Requisitos de desarrollo: Windows 10/11, Python 3.11, Qt 6 con MinGW, CMake y Ninja. La configuración incluida utiliza Qt en `C:\Qt\6.12.0\mingw_64`.

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt pyinstaller
.\build_haslo.ps1
.\iniciar_haslo.bat
```

El paquete limpio se genera en **`dist/Haslo-Mobile/`**. Distribuye la carpeta completa: el `.exe` necesita sus bibliotecas Qt y la subcarpeta `backend`. No incluye datos personales ni las claves configuradas en tu computadora.

El script obtiene el componente del túnel desde la publicación oficial y valida su SHA-256 antes de incluirlo. No se requiere instalarlo manualmente en el equipo del usuario.

Para desarrollo del backend:

```powershell
.\.venv\Scripts\python.exe -m agent_core.server
```

## Vincular Android

1. En Windows abre **Conexiones → Haslo Móvil → Iniciar conexión**.
2. En Android pulsa **Vincular mi PC → Escanear QR** o abre Conexión.
3. Escanea el QR dentro de la app; no se abre un navegador.
4. Abre la misma conversación desde cualquiera de los clientes para continuar.

El código es de un solo uso y dura cinco minutos. Renovar QR invalida el código anterior. Desconectar en Windows cierra el enlace; Revocar acceso elimina la credencial de un teléfono. Android puede desconectarse y borrar su sesión local.

La PC debe permanecer encendida. El enlace cambia al iniciar otro túnel. Los enlaces temporales no garantizan disponibilidad permanente. Consulta [la guía de conexión](mobile/CONEXION.md).

### Chats en Android

| Tipo de chat | Dónde se guarda | Qué pasa si la PC se desconecta |
|---|---|---|
| **En mi PC** | En Windows, con historial compartido | Puedes consultar el historial en caché. Con una clave Gemini móvil, los mensajes nuevos son temporales y se descartan al resincronizar el historial de la PC. |
| **Solo en mi móvil** | En Android | Puedes seguir usando Gemini con Internet y tu clave. El historial pertenece al teléfono. |

Agrega y verifica tu clave desde **Conectar una IA**. En modo automático, Haslo consulta los modelos disponibles para esa clave y puede probar otro si el primero falla.

## Android

La versión actual es **1.0.3** (`versionCode 4`) y el identificador es `pe.edu.unsa.haslo`. Una actualización requiere el mismo identificador y certificado de firma. El [certificado público de distribución](mobile/haslo-release-cert.pem) permite comprobar esa firma.

Las pruebas de código no generan un APK:

```powershell
cd mobile
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

Para generar el APK firmado, coloca el archivo privado del equipo en `mobile/app/haslo-release.jks` y configura `HASLO_KEYSTORE_PASS` y `HASLO_KEY_PASS` en tu entorno. Desde `mobile/` ejecuta:

```powershell
.\gradlew.bat :app:assembleRelease
```

El APK se genera en `mobile/app/build/outputs/apk/release/app-release.apk`. Consulta [la guía de compilación de Android](mobile/README.md).

La cámara, el teclado y la instalación deben verificarse también en un teléfono físico. Las credenciales del teléfono se cifran mediante Android Keystore; las imágenes del visor se mantienen en memoria.

## Configuración e integraciones

- **Claves API:** agrega una o más claves desde Configuración. Comprobar hace una consulta real y puede consumir cuota. La disponibilidad y los límites dependen del proveedor.
- **Google:** importa un cliente OAuth de escritorio, habilita las APIs necesarias y autoriza la cuenta desde Conexiones.
- **DUTIC:** pega la URL privada iCal en Conexiones. No publiques esa dirección.
- **Modelos:** el consumo reportado es uso acumulado; no representa una cuota restante garantizada.
- **Automatizaciones:** los avisos se guardan en una bandeja compartida y aparecen al sincronizar el cliente. No se promete entrega en segundo plano con Android cerrado.

## Privacidad y seguridad

El backend escucha en localhost por defecto. El túnel proporciona la entrada externa autenticada; las operaciones de administración sensibles siguen siendo locales. Conocer la URL no autoriza el acceso.

Los tokens de dispositivos se guardan como hashes en la PC y pueden revocarse. Las rutas de archivos se validan y los secretos se bloquean. La aplicación puede controlar la computadora: utiliza sus herramientas y confirmaciones de forma consciente.

La configuración personal, las bases de datos, las sesiones, la clave privada de firma y los archivos compilados permanecen fuera de Git. El repositorio incluye el certificado público de Android.

## Pruebas

```powershell
.\.venv\Scripts\python.exe -m unittest discover -s tests -q
ctest --test-dir build/haslo --output-on-failure
.\.venv\Scripts\python.exe desktop/smoke_backend.py dist/Haslo-Mobile/backend/HasloBackend.exe
.\.venv\Scripts\python.exe desktop/smoke_mobile_tunnel.py
```

La prueba de túnel crea una conexión real con datos temporales, verifica emparejamiento y aislamiento de administración, y la cierra al terminar. No imprime códigos ni tokens. Las pruebas automáticas no garantizan disponibilidad de servicios externos ni sustituyen la validación en dispositivos reales.

## Autoría

**Haslo** es la identidad de la aplicación. Los nombres de proveedores identifican servicios utilizados; no se presentan como creadores de Haslo.
