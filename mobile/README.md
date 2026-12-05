# Haslo Móvil

Cliente Android nativo de Haslo, en Kotlin y Jetpack Compose. Muestra los chats, proyectos, adjuntos y avisos del escritorio y conserva por separado los chats creados solo en el teléfono.

## Conexión

Desde Windows: **Conexiones → Haslo Móvil → Iniciar conexión**. Desde Android: **Vincular mi PC → Escanear QR**. El QR se usa dentro de la app, sin abrir navegador. Más detalles en [CONEXION.md](CONEXION.md).

El teléfono usa HTTPS y un token de dispositivo. Se puede desconectar desde cualquiera de los clientes y revocar desde Windows. La credencial local se cifra con Android Keystore.

## Chats

- Los chats de la PC se muestran en Android y conservan su contexto en el escritorio. Eliminarlos desde Android también los elimina de la PC.
- Los chats «Solo en mi móvil» se identifican con otro icono, usan Gemini directamente con la clave configurada en «Conectar una IA» y nunca se suben a la PC. Eliminarlos solo afecta al teléfono.
- Al continuar temporalmente un chat de la PC mientras está desconectada, Gemini usa la copia local del historial. Estos mensajes no se envían a la PC y se quitan al reconectar; prevalece el historial original del escritorio.
- El último chat elegido se restaura al abrir la app. «Nuevo chat» permite elegir entre móvil y PC cuando esta está conectada.
- «Conectar una IA» permite guardar una clave de Gemini cifrada con Android Keystore, comprobarla con una consulta real y escoger un modelo. El modo automático consulta los modelos de texto disponibles para esa clave, prioriza Flash y cambia de modelo ante 404, cuota o saturación.
- Sincronización por espera HTTP de cambios mientras la app está abierta y conectada. No se requiere escribir otro mensaje para recibir cambios.
- Proyectos y conversaciones individuales con contexto propio.
- Solo duración de respuesta en cada mensaje; no se muestra el modelo.
- Markdown nativo: encabezados, negritas, cursivas, subrayado HTML compatible, tachado, tablas y enlaces.
- Código en bloques separados, seleccionable y con botón Copiar.
- Identidad de las respuestas, visor de imágenes e icono de **Haslo** en el lanzador Android.

## Imágenes y dictado

Los adjuntos se abren en un visor dentro de la app, con ampliación y desplazamiento. Se cargan en memoria y no se guardan en la galería ni en un archivo local. Necesitan que la imagen siga disponible en la PC.

El micrófono utiliza el servicio de dictado del teléfono para convertir voz a texto. La transcripción queda en el borrador; el usuario puede editarla y debe pulsar Enviar. No se manda una nota de voz automáticamente. El servicio de dictado disponible puede depender del teléfono y de su conexión.

El teclado se aplica a un único contenedor de la pantalla para mantener el campo de entrada junto a su borde superior. La prueba visual final debe realizarse en dispositivos reales.

## Arquitectura MVC

| Capa | Archivos |
|---|---|
| Dominio | `domain/HasloModels.kt` |
| Modelo | `model/RemotePcBackendStrategy.kt`, persistencia, proxy y estrategias |
| Controlador | `controller/HasloAppController.kt`, `HasloCommand.kt` |
| Vista | `ui/view/`, temas Compose |
| Plataforma | `MainActivity.kt`: permisos, selectores de archivo y dictado |

Se utilizan Strategy, Decorator, Factory, Command, Observer y Proxy. Las vistas no guardan credenciales ni implementan transporte HTTP. La sincronización se detiene al dejar de estar visible la actividad y se recupera al volver.

## Verificar sin generar APK

Requisitos: JDK 21 y Android SDK 36. Con Android Studio en su ubicación habitual:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest validateSigningRelease
```

Estas tareas comprueban código y pruebas, sin generar un APK. La cámara, el dictado, el teclado y el comportamiento visual necesitan también verificación física.

## Distribución

El identificador es `pe.edu.unsa.haslo`. Se conserva la firma release proporcionada por el equipo. Actualizar una instalación requiere el mismo certificado; una app debug de otro equipo puede tener una firma distinta.

Para generar el APK firmado, coloca el archivo de firma del equipo en `app/haslo-release.jks` y configura `HASLO_KEYSTORE_PASS` y `HASLO_KEY_PASS` en tu entorno.

La generación de APK es una acción independiente: `gradlew.bat assembleRelease`. No se debe confundir un APK anterior con el código fuente actual mientras se siguen haciendo correcciones.

## Seguridad y límites

Las operaciones sensibles de administración permanecen en el escritorio. El token permite usar chats, herramientas, archivos, capturas y avisos. Las rutas de archivos se limitan y los secretos se bloquean. El móvil no puede controlar la PC si está apagada; el modo de caché o nube opcional no sustituye las herramientas de Windows.

No se promete entrega de avisos con Android cerrado: la bandeja se sincroniza cuando el cliente está abierto.
