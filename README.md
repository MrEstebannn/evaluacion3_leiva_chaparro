# PanalSuite Mobile

Proyecto académico de **Desarrollo de Aplicaciones Móviles (DSY1105)**. Las sucursales de Panalbit registran incidencias y el equipo de soporte las asigna, atiende y cierra. Las cuentas y los datos son ficticios.

## Ejecutar la Evaluación 3

1. Abre la raíz del repositorio en Android Studio. Usa Android SDK 37 y el JDK incluido con Android Studio para Gradle. El servicio requiere Java 17 o superior. Los wrappers descargan sus dependencias la primera vez.
   En Windows, conecta el teléfono con depuración USB y ejecuta `.\tools\Conectar-PanalSuite.ps1` desde PowerShell en la raíz. El script inicia ambos servicios locales y enlaza los puertos del dispositivo. Si hay varios dispositivos, indica `-Serial SERIAL`. Repite el comando al reconectar el cable. Los pasos manuales equivalentes se indican a continuación.

2. Desde la raíz, abre una terminal PowerShell y levanta Spring Boot. Deja la terminal abierta.

   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   cd services/tickets
   .\mvnw.cmd spring-boot:run
   ```

3. Inicia el emulador o conecta tu teléfono con depuración USB. Abre **otra** terminal en la raíz y conecta su puerto local con el del servidor.

   ```powershell
   $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
   & $adb devices
   & $adb reverse tcp:8080 tcp:8080
   & $adb reverse tcp:8081 tcp:8081
   ```

   Si hay varios dispositivos conectados, añade `-s SERIAL` después de `$adb`. Repite el enlace al reconectar el dispositivo. El servicio escucha en el PC en `127.0.0.1:8080`. Para un despliegue HTTPS se puede configurar `ticketsUrl` en las propiedades de Gradle y recompilar.
4. Ejecuta la configuración **app** en Android Studio. Toca una cuenta de prueba y luego **Ingresar**. Una instalación nueva empieza con la bandeja vacía. La base H2 se crea en `services/tickets/data/` al iniciar el servicio desde esa carpeta y conserva los datos entre reinicios.

   En otra terminal, desde la raíz, levanta también el servicio de comentarios:

   ```powershell
   cd services/comments
   .\mvnw.cmd spring-boot:run
   ```

   El servicio de comentarios requiere que el servicio de solicitudes esté activo. Si se ejecuta la app en un teléfono/emulador, enlaza ambos puertos con `adb reverse`.

## Equipo y tecnologías

| Integrante | Funciones principales | Tecnologías |
|---|---|---|
| Esteban Leiva (`MrEstebannn`) | Servicios REST de solicitudes y comentarios, persistencia, pruebas de flujo y documentación de ejecución. | Spring Boot, Spring JDBC, H2, JUnit. |
| Catalina Chaparro (`catalinachaparro`) | Integración móvil de solicitudes/comentarios, API de feriados y cobertura unitaria. | Kotlin, Retrofit, Gson, Room, Coroutines, Jetpack Compose, JaCoCo. |

Los roles resumen los commits publicados; ambos integrantes participaron en la integración final.

## Recorrido de solicitudes

| Cuenta | Operación en la app | Resultado que puedes verificar |
|---|---|---|
| Solicitante · Sofía | Nueva solicitud → completar título, descripción y sucursal → Crear solicitud | Aparece el detalle de la nueva solicitud y su historial de creación. |
| Supervisor · Carla | Abrir el mismo registro → Asignar responsable → Diego | El registro queda asignado a Diego. |
| Resolutor · Diego | Abrir la solicitud → Pasar a En progreso → escribir nota → Confirmar | La bandeja cambia de estado y el historial registra la nota. |
| Cualquier usuario con acceso al detalle | Compartir resumen | Android abre el selector con el código breve, título, estado y sucursal. |
| Administrador · Andrea | Abrir el registro → Eliminar solicitud → confirmar | Vuelve a la bandeja. Al actualizar desde otra cuenta, el registro desaparece. |

Usa la flecha de regreso y **Cerrar sesión** para cambiar de cuenta. La bandeja se actualiza al entrar y al pulsar **Actualizar solicitudes**. El detalle consulta también el historial. Room guarda la última lectura para consultarla sin conexión y DataStore conserva la sesión. Al crear una solicitud, Room guarda el formulario en el teléfono con un identificador único. Si el servidor está apagado o el teléfono está desconectado, el solicitante la ve como **Pendiente de envío**. WorkManager vuelve a intentar el envío en segundo plano, incluso al reabrir la app. Al volver a enlazar el teléfono con el servidor, también se puede pulsar **Actualizar solicitudes** para enviar de inmediato. Los reintentos usan el mismo identificador para evitar duplicados. Al confirmarse, los usuarios autorizados pueden consultar y comentar la solicitud. La asignación, los cambios de estado y los comentarios remotos requieren conexión. Los registros locales de instalaciones anteriores conservan su identificador `PNL-` y aparecen con la marca **Local**. Los registros remotos usan el identificador completo `PS-<UUID>` en la API y un código corto en pantalla.

## Contrato del servicio propio

Dirección base `http://127.0.0.1:8080`. La API usa HTTP Basic con las cuentas académicas de la tabla inferior. El servidor determina el rol a partir de la cuenta.

