# Haslo — migración Qt

Cliente nativo C++20, Qt Widgets y Qt Network.

## MVC

- `backend.h`: interfaz abstracta del servicio.
- `model.h`: adaptador HTTP asíncrono, restringido a localhost.
- `audit.h`: decorador de medición y fábrica del transporte.
- `view.h`: componentes visuales y señales de intención.
- `controller.h`: coordinación entre modelo y vista.
- `main.cpp`: composición y ciclo de vida.

## Funciones nativas

Cuatro menús: Inicio, Chats, Conexiones y Configuración.

- Árbol de proyectos y conversaciones persistentes; creación, renombrado y eliminación.
- Contexto por conversación, importación de contexto y preparación de resúmenes.
- Acceso a notas, recordatorios, archivos y monitores desde Inicio.
- Gestión nativa de claves: agregar, comprobar, editar, mostrar, copiar y eliminar.
- Haslo Móvil: túnel, QR, desconexión y revocación de teléfonos.
- Autorización de Google y calendario DUTIC.
- Memoria, automatizaciones, archivos generados y monitores.
- Modo claro y oscuro; último chat guardado.
- Confirmación al cerrar y al eliminar datos.

El backend existente continúa ejecutando las herramientas de Windows y las consultas de IA. Los identificadores históricos internos se conservan para mantener compatibilidad con los datos.

## Compilación y ejecución

Ejecutar desde PowerShell:

```powershell
.\build_haslo.ps1
.\dist\Haslo\Haslo.exe
```

La compilación requiere Qt 6.12 MinGW, CMake, Ninja, el entorno Python del proyecto, PyInstaller y las dependencias Node ya instaladas. Las rutas locales del compilador están configuradas en el script.

Distribuir **toda** la carpeta `dist/Haslo-Mobile`. El ejecutable principal necesita sus DLL y el subdirectorio `backend`. El backend empaquetado incluye Python y Node; no incluye claves, sesiones ni bases de datos personales. Algunas herramientas externas opcionales, como Git o un navegador, siguen dependiendo de su instalación en el equipo.

El backend empaquetado guarda datos nuevos en `%LOCALAPPDATA%/Haslo`. Al usar un backend de desarrollo ya iniciado, el cliente reutiliza sus datos. No se copian automáticamente las credenciales personales a una distribución.

## Verificación

```powershell
ctest --test-dir build/haslo --output-on-failure
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
.\.venv\Scripts\python.exe desktop/smoke_backend.py dist/Haslo-MobileBackend/HasloBackend.exe
```

Las pruebas nativas incluyen contratos, persistencia concurrente, transporte HTTP, rechazo de destinos remotos, navegación, aislamiento del controlador y auditoría. La prueba del backend empaquetado usa un directorio temporal, sin consumir modelos de pago.

Consultar [la matriz del sílabo](SILABO.md) para distinguir código de producción de demostraciones académicas. La validación automática no acredita por sí sola la evaluación del docente ni todas las combinaciones posibles de servicios externos.
