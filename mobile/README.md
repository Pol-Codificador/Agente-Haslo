# Haslo Móvil — Cliente Nativo Android (Kotlin + Jetpack Compose)

Aplicación nativa para Android (`pe.edu.unsa.haslo`) integrada al ecosistema **Haslo** (`HASLO-EXE`), diseñada con estética **chat-first estilo Google Gemini**, animaciones fluidas en Compose, **resplandor ambiental inferior personalizable a cualquier color**, acceso seguro a archivos de la laptop y arquitectura **MVC + Patrones de Diseño GoF** alineada con el curso de **Tecnología de Objetos (2026-B)** y las **Bases de la Feria de Proyectos 2026 (EPIS – UNSA)**.

---

## 1. Resumen de cambios realizados (para revisión de equipo / Codex)

### A. Capa móvil segura añadida al backend (`agent_core/` y `desktop_backend.py`)
Sin debilitar `require_local` ni romper ninguna de las pruebas existentes (`tests/test_local_access.py` y las demás suites siguen 100% intactas):

| Archivo | Cambio realizado |
| :--- | :--- |
| `agent_core/mobile_auth.py` *(nuevo)* | Emparejamiento de un solo uso por código/QR (`HSL-XXXXXX`, TTL 5 min), emisión de `Bearer Token` almacenado como hash SHA-256 en SQLite (`mobile_devices`), dependencia `require_local_or_mobile` y guardia global `app_access_guard`, más recepción de notas de voz nativas `POST /api/mobile/audio`. |
| `agent_core/mobile_files.py` *(nuevo)* | Proxy seguro de archivos de la laptop restringido a lista blanca (`generated_projects`, `Desktop`, `Documents`, `Downloads`), bloqueo estricto de secretos (`.env`, `.provider_keys.json`, `credentials.json`, `token.json`, `.key`, `.pem`, `.git`) y respaldo automático `.bak` antes de sobrescribir. |
| `agent_core/server.py` | Registra `mobile_auth_router` y `mobile_files_router`; sustituye la dependencia global por `app_access_guard` (manteniendo `Depends(require_local)` en rutas críticas como `/api/admin`, `/api/keys`, Telegram, sesión WhatsApp, `/api/mobile/pair/start` y `/system/shutdown`); permite `source="mobile"` en `POST /chat` y `HASLO_BIND_HOST` opcional en `__main__`. |
| `agent_core/chats.py` | Cambia la dependencia del router `/api/chats` a `require_local_or_mobile` para sincronizar proyectos e historial entre Qt Desktop y Android. |
| `desktop_backend.py` | Permite `HASLO_BIND_HOST` opcional (mantiene `127.0.0.1` por defecto si no se define). |
| `tests/test_mobile_api.py` *(nuevo)* | Pruebas unitarias de ciclo de emparejamiento, uso único de código, revocación de token, bloqueo de clientes no emparejados, CRUD de archivos con `.bak` y bloqueo de rutas/secretos. |

### B. App nativa Android (`mobile/`)
Construida en Kotlin 2 + Jetpack Compose + Material 3 + OkHttp + Kotlinx Serialization, sin WebView:

```text
mobile/
├── app/src/main/kotlin/pe/edu/unsa/haslo/
│   ├── MainActivity.kt                         # Composición, permisos de micrófono y file pickers
│   ├── domain/
│   │   └── HasloModels.kt                      # Entidades TDA inmutables, AppearanceSettings y presets de resplandor
│   ├── model/
│   │   ├── HasloBackendPort.kt                 # Puerto abstracto + AuditedBackendDecorator + HasloBackendFactory
│   │   ├── RemotePcBackendStrategy.kt          # Strategy + Adapter HTTP/JSON hacia FastAPI con Bearer Token
│   │   ├── OfflineCloudBackendStrategy.kt      # Strategy híbrida (caché local + respaldo opcional directo a Gemini)
│   │   ├── RemoteFileProxy.kt                  # Remote & Protection Proxy para archivos de la laptop
│   │   ├── LocalPreferencesStore.kt            # Persistencia local (sesión, caché offline, tema y color del resplandor)
│   │   └── VoiceNoteRecorder.kt                # Grabador nativo Android (.m4a) para notas de voz
│   ├── controller/
│   │   ├── HasloCommand.kt                     # Patrón Command para intenciones de la vista
│   │   └── HasloAppController.kt               # Controlador MVC + Observer (StateFlow) + selección dinámica de Strategy
│   └── ui/
│       ├── theme/
│       │   ├── Color.kt, Type.kt, Theme.kt     # Tema oscuro por defecto + modo claro + color de resplandor animado
│       └── view/
│           ├── AmbientGlowBackground.kt        # Resplandor radial inferior animado personalizable a cualquier color
│           ├── HasloRootScreen.kt              # TopBar con menú de 2 líneas, switch Chat | Automatizaciones y Drawer
│           ├── ChatView.kt                     # Chat-first estilo Gemini, barra flotante y botón '+' animado
│           ├── AutomationsView.kt              # Zona de automatizaciones (Watchdog + modos de trabajo PC)
│           ├── ToolsAndFilesViews.kt           # Bottom Sheet de herramientas (/api/tools/catalog) + Explorador/Editor PC
│           └── PcAndSettingsViews.kt           # Telemetría + Captura PC en vivo + Conexión + Selector HSV + Auditoría
└── app/src/test/kotlin/pe/edu/unsa/haslo/
    └── HasloArchitectureTest.kt                # Pruebas JUnit JVM (MVC, Strategy, Decorator, Proxy, Command)
```