| Método y ruta | Cuerpo JSON o finalidad |
|---|---|
| `GET /api/tickets` | Lista de solicitudes visibles para la cuenta. |
| `GET /api/tickets/{id}` | Objeto con `ticket` e `history`. |
| `POST /api/tickets` | `requestId` (UUID), `title`, `description`, `category`, `priority`, `branch`. Repetir el mismo identificador y contenido recupera la creación anterior. |
| `PUT /api/tickets/{id}/assignee` | `{"assigneeId":3}` asigna al resolutor Diego. Requiere supervisor. |
| `PUT /api/tickets/{id}/status` | `{"status":"IN_PROGRESS","note":"Comienza la revisión"}`. El servicio valida la transición y los permisos. |
| `DELETE /api/tickets/{id}` | Requiere administrador. Elimina también el historial en H2 y devuelve HTTP 204. |

Los nombres de categoría, prioridad y estado están en `model/model.kt`. Retrofit transporta solicitudes y comentarios, Gson convierte JSON, Spring Boot expone los endpoints y Spring JDBC guarda solicitudes, historial y comentarios en H2. Room conserva la última lectura de solicitudes y los comentarios históricos locales `PNL-`; los comentarios de solicitudes `PS-` se guardan en el servicio remoto.

## Comentarios remotos

Los tickets remotos `PS-` consultan y publican comentarios en el microservicio Spring Boot, usando HTTP Basic con la cuenta autenticada. La pantalla actualiza la lista periódicamente para que otro usuario con acceso vea los comentarios compartidos. Los tickets históricos `PNL-` siguen usando Room en el dispositivo.

| Método y ruta | Uso |
|---|---|
| `GET /api/tickets/{ticketId}/comments` | Lista comentarios de una solicitud visible para la cuenta. |
| `POST /api/tickets/{ticketId}/comments` | Publica `{"text":"..."}` si la cuenta tiene permiso para comentar. |
| `DELETE /api/tickets/{ticketId}/comments` | Limpia comentarios; reservado para administración. |

La app configura el servicio mediante la propiedad Gradle `commentsUrl`, cuyo valor local por defecto es `http://127.0.0.1:8081/`. Si el POST falla por falta de conexión, la app muestra el error y conserva el texto para reintentar.

## API externa: feriados de Chile

Desde el ícono de calendario en la barra superior de la bandeja, la app abre el calendario de feriados del año actual. Los datos se consultan en Nager.Date mediante Retrofit y Gson; la pantalla muestra el nombre local, la fecha y si el feriado es nacional o regional. Se puede actualizar la consulta y reintentar cuando el servicio no está disponible.

```text
GET https://date.nager.at/api/v3/PublicHolidays/{year}/CL
```

El acceso está en **Bandeja de solicitudes → ícono de calendario**. No necesita un servicio propio encendido; el teléfono/emulador debe tener acceso a Internet.

## Firma e instalación del APK release

La llave privada de firma debe mantenerse fuera de GitHub. Configura estas propiedades Gradle en `~/.gradle/gradle.properties` (Linux/macOS) o `%USERPROFILE%\.gradle\gradle.properties` (Windows):

```properties
PANALSUITE_STORE_FILE=/ruta/local/panalsuite-release.jks
PANALSUITE_STORE_PASSWORD=...
PANALSUITE_KEY_ALIAS=...
PANALSUITE_KEY_PASSWORD=...
```

Genera el APK desde la raíz con:

```powershell
.\gradlew.bat :app:assembleRelease
```

El archivo queda en `app/build/outputs/apk/release/app-release.apk`. Comprueba la firma con `apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk` e instala con `adb install -r app/build/outputs/apk/release/app-release.apk`. Para probar solicitudes y comentarios, inicia ambos servicios y enlaza `8080` y `8081` con `adb reverse`; el calendario requiere Internet.

Guarda capturas reales del APK instalado y de la verificación de firma en `docs/capturas-entrega/`. No captures ni subas la contraseña de la llave.

## Pruebas

Desde la raíz del repositorio, con `JAVA_HOME` configurado:

```powershell
.\gradlew.bat :app:assembleDebug :app:createDebugUnitTestCoverageReport
.\services\tickets\mvnw.cmd -f services/tickets/pom.xml test
```

El informe JaCoCo queda en `app/build/reports/coverage/test/debug/index.html`. Con Python 3, `python tools/logic_coverage.py` resume las líneas de los archivos fuente de modelo, repositorios y ViewModel, incluidas las entidades y los mapeos propios. La última medición cubre **1.026 de 1.162 líneas (88,3 %)**, por encima de la meta de 80 %. Los tests de Spring utilizan una H2 en memoria independiente.

