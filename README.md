<div align="center">

<img src="assets/haslo-symbol.png" alt="Logo de Haslo" width="220">

# Haslo

**Tu computadora y tus proyectos, conectados con tu app móvil.**

C++20 · Qt · Python · Kotlin · Jetpack Compose

</div>

## Qué hace

Haslo combina una aplicación nativa de Windows con una app Android. Ambas trabajan sobre el mismo backend y el mismo historial: no se prepara una respuesta distinta para el teléfono.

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

## Arquitectura

```mermaid
flowchart LR
    PC[Haslo Windows · Qt] -->|localhost| API[Python · FastAPI]
    Android[Haslo Android · Compose] -->|HTTPS + token| Tunnel[Enlace temporal]
    Tunnel --> API
    API --> DB[(SQLite · chats, proyectos y avisos)]
    API --> AI[Gemini / GLM]
    API --> Tools[Herramientas de Windows]
    API --> Education[Google / DUTIC]
```

El escritorio sigue MVC: vista Qt, controlador de intenciones y adaptador HTTP. Android separa vistas Compose, controlador y modelos de transporte/persistencia. Ambos consultan la misma base de datos; la sincronización usa espera HTTP de cambios y funciona con el túnel temporal.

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

## Android

El proyecto utiliza `pe.edu.unsa.haslo`. La compilación release conserva la firma proporcionada por el equipo. Para actualizar una instalación deben coincidir el identificador y el certificado, y utilizarse un versionCode adecuado.

Las pruebas de código no generan un APK:

```powershell
cd mobile
.\gradlew.bat testDebugUnitTest validateSigningRelease
```

Genera un APK únicamente cuando se decida distribuir una versión:

```powershell
.\gradlew.bat assembleRelease
```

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

La configuración, bases de datos, sesiones y artefactos generados permanecen fuera de Git. El certificado de distribución Android debe custodiarse como un secreto; su coincidencia con una app instalada requiere verificación del certificado existente.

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
