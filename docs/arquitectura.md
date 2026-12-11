# Arquitectura del proyecto — PlatoYa

**Origen:** Segunda entrega — Diseño y módulos; actualizado al cierre del MVP.  
**Estado:** Arquitectura implementada en el MVP.

- **Implementado:** cliente Angular, API REST Spring Boot, PostgreSQL, JWT, Flyway, nginx y Docker Compose.
- **Pendiente:** publicación del tag `v1.0.0-mvp` después de la revisión de cierre.
- **Fuera de alcance:** despliegue productivo, microservicios y servicios administrados en la nube.

## 1. Arquitectura elegida

PlatoYa utiliza una arquitectura cliente-servidor, con una aplicación
web Angular y una API REST desarrollada con Java y Spring Boot.

El backend es un monolito organizado en capas.
La información se almacena en una base de datos relacional PostgreSQL.

Los módulos funcionales comparten el mismo backend y la misma base
de datos. No se utilizan microservicios.

Esta organización permite separar responsabilidades sin incorporar
la complejidad operativa de varios servicios independientes.

## 2. Componentes principales

```mermaid
flowchart TD
    U["Usuarios: mozo, cocina, barra y administrador"]
    F["Frontend Angular"]
    C["API REST: controladores y seguridad"]
    S["Servicios: reglas de negocio y transacciones"]
    R["Repositorios: acceso a datos"]
    D[("PostgreSQL")]

    U --> F
    F -->|"HTTP / JSON; HTTPS en despliegue"| C
    C --> S
    S --> R
    R --> D
```

El frontend no accede directamente a la base de datos.
Todas las operaciones pasan por la API.

## 3. Tecnologías seleccionadas

| Componente | Tecnología | Justificación |
|---|---|---|
| Interfaz web | Angular y TypeScript | Organización por componentes, formularios y vistas diferenciadas por rol. |
| API | Java y Spring Boot | Desarrollo de servicios REST y centralización de reglas de negocio. |
| Seguridad | Spring Security y JWT | Autenticación y autorización de operaciones según el rol. |
| Persistencia | Spring Data JPA | Acceso a datos mediante repositorios. |
| Base de datos | PostgreSQL | Relaciones, restricciones e integridad transaccional entre cuentas, comandas, ítems y pagos. |
| Versionado de BD | Flyway | Registro y aplicación ordenada de cambios del esquema. |
| Actualización de pantallas | Polling mediante HTTP | Solución inicial sencilla para consultar cambios de estado sin recarga manual. |
| Entorno de ejecución | Docker y Docker Compose | Entorno reproducible para frontend, backend y base de datos. |
| Control de versiones | Git y GitHub | Repositorio único para documentación y código fuente. |

Spring Data JPA completa la decisión de persistencia del stack original.

Las versiones implementadas son Angular 20, Spring Boot 3.5 y PostgreSQL 16;
las versiones exactas están fijadas en `package.json`, `pom.xml` y `docker-compose.yml`.

El despliegue productivo no forma parte del MVP.
Render y Railway fueron considerados en la propuesta inicial;
la elección dependerá de compatibilidad, límites y costos.
No se presupone un servicio gratuito permanente.

## 4. Organización del frontend

El frontend está organizado por funcionalidades.

### Vistas

- Inicio de sesión.
- Administración de usuarios.
- Administración de mesas.
- Administración de categorías y productos.
- Atención de mesas y carga de comandas.
- Pantalla de cocina.
- Pantalla de barra.
- Seguimiento y entrega de pedidos.
- Consulta de cuenta y registro del pago.

### Responsabilidades

- Mostrar la información correspondiente al rol.
- Capturar productos, cantidades y observaciones.
- Validar campos para orientar al usuario.
- Enviar solicitudes a la API.
- Mostrar errores y resultados de las operaciones.
- Consultar periódicamente los estados de los ítems.

Las validaciones de la interfaz no reemplazan las del backend.
Ocultar botones tampoco es una medida suficiente de autorización.

## 5. Capas del backend

| Capa | Responsabilidad |
|---|---|
| Controladores | Recibir solicitudes HTTP, validar su estructura y devolver respuestas. |
| DTO | Definir los datos de entrada y salida sin exponer directamente las entidades de persistencia. |
| Servicios | Aplicar reglas de negocio, coordinar operaciones y establecer transacciones. |
| Entidades | Representar los datos y relaciones persistentes. |
| Repositorios | Consultar y persistir información mediante Spring Data JPA. |
| Seguridad | Autenticar usuarios y verificar permisos por rol. |
| Manejo de errores | Convertir errores de validación y negocio en respuestas comprensibles. |

### Distribución

El backend está organizado por módulo funcional y, dentro de cada módulo,
se separan controladores, servicios, DTO, entidades y repositorios
según corresponda.

Esto mantiene juntas las partes de una funcionalidad y conserva
la separación de responsabilidades por capas.