---

## 2. Experiencia visual y funciones principales

1. **Chat-first estilo Google Gemini:** al abrir la app aparece el chat limpio con saludo animado, símbolo de Haslo y chips de acceso rápido.
2. **Barra inferior flotante y botón `+` animado:** el botón `+` rota 45° con animación spring y despliega acciones rápidas (*Herramientas*, *Archivos PC*, *Captura PC*, *Subir a PC*), acompañado de entrada de texto, grabación de **nota de voz nativa** y botón enviar animado.
3. **Zona de Automatizaciones junto al Chat:** selector segmentado superior **`Chat` | `Automatizaciones`** para programar alertas en el vigilante de la PC (`timer`, `battery`, `process`, `dutic`) y activar modos de entorno (*Estudio*, *Universidad*, *Concentración*, *Cine*).
4. **Menú de 2 líneas arriba a la izquierda:** abre el `ModalNavigationDrawer` con todas las secciones (*Chat, Automatizaciones, Herramientas, Archivos de la PC, Estado de la PC, Conexión, Resplandor y Tema*) y el historial sincronizado de chats.
5. **Tema oscuro agradable + Resplandor inferior personalizable:** la luz radial inferior del chat (por defecto azul Haslo) puede ajustarse a **cualquier color** (8 presets + sliders libres de Matiz HSV, Saturación e Intensidad) en *Resplandor y Tema*.
6. **Modo Híbrido cuando la laptop está apagada:** detecta desconexión automáticamente, cambia a `OfflineCloudBackendStrategy`, conserva caché local de chats y herramientas, y permite configurar una API Key opcional de Gemini para seguir conversando en la nube.

---

## 3. Contrato de API móvil (para integrar en Qt Desktop)

### Rutas nuevas en FastAPI

| Método | Ruta | Acceso | Propósito |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/mobile/pair/start` | Solo `require_local` (Qt) | Genera `{pair_code, expires_in, suggested_urls, qr_payload}` (TTL 5 min). |
| `GET` | `/api/mobile/pair/qr` | Solo `require_local` (Qt) | Devuelve PNG del QR vigente para mostrarlo en Qt. |
| `POST` | `/api/mobile/pair/complete` | Abierto con `pair_code` válido | Canjea `{pair_code, device_name}` por `{device_id, device_name, token, server_name}`. |
| `GET` | `/api/mobile/devices` | Local o móvil autenticado | Lista dispositivos vinculados (sin secretos). |
| `DELETE` | `/api/mobile/devices/{device_id}` | Local o móvil autenticado | Revoca el acceso del dispositivo. |
| `GET` | `/api/mobile/ping` | Local o móvil autenticado | Comprueba conectividad y estado de autenticación. |
| `POST` | `/api/mobile/audio` | Local o móvil autenticado | Multipart `audio` + `chat_id` opcional → procesa nota de voz con el agente. |
| `GET` | `/api/mobile/files/roots` | Local o móvil autenticado | Carpetas permitidas (`Proyectos Haslo`, `Escritorio`, `Documentos`, `Descargas`). |
| `GET` | `/api/mobile/files/list?path=...` | Local o móvil autenticado | Lista contenido de una carpeta permitida. |
| `GET` | `/api/mobile/files/download?path=...` | Local o móvil autenticado | Descarga segura de archivo (hasta 50 MB). |
| `GET` | `/api/mobile/files/read?path=...` | Local o móvil autenticado | Lee archivo UTF-8 (hasta 512 KB) para vista/edición. |
| `PUT` | `/api/mobile/files/content` | Local o móvil autenticado | Guarda texto UTF-8 creando respaldo `.bak` si existía. |
| `POST` | `/api/mobile/files/upload` | Local o móvil autenticado | Sube archivo (hasta 30 MB) a una carpeta permitida. |

### Rutas existentes reutilizadas por Android (con `Authorization: Bearer <token>`)
* `GET /api/chats/projects/catalog`, `POST /api/chats`, `GET /api/chats/{id}`, `DELETE /api/chats/{id}`
* `POST /chat` (con `"source": "mobile"`)
* `GET /api/tools/catalog`
* `GET /api/alerts`, `POST /api/alerts/create`, `DELETE /api/alerts/{id}`
* `GET /api/status`, `POST /api/monitor/capture`

### Integración sugerida en `desktop/` (Qt) para tu compañero / Codex
En la sección **Conexiones** de [desktop/view.cpp](file:///c:/Users/Pol/Desktop/Agente-UNSA/desktop/view.cpp):
1. Añadir un botón **"Vincular Haslo Móvil"** que llame a `POST /api/mobile/pair/start`.
2. Mostrar en pantalla el `pair_code` (`HSL-XXXXXX`), las `suggested_urls` (LAN/Tailscale) y opcionalmente la imagen de `GET /api/mobile/pair/qr`.
3. Mostrar la lista de `GET /api/mobile/devices` con acción **Revocar** (`DELETE /api/mobile/devices/{id}`).

---

## 4. Arquitectura MVC y Patrones GoF (Tecnología de Objetos 2026-B)

Complementa la matriz de [desktop/SILABO.md](file:///c:/Users/Pol/Desktop/Agente-UNSA/desktop/SILABO.md) aportando el enfoque JVM/Kotlin frente al cliente C++/Qt:

| Patrón / Concepto TO | Implementación verificable en `mobile/` |
| :--- | :--- |
| **MVC** | `domain/` + `model/` (Modelo), `ui/view/` (Vista Compose sin transporte), `controller/HasloAppController.kt` (Controlador). |
| **Strategy** | `HasloBackendPort` implementado por `RemotePcBackendStrategy` (PC encendida) y `OfflineCloudBackendStrategy` (caché/nube cuando PC está apagada). |
| **Decorator** | `AuditedBackendDecorator` envuelve cualquier estrategia para medir latencia y éxito/error, visible en tiempo real en *Resplandor y Tema*. |
| **Proxy (Remote + Protection)** | `RemoteFileProxy` valida conectividad, bloquea `.env`/claves/`..` y límites de tamaño antes de invocar transferencias a la laptop. |
| **Factory Method** | `HasloBackendFactory` construye y decora la estrategia de transporte adecuada. |
| **Command** | `HasloCommand` encapsula todas las acciones de la Vista hacia el Controlador (`SendPrompt`, `CaptureScreen`, `UpdateGlowColor`, etc.). |
| **Observer** | `StateFlow<HasloUiState>` notifica reactivamente los cambios de estado a las pantallas Compose. |
| **Adapter** | `RemotePcBackendStrategy` adapta los esquemas JSON heterogéneos de FastAPI a las entidades TDA inmutables del dominio Kotlin. |

```mermaid
classDiagram
    class HasloBackendPort {
        <<interface>>
    }
    HasloBackendPort <|.. RemotePcBackendStrategy
    HasloBackendPort <|.. OfflineCloudBackendStrategy
    HasloBackendPort <|.. AuditedBackendDecorator
    AuditedBackendDecorator o-- HasloBackendPort
    HasloAppController --> HasloBackendPort
    HasloAppController --> RemoteFileProxy
    HasloAppController --> HasloCacheSnapshot
    HasloRootScreen ..> HasloCommand
    HasloAppController ..> HasloCommand
