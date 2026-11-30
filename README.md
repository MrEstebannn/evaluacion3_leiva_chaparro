# PanalSuite Mobile

Proyecto académico de **Desarrollo de Aplicaciones Móviles (DSY1105)**. Las sucursales de Panalbit registran incidencias y el equipo de soporte las asigna, atiende y cierra. Las cuentas y los datos son ficticios.

## Ejecutar la Evaluación 3

1. Abre la raíz del repositorio en Android Studio. Usa Android SDK 37 y el JDK incluido con Android Studio para Gradle. El servicio requiere Java 17 o superior. Los wrappers descargan sus dependencias la primera vez.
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

## Recorrido de solicitudes

| Cuenta | Operación en la app | Resultado que puedes verificar |
|---|---|---|
| Solicitante · Sofía | Nueva solicitud → completar título, descripción y sucursal → Crear solicitud | Aparece el detalle de la nueva solicitud y su historial de creación. |
| Supervisor · Carla | Abrir el mismo registro → Asignar responsable → Diego | El registro queda asignado a Diego. |
| Resolutor · Diego | Abrir la solicitud → Pasar a En progreso → escribir nota → Confirmar | La bandeja cambia de estado y el historial registra la nota. |
| Cualquier usuario con acceso al detalle | Compartir resumen | Android abre el selector con el código breve, título, estado y sucursal. |
| Administrador · Andrea | Abrir el registro → Eliminar solicitud → confirmar | Vuelve a la bandeja. Al actualizar desde otra cuenta, el registro desaparece. |

Usa la flecha de regreso y **Cerrar sesión** para cambiar de cuenta. La bandeja se actualiza al entrar y al pulsar **Actualizar solicitudes**. El detalle consulta también el historial. Room guarda la última lectura para consultarla sin conexión y DataStore conserva la sesión. Las escrituras de solicitudes remotas necesitan respuesta del servicio. Los registros locales de instalaciones anteriores conservan su identificador `PNL-` y aparecen con la marca **Local**. Los registros remotos usan el identificador completo `PS-<UUID>` en la API y un código corto en pantalla.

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

Los nombres de categoría, prioridad y estado están en `model/model.kt`. Retrofit transporta las solicitudes, Gson convierte JSON, Spring Boot expone los endpoints y Spring JDBC guarda el cambio y su entrada de historial en una transacción. Los comentarios de esta etapa se almacenan en Room.

## Comentarios remotos

Los tickets remotos `PS-` consultan y publican comentarios en el microservicio Spring Boot, usando HTTP Basic con la cuenta autenticada. La pantalla actualiza la lista periódicamente para que otro usuario con acceso vea los comentarios compartidos. Los tickets históricos `PNL-` siguen usando Room en el dispositivo.

| Método y ruta | Uso |
|---|---|
| `GET /api/tickets/{ticketId}/comments` | Lista comentarios de una solicitud visible para la cuenta. |
| `POST /api/tickets/{ticketId}/comments` | Publica `{"text":"..."}` si la cuenta tiene permiso para comentar. |
| `DELETE /api/tickets/{ticketId}/comments` | Limpia comentarios; reservado para administración. |

La app configura el servicio mediante la propiedad Gradle `commentsUrl`, cuyo valor local por defecto es `http://127.0.0.1:8081/`. Si el POST falla por falta de conexión, la app muestra el error y conserva el texto para reintentar.

## Pruebas

Desde la raíz del repositorio, con `JAVA_HOME` configurado:

```powershell
.\gradlew.bat :app:assembleDebug :app:createDebugUnitTestCoverageReport
.\services\tickets\mvnw.cmd -f services/tickets/pom.xml test
```

El informe JaCoCo queda en `app/build/reports/coverage/test/debug/index.html`. Con Python 3, `python tools/logic_coverage.py` resume las líneas de los archivos fuente de modelo, repositorios y ViewModel, incluidas las entidades y los mapeos propios. La medición de esta parte cubre **614 de 1.010 líneas (60,8 %)**. La meta final de la evaluación es al menos el 80 % de la lógica integrada. Los tests de Spring utilizan una H2 en memoria independiente.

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

## Diagramas de la Experiencia 2

Los siguientes diagramas documentan la entrega anterior. El equipo elaborará los diagramas finales de flujo y arquitectura después de integrar el servicio de comentarios y la API externa.

### Arquitectura anterior

```mermaid
flowchart LR
    UI["ui (Compose screens)"] --> VM["viewmodel (StateFlow UiState)"]
    VM --> REPO["repository (interfaces)"]
    REPO --> MEM["In-memory data + Permissions"]
    VM --> SESSION["SessionStore (DataStore)"]
    UI --> NAV["Navigation Compose"]
```

### Flujo de navegación anterior

```mermaid
flowchart TD
    START([Inicio de la app]) --> SESSION{¿Sesión guardada?}
    SESSION -- No --> LOGIN[Login]
    SESSION -- Sí --> LIST
    LOGIN -- Credenciales válidas --> LIST[Bandeja de solicitudes]
    LIST --> DETAIL[Detalle de solicitud]
    LIST --> CREATE[Nueva solicitud]
    CREATE -- Creada --> DETAIL
    LIST -- Cerrar sesión --> LOGIN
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
