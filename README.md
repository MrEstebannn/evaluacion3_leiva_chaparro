# PanalSuite Mobile

Proyecto académico de **Desarrollo de Aplicaciones Móviles (DSY1105)**. Las sucursales de Panalbit registran incidencias y el equipo de soporte las asigna, atiende y cierra. Las cuentas y los datos son ficticios.

Integrantes: Esteban Leiva y Catalina Chaparro.

## Ejecutar la Evaluación 3

1. Abre la raíz del repositorio en Android Studio. Usa Android SDK 37 y el JDK incluido con Android Studio para Gradle. El servicio requiere Java 17 o superior. Los wrappers descargan sus dependencias la primera vez.
2. Desde la raíz, abre una terminal PowerShell y levanta Spring Boot. Deja la terminal abierta.

   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   cd services/tickets
   .\mvnw.cmd spring-boot:run
   ```

   En otra terminal desde la raíz, configura el mismo JAVA_HOME, entra a
   `services/comments` y ejecuta `.\mvnw.cmd spring-boot:run`. Conserva ambas
   terminales abiertas. Cada servicio crea su base H2 en su propia carpeta data.

3. Inicia el emulador o conecta tu teléfono con depuración USB. Abre **otra** terminal en la raíz y conecta su puerto local con el del servidor.

   ```powershell
   $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
   & $adb devices
   & $adb reverse tcp:8080 tcp:8080
   & $adb reverse tcp:8081 tcp:8081
   ```

   Si hay varios dispositivos conectados, añade `-s SERIAL` después de `$adb`. Repite el enlace al reconectar el dispositivo. El servicio escucha en el PC en `127.0.0.1:8080`. Para un despliegue HTTPS se puede configurar `ticketsUrl` en las propiedades de Gradle y recompilar.
4. Ejecuta la configuración **app** en Android Studio. Toca una cuenta de prueba y luego **Ingresar**. Una instalación nueva empieza con la bandeja vacía. La base H2 se crea en `services/tickets/data/` al iniciar el servicio desde esa carpeta y conserva los datos entre reinicios.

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

Los nombres de categoría, prioridad y estado están en `model/model.kt`. Retrofit transporta las solicitudes, Gson convierte JSON, Spring Boot expone los endpoints y Spring JDBC guarda el cambio y su entrada de historial en una transacción. Los comentarios nuevos de solicitudes remotas se guardan en la base del servicio de comentarios. El detalle conserva los comentarios locales anteriores y vuelve a consultar los remotos al abrir la solicitud.

| Servicio | Ruta y uso |
|---|---|
| Comentarios (8081) | GET y POST en `/api/tickets/{id}/comments` permiten leer y enviar comentarios con HTTP Basic. POST recibe `{"text":"Visita programada"}`. DELETE en esa ruta limpia los comentarios con cuenta administradora. |
| Calendario externo | GET `https://date.nager.at/api/v3/PublicHolidays/{año}/CL` obtiene fechas y nombres de los feriados. En la bandeja, pulsa el icono de calendario. Requiere internet. |

Al eliminar un ticket, el servicio solicita la limpieza de comentarios después de confirmar el borrado. Si comentarios está caído, podrán quedar filas huérfanas en su base. La verificación del ticket impide consultarlas.

## APK académico

El APK instalable y la llave de este ejercicio se encuentran en **entrega/**. Para reproducirlo, ejecuta `.\gradlew.bat :app:assembleRelease` con el JDK de Android Studio. Gradle usa la configuración `academic`, alias `panalsuite` y el almacén JKS indicado en `app/build.gradle.kts`. La llave de práctica y su contraseña están destinadas exclusivamente a esta evaluación. Instala el APK en un emulador limpio, enlaza ambos puertos e inicia sesión. Una instalación debug previa puede tener otra firma.

![Archivos de entrega del APK y su llave](entrega/archivos.png)

## Pruebas

Desde la raíz del repositorio, con `JAVA_HOME` configurado:

```powershell
.\gradlew.bat :app:assembleDebug :app:createDebugUnitTestCoverageReport
.\services\tickets\mvnw.cmd -f services/tickets/pom.xml test
.\services\comments\mvnw.cmd -f services/comments/pom.xml test
```

El informe JaCoCo queda en `app/build/reports/coverage/test/debug/index.html`. Con Python 3, `python tools/logic_coverage.py` resume las líneas de los archivos fuente de modelo, repositorios y ViewModel, incluidas las entidades y los mapeos propios. La medición final de las pruebas JVM cubre **922 de 1.039 líneas (88,7 %)** de modelo, repositorios y ViewModel. Se incluyen las clases de la aplicación ejecutadas por Robolectric. La meta final de la evaluación es al menos el 80 % de la lógica integrada. Los tests de Spring utilizan una H2 en memoria independiente.

La prueba instrumental `TicketJourneyTest` recorre el CRUD desde Compose con tres cuentas. Para repetirla, usa un emulador de pruebas con la sesión cerrada, el servicio en ejecución y el puerto enlazado mediante ADB.

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.ticketWorkflow=true"
```


## Funcionalidades

- Login con validación y sesión persistente (DataStore).
- Control de acceso por roles: solicitante, resolutor, supervisor, gerencia y administrador.
- Bandeja de solicitudes con búsqueda, filtros por estado y panel resumen (supervisor/gerencia).
- Crear solicitud con formulario validado.
- Detalle: cambio de estado con nota obligatoria, asignación de responsable, comentarios e historial.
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

## Diagrama de arquitectura

```mermaid
flowchart LR
    UI["Pantallas Android · Compose / Material 3"] --> VM["ViewModels · StateFlow"]
    VM --> R["Repositorios"]
    R --> L["Room · tickets, historial y comentarios locales"]
    VM --> S["DataStore · sesión"]
    R --> T["Retrofit · solicitudes"]
    R --> C["Retrofit · comentarios"]
    T --> TS["Spring Boot · solicitudes (8080)"]
    C --> CS["Spring Boot · comentarios (8081)"]
    TS --> TD[("H2 · solicitudes e historial")]
    CS --> CD[("H2 · comentarios")]
    CS -->|Comprueba acceso al ticket| TS
    TS -->|Limpia comentarios tras borrar| CS
    UI --> H["Retrofit · calendario"]
    H --> N["Nager.Date · API pública HTTPS"]
```

## Diagrama de flujo

```mermaid
sequenceDiagram
    actor U as Usuario
    participant A as App Android
    participant T as Servicio de solicitudes
    participant DB as H2 solicitudes
    participant C as Servicio de comentarios
    participant DC as H2 comentarios
    U->>A: Completar y enviar solicitud
    A->>A: Validar campos
    A->>T: POST /api/tickets
    T->>DB: Insertar ticket e historial
    T-->>A: Ticket e historial confirmados
    A->>A: Actualizar Room y abrir detalle
    U->>A: Escribir comentario
    A->>C: POST con cuenta e ID completo
    C->>T: Verificar acceso a la solicitud
    alt Cuenta autorizada y ticket visible
        C->>DC: Guardar autor, texto y fecha
        C-->>A: Comentario creado
        A-->>U: Actualizar la lista
    else Sin acceso o servicio indisponible
        C-->>A: Error HTTP
        A-->>U: Mostrar aviso y conservar borrador
    end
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

- Nombres de código en inglés y textos de interfaz en español.
- Pruebas móviles en `app/src/test` (JUnit, Robolectric y corutinas). Gradle compila, firma y ejecuta las pruebas; JaCoCo mide la cobertura. GitHub conserva el historial de colaboración.
