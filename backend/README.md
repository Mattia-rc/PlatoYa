# Backend — PlatoYa

API REST de PlatoYa. Es un monolito por capas con Java 21, Spring Boot 3.5, Spring Data JPA, PostgreSQL 16 y Flyway.

## Requisitos

- Docker Desktop corriendo (para el entorno completo y para los tests).
- Para correrlo fuera de Docker: JDK 21 y Maven 3.9.

## Ejecutar con Docker (recomendado)

Desde la raíz del repositorio:

```bash
cp .env.example .env        # en Windows: copy .env.example .env
docker compose up --build
```

| Servicio | URL |
|---|---|
| Frontend (nginx) | http://localhost:4200 |
| Backend | http://localhost:8080/api |
| PostgreSQL | localhost:5432 |

- nginx redirige `/api` del front al backend.
- Si algún puerto está ocupado, se cambia en `.env`.
- Para bajar el entorno: `docker compose down`. Para borrar también los datos: `docker compose down -v`.

## Ejecutar desde Maven o el IDE

Con la base del compose levantada (`docker compose up db`):

```bash
mvn spring-boot:run
```

El datasource se toma de las variables `DB_URL`, `DB_USER` y `DB_PASSWORD`. Por defecto apunta a `jdbc:postgresql://localhost:5432/platoya` con usuario y clave `platoya`. Hay que definirlas si el `.env` usa otros valores.

> **`JWT_SECRET` es obligatoria:** no tiene valor por defecto y el arranque falla si falta o tiene menos de 32 bytes. Al correr desde Maven o el IDE, definila como variable de entorno (podés copiar el valor de desarrollo de `.env.example`). Los tests ya tienen su propio secreto en el `pom.xml`.

> **Windows con zona horaria de Argentina:** la JVM informa la zona `America/Buenos_Aires`, que la imagen `postgres:16` no reconoce, y la conexión falla con `invalid value for parameter "TimeZone"`. Al correr desde el IDE, agregá la opción de VM `-Duser.timezone=America/Argentina/Buenos_Aires`. Los tests ya la tienen configurada en el `pom.xml`.

## Configuración

| Propiedad | Variable | Valor por defecto |
|---|---|---|
| `spring.datasource.url` | `DB_URL` | `jdbc:postgresql://localhost:5432/platoya` |
| `spring.datasource.username` | `DB_USER` | `platoya` |
| `spring.datasource.password` | `DB_PASSWORD` | `platoya` |
| `platoya.cors.allowed-origins` | `CORS_ALLOWED_ORIGINS` | `http://localhost:4200` |
| `platoya.jwt.secret` | `JWT_SECRET` | sin valor por defecto (32 bytes o más) |
| `platoya.jwt.expiracion` | — | `12h` |

- Todas las rutas van bajo `/api` (`server.servlet.context-path`).
- `spring.jpa.hibernate.ddl-auto=validate`: el esquema lo crea Flyway y JPA solo lo valida.

## Base de datos

Las migraciones están en `src/main/resources/db/migration`:

- `V1__esquema_inicial.sql`: copia de `database/esquema.sql` sin `BEGIN`/`COMMIT`.
- `V2__datos_prueba.sql`: datos de desarrollo:
  - usuarios `admin`, `mozo`, `cocina` y `barra`, todos con contraseña `1234` en BCrypt;
  - mesas 1 a 8 en estado `LIBRE`;
  - categorías Bebidas (BARRA) y Comidas (COCINA);
  - los productos del caso §5.

Una migración aplicada no se modifica. Los cambios de esquema van en una migración nueva (V3 o posterior).

## Errores de la API

Todos los errores responden con el formato que usa el front (`ApiError`):

```json
{ "mensaje": "texto legible", "codigo": "RN-01", "detalles": { "campo": "mensaje" } }
```

