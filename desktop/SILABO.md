# Haslo y Tecnología de Objetos

Matriz de evidencia del sílabo 2026-B. Los exámenes, exposiciones y notas son actividades académicas, no funciones de software. La cobertura se demuestra mediante código, pruebas y explicación del diseño; la aceptación de la rúbrica corresponde al docente.

| Tema | Evidencia verificable |
|---|---|
| 01. C++ y Qt | Cliente C++20 en `desktop/`; Qt Widgets y Qt Network, sin una web incrustada. |
| 02. CMake y Git | `CMakeLists.txt`, CTest y rama `feat/haslo-qt-mvc`. |
| 03. POO, C/C++/Java | Clases C++; comparación de paradigmas al final de esta matriz. El producto usa C++/Python/JavaScript, no se presenta como una implementación Java. |
| 04. Diseño, SOLID y GRASP | Vista sin transporte; controlador coordinador; puerto `IBackend`; inyección de dependencias y servicio simulado. El backend Python heredado aún contiene módulos grandes y no debe presentarse como completamente refactorizado. |
| 05. Clases, punteros, constructores y destructores | `MainView`, `MainController`, `BackendModel`; RAII en `QFile`, `QSaveFile`, `QLockFile` y `QProcess`; propiedad padre-hijo Qt. |
| 06. STL memory | `unique_ptr` para transporte/decorador/repositorio y `shared_ptr` para temporizador capturado por callbacks. |
| 07. Herencia, interfaces y funciones virtuales | `IBackend` abstracta; `BackendModel`, `AuditedBackend`, `FakeBackend`; destructores virtuales. |
| 08. Valor, referencia, static | Parámetros de mensaje por valor, referencias inyectadas y consultas const; `Tool::fromJson` estática. |
| 09. Parcial 1 | Preparar defensa de los temas 01–08; no es una función automatizable. |
| 10. Inline, friend, const, lambda y operadores | `require` inline; `describe(TokenUsage)` friend; métodos const; callbacks lambda; operador + del consumo, utilizado al mostrar totales. |
| 11. Covarianza y contravarianza | Covarianza de `LocalProviderProfile::copy` demostrada en pruebas. Contravarianza explicada abajo: C++ no permite cambiar arbitrariamente parámetros de una función virtual. Es una demostración académica, no el mecanismo de selección Gemini/GLM. |
| 12. Errores y excepciones | Contratos de tareas y repositorio; errores HTTP y JSON; mensajes de interfaz y validación del origen local. |
| 13. Testing y refactoring | Qt Test + CTest; doble de prueba del servicio; pruebas Python y Node; separación MVC de la interfaz. |
| 14. Templates, colecciones y persistencia | `JsonRepository<T>` con guardado atómico; `std::vector`, listas y mapas Qt; SQLite del backend para chats/proyectos/notas. |
| 15. Metaprogramación y polimorfismo estático | Concepto C++20 `Persistable`, restricciones de templates y `static_assert`; el compilador rechaza tipos incompatibles. |
| 16. Hilos y objetos función | Prueba concurrente con `std::async`, repositorio protegido por mutex y comandos con `std::function`; workers Python y comunicación Qt asíncrona. |
| 17. Parcial 2 | Defensa de contratos, tipos, persistencia y concurrencia. |
| 18. Patrones GoF | Command en acciones del controlador; Decorator para auditoría; fábrica de transporte; Adapter HTTP; Observer mediante señales; Prototype en la demostración de copia de perfiles. |
| 19. MVC | `view.*` presenta y emite intenciones; `controller.*` coordina; `backend.h`/`model.h` comunican con el servicio. El dominio y el repositorio no incluyen widgets. |
| 20–21. Exposiciones | Diagramas y guion de demostración incluidos abajo. |
| 22. Trabajo final | Cliente Qt, backend reutilizado, distribución y pruebas reproducibles. |
| 23. Parcial 3 | Defensa de patrones, decisiones y limitaciones. |
| 24. Notas | Actividad del curso, ajena al comportamiento del programa. |

## Fundamentos adicionales mencionados en el sílabo

