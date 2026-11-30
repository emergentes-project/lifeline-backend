# Consulta, seguimiento y recuperación

## Contratos

- `POST /api/v1/consultation-submissions`: el teléfono conserva `mobileConsultationId` e `idempotencyKey` en todos los reintentos. Primera recepción: 201; repetición del mismo contenido: 200, con el mismo recibo. Reutilizar la clave para contenido distinto devuelve 409. Las consultas nuevas guardan una huella del contenido; las antiguas se contrastan con sus campos esenciales.
- La identidad ciudadana procede del JWT. Un cliente no puede indicar el identificador de otra persona para apropiarse de una consulta.
- El recibo de una consulta invitada incorpora `guestAccessToken`. Guardarlo junto al recibo; no es un token de inicio de sesión y no debe ir en logs ni URLs.
- `GET /api/v1/consultation-submissions/{id}/tracking`: ciudadano con su JWT o invitado con `X-Consultation-Token`. Devuelve identificadores, estado y fecha de actualización; no expone el expediente clínico. Sin caso todavía, `caseId` y `caseStatus` son nulos. El token invitado vence a los 30 días por defecto y puede renovarse repitiendo la recepción original.

## Envío y atención son estados diferentes

| Envío local | Interpretación |
| --- | --- |
| Pendiente | Guardada en el teléfono; falta confirmación del servidor. |
| Enviando | Hay un intento en curso; se recupera como pendiente tras un cierre inesperado. |
| Confirmado | El servidor confirmó la recepción. No significa que ya exista un profesional asignado. |
| Fallido | Hay un error que requiere revisión o un reintento manual. |

La atención evoluciona por separado: `AVAILABLE`, `ASSIGNED`, `IN_PROGRESS`, `CLOSED`. Los filtros de asignación consideran únicamente asignaciones abiertas, nunca las históricas cerradas.

## Outbox fallido

Rutas restringidas a `ROLE_SERVICE`; nunca incluir un token de servicio en la app móvil:

1. Revisar `GET /api/v1/internal/outbox/failed?page=0&size=20`. Devuelve metadatos, intentos y categoría del último fallo, sin el contenido clínico.
2. Corregir primero la causa: broker, TLS, credenciales o disponibilidad de la API.
3. Reintentar un identificador revisado: `POST /api/v1/internal/outbox/{id}/retry`.
4. La operación bloquea la fila, exige `FAILED`, conserva identificador y contenido, restablece los intentos y registra la recuperación. Un segundo reintento cuando dejó de estar fallido responde 409.
5. Confirmar un solo caso asociado a la consulta y revisar que el evento pase a `PUBLISHED`. Ese estado confirma publicación, no atención médica.

Para un evento ya publicado que acabó en la cola de errores, usar el procedimiento del broker. No crear otra consulta ni otro evento para recuperarlo.

## Avisos locales y retirada del servicio de mensajería

La aplicación móvil genera avisos locales de pendiente y recepción confirmada. El backend confirma la recepción y expone el seguimiento autorizado mediante sus contratos existentes.

Esta revisión retira el SDK de Firebase Admin, el registro de tokens, el planificador de envíos y el listener destinado a generar avisos FCM. Las tablas históricas de tokens y entregas pueden permanecer en PostgreSQL. Su eliminación queda fuera de esta revisión y no se requiere una migración destructiva.

Las variables FIREBASE_CREDENTIALS y LIFELINE_NOTIFICATIONS_FIREBASE_ENABLED de Azure quedan pendientes de retirada durante un cambio autorizado de configuración. El JAR de esta revisión no las consulta. Retirarlas del servicio desplegado anterior deshabilitaría sus avisos y reiniciaría el App Service. Antes de aplicarlo se debe revisar el estado de ambas instancias y validar un destino disponible en el gateway.

## Migraciones y despliegue

Detener el worker anterior y la API, aplicar en PostgreSQL con `ON_ERROR_STOP=1`:

1. `database/manual/20261127_outbox_recovery.sql`.

La migración del outbox es aditiva y transaccional. El archivo histórico de scopes de notificaciones corresponde a versiones anteriores. Esta retirada no requiere ejecutarlo ni modificar sus tablas. Conservar el artefacto y la configuración de la versión desplegada para revisar la transición.

Desplegar el JAR, configurar la URL TLS del broker, iniciar la API y esperar su disponibilidad antes de iniciar el worker. En Azure el arranque observado puede tardar varios minutos; no reiniciar repetidamente durante el calentamiento.

## Verificación reproducible aislada

Requisitos: Docker, JDK/keytool y los JAR de backend y worker construidos. Desde este repositorio:

```powershell
python integration/prepare.py
docker compose -f integration/compose.yml up -d
.\mvnw.cmd -q -Dtest=PipelineReliabilityIT -Dlifeline.e2e=true -Djava.net.preferIPv4Stack=true test
docker compose -f integration/compose.yml --profile concurrency stop
```

El proyecto Docker `lifeline-rel-e2e` usa exclusivamente PostgreSQL y puertos de loopback de prueba. No utiliza credenciales de Supabase/Azure. Comprueba duplicados HTTP/JMS, persistencia tras recrear el broker, recuperación del outbox, rechazo de un nombre TLS incorrecto, concurrencia entre dos API y pausa del worker mientras su API está caída. No eliminar volúmenes de producción para ejecutar estas pruebas.

## Conexiones PostgreSQL

Cada instancia limita Hikari a cinco conexiones y mantiene una conexi�n ociosa.
Dos backends suman como m�ximo diez, dejando margen en el pool de sesi�n
de Supabase, cuyo l�mite observado fue de quince. DB_POOL_MAX_SIZE y
DB_POOL_MIN_IDLE permiten ajustar esos valores seg�n el n�mero de instancias.
