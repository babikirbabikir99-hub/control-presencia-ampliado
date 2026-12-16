# Presencia Studio

Sistema de control de presencia para Ingeniería de Software II. Permite fichar entradas y salidas, planificar jornadas y consultar el cumplimiento horario. La entrega está en la rama `main`.

## Ejecutar en IntelliJ IDEA

1. Abre el `pom.xml` de la raíz como proyecto Maven y selecciona **JDK 21 o superior**. Espera a que se carguen los tres módulos.
2. Busca `PresenciaMain` con **Shift dos veces** y pulsa **Run** junto a `main`. El directorio de trabajo es la raíz del proyecto.
3. Abre [el panel de control](http://localhost:5181). **Stop** detiene ambos servidores.

## Ejecutar desde una terminal

Desde la raíz, con JDK 21 y Maven:

```powershell
mvn clean verify
java -jar presencia-frontend/target/presencia-frontend-1.0.0.jar
```

Para ejecutarlos por separado, abre una terminal por comando desde la raíz después de empaquetar el proyecto. El JAR incluye los módulos y las dependencias de ejecución.

```powershell
java -cp presencia-frontend/target/presencia-frontend-1.0.0.jar software.ulpgc.presencia.backend.config.BackendMain
java -cp presencia-frontend/target/presencia-frontend-1.0.0.jar software.ulpgc.presencia.frontend.config.FrontendMain
```

El backend usa el servidor HTTP del JDK, Jackson para JSON y SQLite JDBC. JUnit 5 se usa en las pruebas. El navegador ejecuta HTML, CSS y módulos JavaScript nativos.

| Variable | Predeterminado |
| --- | --- |
| `PRESENCE_BACKEND_HOST` | `127.0.0.1` |
| `PRESENCE_BACKEND_PORT` | `8091` |
| `PRESENCE_FRONTEND_HOST` | `127.0.0.1` |
| `PRESENCE_FRONTEND_PORT` | `5181` |
| `PRESENCE_FRONTEND_ORIGIN` | `http://localhost:5181` |
| `PRESENCE_API_URL` | `http://localhost:8091` |
| `PRESENCE_DB` | `data/presencia.db`, relativo al directorio de trabajo |
| `PRESENCE_ZONE` | `Atlantic/Canary` |
| `PRESENCE_DEMO` | `true` |
| `PRESENCE_BROKER_URL` | Vacío. Configura una URL OpenWire para activar la publicación en ActiveMQ. |
| `PRESENCE_BROKER_USER`, `PRESENCE_BROKER_PASSWORD` | Opcionales para un broker con autenticación. |

En el primer arranque con una base vacía, el modo de demostración crea horarios y datos ficticios. `PRESENCE_DEMO=false` deshabilita la carga inicial y el fichaje con hora manual. Para comenzar vacío, usa además otro archivo en `PRESENCE_DB`.

## Docker Compose y ActiveMQ

Desde la raíz, ejecuta `docker compose up --build` con Docker y el complemento Compose instalados. Abre [Presencia Studio](http://localhost:5181). El contenedor de la aplicación arranca el frontend y el backend. Un segundo contenedor ejecuta Apache ActiveMQ Classic 6.3.3. `docker compose down` detiene los servicios y conserva sus volúmenes de datos.

Para comprobar la cola, ficha con una persona de demostración y ejecuta estos comandos desde la raíz. El puerto OpenWire `61616` se utiliza dentro de la red de Compose. La consola de administración en `8161` puede responder `403` porque Jetty limita el acceso a la interfaz local del contenedor. El comando `browse` muestra los identificadores sin consumir los mensajes.

```powershell
docker compose ps
curl.exe -i http://localhost:8091/health
docker compose exec -T app getent hosts broker
docker compose exec -T broker /opt/apache-activemq/bin/activemq browse --amqurl tcp://localhost:61616 queue:presence.punch-recorded | Select-String '^JMS_HEADER_FIELD:JMSMessageID'
```

Para ensayar la recuperación, ejecuta `docker compose stop broker`, registra un fichaje de prueba y revisa `docker compose logs --tail 40 app`. Reactiva el broker con `docker compose start broker`. Espera a que aparezca como saludable en `docker compose ps` y repite la consulta de la cola. La comprobación de la aplicación verifica la página y la API. La del broker comprueba por separado la escucha en el puerto OpenWire.

1. Con el broker configurado, SQLite guarda el fichaje y su fila en `punch_outbox` en la misma transacción.
2. `PublishPunchEvents` lee los pendientes y usa el puerto `PunchEventPublisher`. `ActiveMqPunchPublisher` envía un mensaje JSON persistente mediante Jakarta Messaging. Incluye `eventId`, tipo de evento, identificador y código de persona, jornada, fecha UTC, tipo y origen del fichaje.
3. Si el broker falla, el fichaje sigue disponible. El publicador reintenta cada tres segundos. Una interrupción entre el envío y el borrado del pendiente puede duplicar un mensaje. Un consumidor externo puede deduplicarlo por `eventId`.

El arranque con `PresenciaMain` funciona con SQLite cuando `PRESENCE_BROKER_URL` queda vacío. Solo se encolan los fichajes nuevos que se registran con el broker configurado. Usa los datos ficticios incluidos para la demostración.

## Tres módulos de uso

- **Fichaje** elige una persona y registra entrada o salida. Muestra el estado y los minutos de la jornada, además de los últimos fichajes. En modo demo puedes simular una fecha y hora ya pasadas.
- **Consultas** filtra por persona, fechas e incidencia. Cada jornada se puede abrir para ver sus fichajes y su origen. El CSV descarga la consulta filtrada.
- **Horarios** da de alta personas, define horarios, asigna periodos inclusivos y registra excepciones de calendario. Una excepción permite marcar un día libre o sustituir el horario de ese día.

| Tipo | Modelo | Ejemplo |
| --- | --- | --- |
| Corrido | Un tramo que termina el mismo día | Oficina, lunes a viernes de 08:00 a 16:00 · `OFI-01` |
| Partido | Dos tramos del mismo día, separados por una pausa | Restaurante, 09:00–13:00 y 16:00–20:00 · `RES-01` |
| Turno | Un tramo que puede cruzar medianoche | Refuerzo de 23:00 a 07:00 |
| Guardia | Un tramo para cobertura especial, que puede cruzar medianoche | Hospital, 22:00–06:00 · `HOS-01` |

Los días activos pertenecen al horario. Para rotar turnos, crea horarios distintos y asígnalos en periodos consecutivos sin solapamiento. Una guardia se agrupa en el día en que empieza. `LIB-01` es un perfil de prueba que arranca sin asignación.

**Aportación propia.** Las excepciones de calendario conservan el motivo, la fecha y el plan sustituido mediante la asignación base. Se pueden usar para una guardia puntual o un descanso. La exportación CSV facilita revisar el cómputo y sus incidencias fuera de la aplicación.

## Arquitectura

```text
Navegador :5181
  Fichaje / Consultas / Horarios
        ↓ Presence → puerto PresenceGateway → HttpPresence
        ↓ HTTP + JSON
API :8091 → PresenceUseCases → PresenceService
                                ├─ WorkCalendar / PresenceCalculator
                                ├─ PlanningStore
                                └─ PunchStore
                                     ↑
                             SqlitePresenceStore → SQLite

PublishPunchEvents
  ├─ PunchEventOutbox ← SqlitePresenceStore → pendientes en SQLite
  └─ PunchEventPublisher ← ActiveMqPunchPublisher → cola en ActiveMQ
```

| Módulo | Responsabilidad |
| --- | --- |
| `presencia-core` | `Person`, `Schedule`, `Span`, `Assignment`, `CalendarException` y `Punch`. `PresenceCalculator` calcula estado, incidencias y minutos. |
| `presencia-backend` | `PresenceService` coordina los casos de uso. `WorkCalendar` resuelve asignaciones y excepciones. El puerto de entrada es `PresenceUseCases`. |
| `presencia-frontend` | Vistas en `ui/`, coordinación en `application/presence.js` y adaptador `adapter/http-presence.js` bajo `src/main/resources/web`. `PresenciaMain` conecta los dos servidores. |

`PresenceHttpHandler` traduce HTTP y JSON. `PresenceService` usa los puertos `PlanningStore` y `PunchStore` para guardar y consultar horarios y fichajes. `PublishPunchEvents` usa sus propios puertos para leer los pendientes y publicarlos. El adaptador de mensajería encapsula ActiveMQ y el de persistencia encapsula SQLite.

`BackendMain` conecta los casos de uso con los adaptadores y el reloj. El navegador se comunica por HTTP. La dependencia Maven del frontend hacia el backend se usa en `PresenciaMain`, el lanzador conjunto de IntelliJ.

### Modelo y trazabilidad

El esquema se crea en el primer arranque. `person` guarda código, nombre y equipo. `schedule` y `span` guardan tipo, días, tolerancia y tramos. `assignment` relaciona persona y horario durante un periodo. `calendar_exception` registra una fecha concreta, el horario sustituto o el descanso y su motivo. Estas altas incluyen la fecha de creación.

Cada fila de `punch` guarda un identificador, la persona, el día de jornada, el instante UTC, el tipo y el origen (`WEB` o `SIMULACION`). La consulta calcula incidencias a partir de fichajes y planificación, por lo que su origen es reproducible. Una excepción se puede añadir a una jornada si aún no tiene fichajes. Los horarios y asignaciones se conservan como registros, con altas de nuevos periodos en lugar de modificaciones retroactivas. Git ignora el archivo de SQLite.

### Cómputo y límites

- Los minutos trabajados se calculan sumando parejas cerradas de entrada y salida. La desviación es **trabajado menos previsto**. En una jornada abierta, las horas previstas corresponden al plan completo.
- La tolerancia se aplica a retrasos y salidas tempranas. Vencido el tramo, se puede detectar un tramo sin fichaje y una salida temprana. Vencida la jornada, se identifica ausencia o salida pendiente.
- Una persona solo puede tener una entrada abierta y los fichajes se guardan en orden cronológico. Una salida puede cerrar esa entrada hasta 24 horas después. Las ventanas nocturnas dan prioridad a la jornada anterior mientras siga activa.
- Se calcula tiempo real según la zona configurada. En el salto primaveral, una hora programada inexistente se ajusta al instante del salto. En otoño, la planificación usa la primera ocurrencia. El modo demo rechaza horas manuales ambiguas o inexistentes.
- La aplicación es local y académica. Usa una instancia de backend por archivo SQLite. La asignación es por persona. El equipo se guarda como dato organizativo. La aplicación carece de cuentas, roles y corrección manual de fichajes.

Los informes de 28 días o más usan un stream paralelo para calcular jornadas independientes. Se cargan los horarios y fichajes desde SQLite antes de procesar los días, y el resultado mantiene el orden de fechas. Las consultas cortas usan un stream secuencial.

## Contrato HTTP

Los POST aceptan JSON. Los GET devuelven JSON. Fechas `YYYY-MM-DD`, horas locales `HH:mm` e instantes de respuesta en UTC.

| Método | Ruta | Entrada / resultado |
| --- | --- | --- |
| GET | `/api/meta` | Zona, fecha del servidor y modo demo |
| GET / POST | `/api/people` | Lista / alta con `code`, `name`, `team` |
| GET / POST | `/api/schedules` | Lista / alta con `name`, `kind`, `days`, `spans`, `grace` |
| GET / POST | `/api/assignments` | Lista por `?person=` / alta con `person`, `scheduleId`, `from`, `to` |
| GET / POST | `/api/exceptions` | Lista por `?person=` / alta con `person`, `day`, `scheduleId` o `null`, `reason` |
| GET | `/api/presence?person=OFI-01` | Persona, jornada activa, último fichaje e indicador de entrada abierta |
| POST | `/api/punches` | `person`, `kind` y `at` opcional para simulación |
| GET | `/api/report?person=OFI-01&from=2026-03-02&to=2026-03-06` | Jornadas del periodo con estado, minutos, desviación, incidencias y fichajes |

Ejemplos de entrada:

```json
{"person":"OFI-01","kind":"ENTRADA"}
```

```json
{"name":"Refuerzo nocturno","kind":"TURNO","days":["MONDAY","WEDNESDAY"],"spans":[{"start":"23:00","end":"07:00"}],"grace":5}
```

Un GET correcto devuelve `200` y un POST correcto `201`. Los datos incompletos o inválidos devuelven `400`. Persona u horario inexistente devuelve `404`. Fichaje duplicado, salida sin entrada, periodo incompatible, horario sin asignar y otros conflictos devuelven `409`. Un fallo de base de datos devuelve `500`. Ejemplo:

```json
{"code":"SALIDA_SIN_ENTRADA","message":"Registra una entrada antes de fichar la salida."}
```

## Pruebas y entrega

| Práctica | Aplicación y comprobación |
| --- | --- |
| 1 · Java y refactorización | Depura `PresenceCalculator.calculate` en `PresenceCalculatorTest`. Compara el estado al cierre de un tramo y al final del día. |
| 2 · Entrada y salida | Comprueba el CSV de consultas y la conservación de caracteres acentuados. |
| 3 · Cliente HTTP | `HttpPresence` distingue JSON mal formado, errores HTTP y caída de conexión. |
| 4 · Servicio | `PresenceHttpHandlerTest` comprueba alta, duplicado, errores JSON y estados HTTP. |
| 5 · Descubrimiento | `GET /health` comprueba que la API responde. La cabecera `X-Node` identifica la instancia mediante `PRESENCE_NODE`. El laboratorio inferior balancea el contenido web. |
| 6 · Persistencia | `SqlitePresenceStore` conserva fichajes y pendientes. Prueba la reapertura y el reenvío tras una caída del broker. |
| 7 · Automatización | JUnit cubre límites y contratos HTTP con puertos efímeros. GitHub Actions ejecuta las pruebas y empaqueta el JAR. |

Con Java 21, Maven y Node 24, ejecuta las pruebas desde la raíz.

```powershell
mvn -B -ntp clean verify
node --test .\presencia-frontend\src\test\js\http-client.test.mjs
```

Cada solicitud de cambios a `main` y cada envío a esa rama ejecutan la verificación. El artefacto `presencia-studio` contiene el JAR ejecutable. Crear una etiqueta nueva `v*` activa además la publicación del JAR verificado en GitHub Releases. Para probar los cambios basta con abrir la solicitud.

## Laboratorio opcional de balanceo

Esta variante usa Docker Compose con soporte de `configs.content`. Elige este montaje con el puerto 5181 libre y el lanzador conjunto apagado. Detén antes el Compose habitual con `docker compose down` desde su proyecto. La base local de esta variante es distinta del volumen de Docker. Consul en modo de desarrollo comprueba `/config` y NGINX descubre por DNS SRV dos réplicas web sin estado. Se mantiene una sola API para coordinar los fichajes y las escrituras SQLite.

En la primera terminal, compila y deja encendida la API.

```powershell
mvn -B -ntp clean verify
java -cp .\presencia-frontend\target\presencia-frontend-1.0.0.jar software.ulpgc.presencia.backend.config.BackendMain
```

En otra terminal, desde la misma raíz, prueba el reparto y la retirada de un nodo.

```powershell
$lab = @('-p', 'balance-presencia', '-f', 'compose.balance.yaml')
docker compose @lab config --quiet
docker compose @lab up -d --wait --wait-timeout 90
docker compose @lab ps
curl.exe -i http://localhost:8091/health
function Test-PresenciaWeb {
    1..6 | ForEach-Object { curl.exe -si http://localhost:5181/config | Select-String 'HTTP/|X-Node' }
}
Test-PresenciaWeb
docker compose @lab stop web-a
Start-Sleep -Seconds 8
Test-PresenciaWeb
docker compose @lab start web-a
Start-Sleep -Seconds 8
Test-PresenciaWeb
docker compose @lab down
```

Espera respuestas `200` con dos direcciones en `X-Node`, después una y finalmente dos. Las sondas también generan solicitudes. Durante el cambio puede haber un error transitorio hasta que se actualice el DNS. Si persiste, revisa `docker compose @lab logs --tail 60 nginx consul web-a web-b` antes de apagar el laboratorio. Para terminar la API pulsa **Ctrl+C** en la primera terminal.

## Verificación y capturas

`mvn clean verify` ejecuta las pruebas de horarios, cambio de hora, reglas de fichaje, excepciones y reapertura de SQLite. También comprueba que el informe paralelo coincide con la consulta secuencial y recibe un evento JMS en un broker ActiveMQ real iniciado para la prueba. La prueba de navegador arrancó los servidores por separado, probó los tres módulos, descargó el CSV y arrancó el lanzador conjunto con la misma base de datos. Para repetir la demostración:

1. Con `OFI-01`, simula un día laborable pasado con entrada a las **08:18** y salida a las **15:40**. Antes de registrar la salida, intenta otra entrada para comprobar el error.
2. Consulta ese día. Deben aparecer **7 h 22 min** trabajados, **38 min** de déficit, retraso y salida temprana. Prueba el filtro y la descarga de CSV.
3. Con `RES-01`, ficha a las **09:00, 13:00, 16:00 y 20:00**, alternando entrada y salida. Deben sumar ocho horas sin contar la pausa. Con `HOS-01`, ficha a las **22:00** y cierra a las **06:00** del día siguiente. Consulta por el día de inicio.
4. Reinicia con el mismo archivo SQLite y vuelve a abrir la consulta. El historial y los horarios deben seguir disponibles.

| Fichaje | Consulta | Horarios |
| --- | --- | --- |
| [Registro de entradas y salidas](docs/capturas/fichaje.png) | [Detalle con incidencias](docs/capturas/consulta.png) | [Horarios y asignación](docs/capturas/horarios.png) |

## Guion para la exposición

1. Abre **Fichaje**, registra una entrada y una salida de demostración y muestra la consulta. Explica cómo un fichaje de madrugada se vincula al día anterior de una guardia.
2. En el navegador, muestra cómo `Presence` recibe el puerto `PresenceGateway` por constructor y cómo `HttpPresence` implementa su contrato. En Java, abre `PresenceService.punch` y muestra los puertos `PlanningStore` y `PunchStore`.
3. Enseña `SqlitePresenceStore` y reinicia el servidor. Consulta otra vez la jornada para demostrar la trazabilidad.

| Principio SOLID | Ejemplo |
| --- | --- |
| Responsabilidad única | `WorkCalendar` decide el plan del día. `PresenceCalculator` calcula cumplimiento. El adaptador HTTP traduce el contrato. |
| Abierto a extensión | Puedes añadir otro almacenamiento implementando los puertos de salida y conectarlo en `BackendMain`. |
| Sustitución | Cualquier implementación de `PunchStore` debe devolver el último evento y el historial ordenado, y devolver el fichaje con su identificador al guardarlo. |
| Segregación de interfaces | Planificación y fichajes usan contratos de almacenamiento separados. |
| Inversión de dependencias | `PresenceService` recibe interfaces y un reloj. El arranque elige SQLite y un reloj de sistema. |
