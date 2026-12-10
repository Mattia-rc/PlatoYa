# Base de datos — PlatoYa

## Estado

Diseño relacional implementado en PostgreSQL 16 mediante las migraciones Flyway del backend.

## Archivos

- [esquema.sql](esquema.sql): diseño histórico presentado en la segunda entrega. No es la fuente
  vigente para construir la base.
- [Modelo de datos y diagrama entidad-relación](../docs/modelo-datos.md):
  explicación del diseño, campos, tipos y relaciones.

El esquema ejecutable vigente lo define la secuencia de migraciones en
`backend/src/main/resources/db/migration`. Flyway aplica V1, V2, V3 y las versiones futuras en
orden; una migración ya aplicada no se modifica.

## Entidades

1. usuarios
2. mesas
3. categorias
4. productos
5. cuentas
6. comandas
7. items_comanda
8. pagos

## Alcance del script

El archivo esquema.sql contiene DDL para crear la estructura
en una base de datos vacía.

No incluye datos reales ni credenciales de producción. Los datos locales se cargan desde la
migración `V2__datos_prueba.sql`; la lógica y las operaciones de cobro están en el backend.

El script no está diseñado para ejecutarse repetidamente sobre
un esquema ya creado: no elimina ni reemplaza tablas existentes.

## Integridad

El diseño incluye:

- Claves primarias y foráneas.
- Restricciones de unicidad.
- Validaciones de estados, cantidades e importes.
- Un índice único parcial para impedir dos cuentas activas por mesa.
- Índices para las consultas principales.
- Bajas lógicas y conservación de referencias históricas.

Las reglas que involucran varias tablas, permisos o transiciones
se validan transaccionalmente en el backend, como se detalla
en el modelo de datos.

## Evolución

El esquema inicial está incorporado como `V1__esquema_inicial.sql` en las migraciones Flyway.

Los cambios posteriores se registrarán en nuevas migraciones
versionadas.

## Validación

La estructura se valida automáticamente contra PostgreSQL 16 mediante `MigracionesTest` y los
tests de integración del backend.
