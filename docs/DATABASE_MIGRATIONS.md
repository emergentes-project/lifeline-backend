# Migraciones PostgreSQL

Flyway ejecuta los archivos de `src/main/resources/db/migration` al iniciar el
backend. Hibernate valida el mapeo y no debe crear ni modificar el esquema en
producción.

## Entorno nuevo

Crear una base vacía y arrancar el backend con un usuario propietario del
esquema. Flyway aplica V1 a V4, registra sus checksums en
`flyway_schema_history` y luego Hibernate valida las entidades.

## Entorno existente

`baseline-on-migrate=true` registra como versión 1 una base no vacía que todavía
no tiene historial de Flyway. Después aplica V2 a V4. Esas versiones son
aditivas, usan `IF NOT EXISTS` donde corresponde y no eliminan ni reescriben
filas existentes. Antes de actualizar producción se debe realizar una copia de
seguridad y ejecutar primero contra una restauración reciente.

No se debe editar una migración aplicada. Todo cambio posterior requiere un
nuevo archivo `V<numero>__<descripcion>.sql`.

## Registro de aplicación en el entorno desplegado

El 29 de noviembre de 2026 se respaldó el esquema `public` de Supabase antes de
incorporarlo al historial de Flyway. El respaldo tiene SHA-256
`CB5A0E2C71C5F862B564E34DC7EF7B25DB2C9A30A621E0B9F5FFD383955E4632`.
Flyway registró el baseline V1, comprobó las versiones aditivas V2 y V3 y aplicó
V4. La restauración local del respaldo y la base desplegada después de migrar
coincidieron en 2 roles, 9 usuarios, 8 consultas y 7 pacientes. La restricción
`patients_blood_type_ck` quedó validada y `family_contacts` quedó como `jsonb`
no nulo con `[]` como valor predeterminado.