No se duplican entidades compartidas entre módulos.

## 6. Reglas de negocio y transacciones

Los servicios son responsables de aplicar las reglas del README
y del modelo de datos.

Operaciones que se ejecutan en transacciones:

- Apertura de cuenta y ocupación de mesa.
- Creación de una comanda junto con todos sus ítems.
- Anulación de un ítem y registro de sus datos de auditoría.
- Registro del pago y cierre de la cuenta.

El backend impide operaciones incompatibles sobre los mismos
datos cuando varios usuarios trabajen simultáneamente.

Por ejemplo, una anulación debe verificar el estado vigente del ítem
dentro de la operación: no alcanza con el estado mostrado previamente
en la pantalla del mozo.

Para eso los repositorios toman bloqueos pesimistas (`PESSIMISTIC_WRITE`) sobre
las filas que cada operación modifica. Las pruebas de concurrencia del backend
verifican que dos operaciones simultáneas no se pisen.

La base de datos complementa estas validaciones mediante claves,
restricciones e índices. No todas las reglas quedan resueltas por el SQL.

## 7. Autenticación y autorización

Se utilizan los roles definidos en la propuesta:

| Rol | Acceso principal |
|---|---|
| ADMIN | Administración, registro de pagos y anulaciones reservadas al administrador. |
| MOZO | Atención de mesas, comandas, seguimiento, entrega y anulaciones permitidas. |
| COCINA | Consulta y actualización de ítems destinados a cocina. |
| BARRA | Consulta y actualización de ítems destinados a barra. |

- Las contraseñas se almacenan con hash BCrypt.
- El backend verifica la autenticación y los permisos.
- Los tokens JWT tienen vencimiento y validación de firma.
- No se incluyen contraseñas reales, claves de firma ni credenciales en Git.
- Las credenciales del entorno se configuran externamente, mediante `.env`.
- El frontend recibe únicamente los datos necesarios.
- Política de tokens: solo access token JWT HS256 con vencimiento de 12 h, sin refresh token.
  El front lo guarda en `sessionStorage` y el cierre de sesión lo borra; no hay lista de tokens revocados.

## 8. Actualización de estados

El MVP utiliza polling: las pantallas consultan periódicamente
la API para obtener cambios.

El intervalo es de 5 segundos durante el uso de las vistas de trabajo
y se configura en el environment del frontend.

Este intervalo no garantiza por sí mismo un tiempo máximo de respuesta:
también influyen la red y el procesamiento del servidor.

Las solicitudes periódicas se detienen al abandonar la vista
o cerrar la sesión, y se evitan solicitudes superpuestas.

WebSocket y las notificaciones sonoras quedan fuera del MVP,
como mejoras deseables.

## 9. Persistencia y evolución del esquema

Las entidades principales son:

- Usuario.
- Mesa.
- Categoría.
- Producto.
- Cuenta.
- Comanda.
- Ítem de comanda.
- Pago.

El diseño detallado se encuentra en
[modelo-datos.md](modelo-datos.md).

El archivo [esquema.sql](../database/esquema.sql) conserva
la estructura presentada en la segunda entrega.

El esquema vigente lo definen las migraciones Flyway del backend
(`backend/src/main/resources/db/migration`). Los cambios posteriores se
registran como nuevas migraciones, sin modificar migraciones
ya aplicadas.

Los datos históricos de consumos conservan nombre, precio y destino,
aunque cambie el catálogo.

## 10. Estructura del repositorio

La estructura vigente del repositorio se describe en la sección 10 del
[README principal](../README.md). `frontend/` contiene la aplicación Angular,
`backend/` la API Spring Boot y `docker-compose.yml` integra los tres servicios
para el entorno local.

## 11. Justificación y viabilidad

La arquitectura conserva el stack presentado por el equipo.

Un único backend simplifica el desarrollo, las transacciones y el
despliegue para un proyecto realizado por dos integrantes.

La separación por capas permite mantener las reglas de negocio
independientes de las pantallas y del manejo de solicitudes HTTP.

Según la matriz de conocimientos del README, Maximiliano cuenta con
mayor experiencia en Java, Spring Boot y Spring Security.
Mattia profundizó esas tecnologías con acompañamiento del equipo.

Se priorizó el circuito gastronómico principal; reportes, reservas y
comunicación mediante WebSocket quedan como mejoras posteriores al MVP.

## 12. Estado

La arquitectura descrita está implementada en el MVP y se ejecuta localmente
mediante Docker Compose. La prueba vertical planteada en el README se completó
y quedó marcada con el tag `v0.1-prueba-vertical`.

No hay un despliegue productivo; queda fuera del alcance del MVP.

## 13. Documentación relacionada

- [Presentación del proyecto](../README.md)
- [Diseño de base de datos](modelo-datos.md)
- [Módulos y prioridades](modulos.md)
- [Esquema SQL](../database/esquema.sql)