```

---

## 5. Alineación con la Feria de Proyectos 2026 (EPIS – UNSA)

* **Paradigma OO y modelamiento funcional:** arquitectura heterogénea C++20/Qt (escritorio) + Python/FastAPI (núcleo) + Kotlin/Compose (Android), con pruebas unitarias automatizadas en las tres capas.
* **Usabilidad y métodos de entrada:** acceso inmediato al chat, comandos por **texto, voz y archivos**, retroalimentación visual y personalización ergonómica del tema/resplandor.
* **Responsabilidad social académica:** facilita a estudiantes UNSA organizar DUTIC, Classroom, Calendar y sus propios documentos de estudio incluso desde el celular.
* **Recordatorio de hitos de las bases:**
  * Entrega de artículo formato IEEE + diapositivas + documento adicional (máx. 3 archivos): **07 de diciembre de 2026, 23:59**.
  * Exposición virtual (Google Meet, video MP4 máx. 7 min + 10 min preguntas): **11 de diciembre de 2026, 10:00 am**.

---

## 6. Cómo compilar, probar y conectar con la laptop

### 1. Ejecutar el backend aceptando conexiones del celular (Wi-Fi LAN o Tailscale)
En PowerShell (en la raíz del repositorio):
```powershell
$env:HASLO_BIND_HOST = "0.0.0.0"
.\.venv\Scripts\python.exe -m agent_core.server
```
Generar un código de emparejamiento rápido desde PowerShell local (mientras se añade el botón en Qt):
```powershell
Invoke-RestMethod -Method Post -Uri "http://127.0.0.1:8000/api/mobile/pair/start"
```
Copia una de las `suggested_urls` (idealmente la IP `100.x.y.z` de Tailscale para uso fuera de casa, o tu IP `192.168.x.x` en el mismo Wi-Fi) y el `pair_code` (`HSL-XXXXXX`) en la pantalla **Conexión** de la app Android.

### 2. Compilar APK y correr pruebas de Android
```powershell
cd mobile
.\gradlew.bat testDebugUnitTest assembleDebug
```
El APK depurable se genera en:
`mobile\app\build\outputs\apk\debug\app-debug.apk`

### 3. Instalar en un teléfono físico por USB (o emulador)
```powershell
android install --apks=mobile\app\build\outputs\apk\debug\app-debug.apk
```

### 4. Verificar pruebas del backend Python
```powershell
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
```