- **Clases frente a prototipos:** C++ define la estructura mediante tipos y clases. JavaScript permite delegación entre objetos mediante prototipos. Usar JavaScript no demuestra por sí solo una arquitectura basada en prototipos.
- **Herencia frente a composición:** el puerto de transporte usa subtipos; el controlador compone vista y servicio sin heredar de ellos.
- **Contratos:** una tarea no puede terminar antes de iniciarse ni iniciarse mientras está ejecutándose; el repositorio acepta tipos serializables y confirma escrituras completas.
- **Atomicidad y carreras:** `QMutexLocker` protege la sección crítica del repositorio; `QSaveFile` confirma el reemplazo completo. La prueba concurrente verifica que un lector nunca recibe un archivo parcial.
- **Sistemas heterogéneos y sockets:** Qt/C++ intercambia HTTP/JSON con Python, que se comunica con Node.js para Haslo Móvil. La prueba HTTP usa un servidor TCP real de loopback.
- **Aspectos transversales:** el decorador de auditoría mide operaciones sin añadir lógica de transporte a la vista ni al controlador. Es una solución mediante composición; no se afirma que se utilice un compilador de AOP.
- **Frameworks:** Qt proporciona eventos, widgets, propiedad de objetos y transporte; FastAPI proporciona contratos HTTP y validación.

## Covarianza y contravarianza

`ProviderProfile::copy()` devuelve un puntero base. Su implementación concreta puede devolver un puntero derivado: covarianza de retorno permitida por C++. El resultado se envuelve inmediatamente en `unique_ptr` para expresar propiedad.

Una implementación de `IBackend::request` debe aceptar los mismos argumentos que su interfaz. No sería correcto estrecharlos a un subtipo específico y afirmar que sigue implementando el mismo contrato. C++ no admite esa contravarianza de parámetros en sobrescrituras virtuales. La sustitución requiere conservar las precondiciones, sin hacerlas más restrictivas.

## Comparación C, C++ y Java

| Aspecto | C | C++ en Haslo | Java |
|---|---|---|---|
| Modelado | Structs y funciones separadas | Clases con encapsulación | Clases e interfaces |
| Memoria | Gestión explícita | RAII, punteros inteligentes y propiedad Qt | Recolección de basura y cierre explícito de recursos |
| Polimorfismo | Punteros a función | Funciones virtuales y templates | Interfaces, sobrescritura y genéricos |
| Errores | Códigos de retorno | Excepciones y resultados HTTP | Excepciones |
| Recursos | Liberación manual | Destructores y guardias de ámbito | try-with-resources |

## Diagramas para exposición

```mermaid
classDiagram
    IBackend <|-- BackendModel
    IBackend <|-- AuditedBackend
    IBackend <|-- FakeBackend
    AuditedBackend o-- IBackend
    MainController --> IBackend
    MainController --> MainView
    MainController --> JsonRepository
    MainView --|> QMainWindow
```

```mermaid
sequenceDiagram
    participant U as Usuario
    participant V as Vista Qt
    participant C as Controlador
    participant M as Modelo HTTP
    participant B as Backend Python
    U->>V: Enviar mensaje
    V->>C: intención chat.send
    C->>M: solicitud con chat_id
    M->>B: POST /chat
    B-->>M: respuesta y adjuntos
    M-->>C: callback
    C->>V: presentar respuesta
```

## Guion de demostración

1. Compilar con CMake y ejecutar CTest.
2. Mostrar los tres componentes MVC y el servicio simulado.
3. Crear proyecto y chat, guardar contexto y reiniciar la aplicación.
4. Buscar una herramienta y enviarla al chat seleccionado.
5. Mostrar configuración de proveedores sin revelar claves.
6. Explicar conexión HTTP entre lenguajes.
7. Ejecutar prueba de persistencia concurrente.
8. Mostrar templates, contratos, operadores y copia covariante en el código.
9. Ejecutar la prueba del backend empaquetado con datos temporales.

## Límites de la evidencia

La equivalencia visual con el mockup se aproxima mediante controles Qt; no es una certificación de igualdad píxel a píxel. Las pruebas automáticas cubren las rutas locales y los dobles de prueba. La autorización real de Google, los mensajes a terceros y las cuotas de Gemini/GLM requieren cuentas y condiciones externas; no se consideran aprobados por el simple hecho de compilar.