| Situación | HTTP | Campos |
|---|---|---|
| Body inválido (validación) | 400 | `mensaje`, `detalles` |
| Parámetro de ruta o de consulta inválido (tipo incorrecto o restricción como `@Min`) | 400 | `mensaje`, `detalles` por parámetro |
| Body con un valor de formato inválido (por ejemplo, un enum inexistente) | 400 | `mensaje`, `detalles` del campo |
| Body ilegible | 400 | `mensaje` |
| Recurso inexistente (`RecursoNoEncontradoException` o ruta inexistente) | 404 | `mensaje` |
| Regla de negocio (`NegocioException`) | 409 | `mensaje`, `codigo` |
| Error no controlado | 500 | `mensaje` genérico, sin stacktrace (el detalle va al log) |

## Tests

```bash
mvn test
```

Necesita Docker corriendo: las pruebas de integración y concurrencia levantan PostgreSQL 16 con Testcontainers.

| Test | Qué cubre |
|---|---|
| `MigracionesTest` | Migraciones V1 a V3 y datos de prueba contra PostgreSQL 16; `ddl-auto=validate` sobre el esquema resultante. |
| `MigracionV3Test` | V3 sobre una base con V1, V2 y un ítem anterior: termina sin errores, deja los responsables en nulo y el ítem viejo ya no admite `UPDATE` (`ck_items_preparado_por`); con V3, una fecha sin su usuario viola el CHECK. Sin contexto de Spring, un contenedor por test. |
| `auth.AutenticacionTest` | Login JWT sobre los usuarios de V2 (correcto, credenciales inválidas, usuario dado de baja, datos vacíos), vencimiento de 12 h, 401 por token ausente, vencido, de otra clave o mal formado, y 403 por rol. |
| `usuarios.UsuariosTest` | ABM de usuarios: alta con login posterior, validaciones (formato del usuario, recorte, campos obligatorios, rol inexistente), usuario repetido, listado, modificación con y sin contraseña, baja lógica y reactivación (RN-23), auto-baja y cambio del propio rol, 404, 403 por rol y 401 sin token. |
| `mesas.MesasTest` | ABM de mesas: alta, validaciones, número repetido, listado con filtro de bajas, modificación, baja lógica y reactivación (RN-23), bloqueo de baja para mesas ocupadas, consulta para MOZO, escrituras solo para ADMIN, 404, 403 y 401. |
| `catalogo.CatalogoTest` | ABM de categorías y productos, destino efectivo heredado (RN-13), baja lógica (RN-23), catálogo disponible para MOZO, validaciones y permisos. |
| `cuentas.CuentasTest` | Atención de mesas y cuentas: listado por rol, KPIs, apertura y cuenta activa única (RN-01), solicitud, anulación sin consumos cobrables (RN-08), liberación manual (RN-06), baja lógica (RN-23), permisos, validaciones y auditoría. |
| `cuentas.CuentaTest` | Dominio de la cuenta: un consumo en una cuenta abierta, pedida (vuelve a `ABIERTA` y conserva la fecha de pedido), pagada (RN-04) o anulada; el pago de una cuenta pedida (pasa a `PAGADA` con fecha de cierre), ya pagada (RN-26), abierta o anulada. |
| `comandas.ComandasTest` | Carga de comandas, valores históricos, productos disponibles, estados de cuenta, validaciones y permisos. |
| `comandas.ComandasConcurrenciaTest` | Dos envíos simultáneos a una misma cuenta quedan con números correlativos y sin respuestas 500. |
| `comandas.ItemComandaTest` | Dominio del ítem: cada transición guarda su responsable y su fecha (RN-16); anulación de un pendiente con y sin motivo, motivo obligatorio con la preparación comenzada (RN-17), merma conservando fechas y responsables, ítem entregado (RN-20) y ya anulado. |
| `preparacion.PreparacionTest` | Listado y KPIs por sector, transiciones PENDIENTE → EN_PREPARACION → LISTO con sus fechas y el usuario de cocina o barra que las hizo (RN-16), permisos, orden, estados finales y promedio histórico. |
| `preparacion.PreparacionConcurrenciaTest` | Dos cambios simultáneos sobre un ítem no se pisan: uno actualiza y el otro responde 409. |
| `seguimiento.SeguimientoTest` | Historial completo de una cuenta, orden por comanda, responsables de cada transición (`preparadoPorNombre`, `listoPorNombre`, `entregadoPorNombre`, RN-16), entrega LISTO → ENTREGADO con fecha y mozo, estados inválidos y permisos de MOZO. |
| `seguimiento.SeguimientoConcurrenciaTest` | Dos entregas simultáneas sobre un ítem listo producen una respuesta 200 y una 409, sin duplicar la transición. |
| `seguimiento.AnulacionTest` | Anulación de ítems: MOZO sobre pendiente y en preparación (RN-18, RN-19), ADMIN sobre listo con merma (RN-20), motivo obligatorio (RN-17), 403 al MOZO sobre listo, 409 `RN-20` sobre un ítem entregado para cualquier rol, ítem ya anulado, cuenta pagada, conservación de fechas y responsables previos, body inválido, 404 y permisos. |
| `seguimiento.AnulacionConcurrenciaTest` | Anulación simultánea con otra anulación, con comenzar la preparación y con la entrega (en los dos órdenes: con la entrega primero responde 409 `RN-20`), y espera de la cuenta bloqueada hasta rechazar si quedó pagada. |
| `pagos.ConsumoCuentaTest` | Consulta del consumo de una cuenta: líneas a precio histórico (RN-22), subtotal 0 y merma de los anulados, total sin anulados (RN-24) con escala 2, ítems pendientes, cuenta sin comandas, anulada y pagada con su pago, 404 y permisos. |
| `pagos.PagoTest` | Registro del pago: caso §5 con QR, cuenta `PAGADA` con `fechaCierre` igual a `fechaPago` y mesa ocupada (RN-03), monto comparado por valor, monto distinto (RN-26), ítems sin entregar ni anular (RN-25), cuenta abierta, anulada o sin consumos cobrables, segundo pago y violación de `uq_pagos_cuenta` (RN-26), comanda posterior (RN-04), body inválido, 404 y permisos. |
| `pagos.PagoConcurrenciaTest` | Pago simultáneo con otro pago, con la anulación de un ítem entregado (el pago se registra en los dos órdenes; la anulación responde "cuenta pagada" o `RN-20`) y con el envío de una comanda (en los dos órdenes, con la cuenta bloqueada), y con una entrega en curso, que el pago no espera. Sin respuestas 500 y sin cuentas pagadas con un monto distinto de sus ítems. |
| `auth.JwtConfigTest` | `JWT_SECRET` ausente o de menos de 32 bytes. |
| `common.GlobalExceptionHandlerTest` | Formato y códigos de error (400, 404, 409, 500), incluido el 400 con el detalle del campo cuando el body trae un valor con formato inválido, como un enum inexistente. |
| `common.CorsConfigTest` | CORS: acepta el origen del front y rechaza otros. |

## Estructura

```text
src/main/java/com/platoya/
├── PlatoYaApplication.java
├── auth/          autenticación JWT y autorización
├── usuarios/      ABM de usuarios y roles
├── mesas/         administración de mesas
├── catalogo/      categorías, productos y destinos
├── cuentas/       atención de mesas y ciclo de la cuenta
├── comandas/      envío de comandas e ítems
├── preparacion/   colas de cocina y barra
├── seguimiento/  entrega, anulación y trazabilidad
├── pagos/         consumo histórico y registro del pago
└── common/        configuración y manejo uniforme de errores
```

Los módulos M01 a M10 están implementados. Todos los endpoints, salvo el login, requieren JWT y
validan el rol en el backend mediante Spring Security. Los servicios concentran reglas y
transacciones; los repositorios JPA acceden al esquema versionado por Flyway.

## Documentación relacionada

- [Arquitectura](../docs/arquitectura.md)
- [Modelo de datos](../docs/modelo-datos.md)
- [Módulos funcionales](../docs/modulos.md)
