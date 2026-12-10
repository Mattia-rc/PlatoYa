# Validación del MVP — PlatoYa

## Ejecución

- **Fecha:** 10 de diciembre de 2026.
- **Base validada:** `main` después del merge de PYA-015 (`c239d0a`) más los cambios documentales de PYA-014.
- **Entorno:** Linux, Docker Compose y PostgreSQL 16.

## Resultados automáticos

| Validación | Resultado |
|---|---|
| `cd backend && mvn test` | 250 tests, 0 fallos y 0 errores |
| `cd frontend && npm test -- --watch=false --browsers=ChromeHeadless` | 36 tests aprobados |
| `cd frontend && npm run build` | Build de producción correcto |
| `cd frontend && npm audit --omit=dev --audit-level=high` | 0 vulnerabilidades en dependencias de producción |
| `docker compose up -d --build` | Imágenes de backend y frontend construidas correctamente |

El build de Angular informa que el bundle inicial supera su presupuesto por 27,50 kB. Es una
advertencia no bloqueante: la compilación finaliza correctamente. Durante `npm ci` también aparecen
avisos de dependencias de desarrollo; el audit limitado a producción no reporta vulnerabilidades.

## Validación con Docker

Los puertos predeterminados 4200 y 8080 estaban ocupados por procesos locales ajenos al compose.
La validación se realizó sin detenerlos, publicando temporalmente frontend en 14200 y backend en
18080. Los puertos internos y la comunicación entre servicios no se modificaron.

Comprobaciones realizadas:

- El entorno anterior se eliminó con `docker compose down -v` para validar desde una base vacía.
- Flyway aplicó correctamente las migraciones V1, V2 y V3.
- PostgreSQL quedó `healthy`.
- El frontend respondió 200 desde nginx.
- `POST /api/auth/login` a través del proxy nginx respondió 200 y entregó un JWT.
- `GET /api/mesas` con ese JWT respondió 200.
- Los logs recientes de backend y frontend no registraron errores ni excepciones.

## Recorrido de punta a punta

Se ejecutó el circuito mediante la API real servida por Docker:

1. Login de MOZO, COCINA y ADMIN.
2. Selección de una mesa libre y apertura de su cuenta.
3. Envío de una comanda con un producto de cocina.
4. Transiciones `PENDIENTE → EN_PREPARACION → LISTO` realizadas por COCINA.
5. Transición `LISTO → ENTREGADO` realizada por MOZO.
6. Solicitud de la cuenta.
7. Consulta del consumo y registro de un pago completo con QR por ADMIN.
8. Verificación de la cuenta en estado `PAGADA`.
9. Liberación manual y verificación de la mesa en estado `LIBRE`.

La prueba creó sus propios registros y los eliminó al terminar. Se confirmó que la cuenta de prueba
ya no existía y que la mesa utilizada había vuelto a `LIBRE`.

## Bitácora y registro de asistencia con IA

La bitácora personal y el registro institucional de IA son archivos externos de cada integrante y
no se versionan ni se revisan en este pull request. Mattia y Maxi deben actualizar sus propios
registros con la participación realizada en el cierre.

Para PYA-014 se utilizó asistencia de IA con los siguientes fines:

- comparar los README con la estructura y las rutas implementadas en `main`;
- detectar afirmaciones desactualizadas sobre el estado del proyecto;
- preparar la documentación de instalación, roles, recorrido y validación;
- ejecutar y verificar tests, build, Docker y el recorrido de la API;
- documentar resultados y advertencias sin modificar contratos ni reglas de negocio.

Los cambios quedan sujetos a revisión del equipo mediante pull request. La IA no creó el tag de
release ni modificó módulos funcionales, migraciones o contratos de API.

## Pendientes posteriores al PR

- Revisión y aprobación de Maxi.
- Merge de PYA-014 en `main`.
- Creación y publicación del tag `v1.0.0-mvp` sobre el commit mergeado.