La prueba instrumental `TicketJourneyTest` recorre el CRUD desde Compose con tres cuentas. Para repetirla, usa un emulador de pruebas con la sesión cerrada, el servicio en ejecución y el puerto enlazado mediante ADB.

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.ticketWorkflow=true"
```


## Funcionalidades

- Login con validación y sesión persistente (DataStore).
- Control de acceso por roles: solicitante, resolutor, supervisor, gerencia y administrador.
- Bandeja de solicitudes con búsqueda, filtros por estado y panel resumen (supervisor/gerencia).
- Crear solicitud con formulario validado.
- Detalle: cambio de estado con nota obligatoria, asignación de responsable, comentarios remotos para solicitudes `PS-` y comentarios locales para `PNL-`, e historial.
- Calendario de feriados chilenos consultado desde la API externa Nager.Date mediante Retrofit.
- Animaciones en navegación, lista y cambio de estado.

## Cuentas de prueba

Contraseña de todas: `Demo1234!`

| Rol | Correo |
|---|---|
| Solicitante | solicitante@panalbit.test, solicitante2@panalbit.test |
| Resolutor | resolutor@panalbit.test, resolutor2@panalbit.test |
| Supervisor | supervisor@panalbit.test |
| Gerencia | gerencia@panalbit.test |
| Administrador | admin@panalbit.test |

## Diagramas de la implementación actual

### Arquitectura y datos

```mermaid
flowchart LR
    UI["Android · Jetpack Compose\nLogin, bandeja, detalle, comentarios, feriados"] --> NAV["Navigation Compose"]
    NAV --> VM["ViewModels\nStateFlow + Coroutines"]
    VM --> REPO["Repositorios"]
    REPO --> ROOM["Room\ncaché y solicitudes pendientes + comentarios PNL-"]
    VM --> DS["DataStore\nsesión"]
    WORK["WorkManager · reintenta envíos pendientes"] --> REPO
    REPO -->|Retrofit + Gson · HTTP Basic| TICKETS["Spring Boot · tickets\n/api/tickets"]
    REPO -->|Retrofit + Gson · HTTP Basic| COMMENTS["Spring Boot · comments\n/api/tickets/{id}/comments"]
    TICKETS --> H2T["H2 · tickets + historial"]
    COMMENTS --> H2C["H2 · comentarios"]
    COMMENTS -->|consulta permisos y visibilidad| TICKETS
    REPO -->|Retrofit + Gson · HTTPS| HOLIDAYS["Nager.Date API\nPublicHolidays/{year}/CL"]
```

### Flujo de navegación y datos

```mermaid
flowchart TD
    START([Abrir app]) --> SESSION{¿Sesión guardada?}
    SESSION -- No --> LOGIN[Login · cuenta de prueba]
    SESSION -- Sí --> LIST[Bandeja · Retrofit tickets + Room cache]
    LOGIN -- Ingresar --> LIST
    LIST -->|crear PS-| CREATE[Formulario de solicitud]
    CREATE --> PENDING["Room · solicitud pendiente"]
    PENDING -->|POST /api/tickets con el mismo identificador| TICKETS[Servicio tickets · H2]
    TICKETS --> DETAIL[Detalle e historial]
    LIST -->|abrir PS-| TICKETS
    DETAIL -->|GET/POST comentarios| COMMENTS[Servicio comments · H2]
    COMMENTS -->|autoriza visibilidad consultando tickets| TICKETS
    DETAIL -->|PNL- antiguos| LOCAL[Room local]
    LIST -->|ícono calendario| HOLIDAY[Calendario de feriados]
    HOLIDAY -->|GET Nager.Date HTTPS| EXT[API externa]
    LIST -->|cerrar sesión| LOGIN
```

### Flujo de estados de una solicitud

```mermaid
stateDiagram-v2
    [*] --> NEW
    NEW --> ASSIGNED
    ASSIGNED --> IN_PROGRESS
    ASSIGNED --> ON_HOLD
    IN_PROGRESS --> ON_HOLD
    IN_PROGRESS --> RESOLVED
    ON_HOLD --> IN_PROGRESS
    RESOLVED --> CLOSED
    RESOLVED --> IN_PROGRESS
    CLOSED --> [*]
```

## Estructura

```
com.example.evaluacion1
├── model        // entidades y enums del dominio
├── repository   // Retrofit, Room, permisos, cuentas de prueba y sesión
├── viewmodel    // un ViewModel con UiState por pantalla + validaciones
└── ui           // theme, components, login, tickets y navigation
```

## Convenciones

- Commits en inglés con Conventional Commits (`feat:`, `fix:`).
- Tests unitarios en `app/src/test` (validaciones y permisos).
