# Consulta, seguimiento y recuperación

## Contratos

- `POST /api/v1/consultation-submissions`: el teléfono conserva `mobileConsultationId` e `idempotencyKey` en todos los reintentos. Primera recepción: 201; repetición del mismo contenido: 200, con el mismo recibo. Reutilizar la clave para contenido distinto devuelve 409. Las consultas nuevas guardan una huella del contenido; las antiguas se contrastan con sus campos esenciales.
- La identidad ciudadana procede del JWT. Un cliente no puede indicar el identificador de otra persona para apropiarse de una consulta.
- El recibo de una consulta invitada incorpora `guestAccessToken`. Guardarlo junto al recibo; no es un token de inicio de sesión y no debe ir en logs ni URLs.
- `GET /api/v1/consultation-submissions/{id}/tracking`: ciudadano con su JWT o invitado con `X-Consultation-Token`. Devuelve identificadores, estado y fecha de actualización; no expone el expediente clínico. Sin caso todavía, `caseId` y `caseStatus` son nulos. El token invitado vence a los 30 días por defecto y puede renovarse repitiendo la recepción original.
- El registro y la baja de tokens push invitados requieren esa misma prueba de acceso. Un teléfono puede seguir varias consultas invitadas. El cambio a una cuenta limpia las asociaciones anteriores de ese token.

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

## Push

Activación real: `LIFELINE_NOTIFICATIONS_FIREBASE_ENABLED=true` y `FIREBASE_CREDENTIALS` con el JSON privado de una cuenta de servicio autorizada del proyecto correspondiente al APK. Guardar el JSON en la configuración privada de Azure, nunca en Git.

Sin proveedor configurado, los avisos permanecen pendientes y no se marcan como enviados ni consumen intentos. La aceptación por FCM no prueba que el teléfono haya mostrado el aviso. Los reintentos de una entrega parcialmente aceptada pueden repetir un aviso en otro dispositivo; no se garantiza entrega exactamente una vez. El estado confirmado se obtiene siempre de la API.

## Migraciones y despliegue

Detener el worker anterior y la API, aplicar en PostgreSQL con `ON_ERROR_STOP=1`:

1. `database/manual/20261127_outbox_recovery.sql`.
2. `database/manual/20261127_notification_scopes.sql`.

Son migraciones aditivas y transaccionales. La segunda exige que la API antigua esté detenida porque las altas nuevas deben completar `scope`. Conservar respaldo del artefacto y la configuración. Un rollback a una versión antigua requiere revisar esa restricción antes de reabrir escrituras.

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
