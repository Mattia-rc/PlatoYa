# Frontend — PlatoYa

Aplicación web del MVP de PlatoYa, implementada con Angular 20, TypeScript, componentes standalone,
PrimeNG y estilos CSS.

## Funcionalidades

| Rol | Funcionalidades |
|---|---|
| ADMIN | Gestión de usuarios, mesas y catálogo; consulta de mesas y cuentas; anulaciones autorizadas; registro del pago. |
| MOZO | Apertura y atención de mesas, carga de comandas, seguimiento, entrega, anulaciones permitidas y solicitud de cuenta. |
| COCINA | Consulta de ítems destinados a cocina y transición a `EN_PREPARACION` y `LISTO`. |
| BARRA | Consulta de ítems destinados a barra y transición a `EN_PREPARACION` y `LISTO`. |

Las pantallas de preparación, seguimiento, mesas y cuenta se actualizan mediante polling. Los
permisos visuales se complementan con la autorización obligatoria del backend.

## Tecnologías

- Angular 20 y TypeScript 5.9.
- Componentes standalone y rutas lazy-loaded.
- PrimeNG 20, temas de PrimeNG y PrimeIcons.
- RxJS para peticiones, polling y actualización de estado.
- Jasmine y Karma para tests.
- CSS para estilos globales y por componente.

## Estructura

```text
src/app/
├── core/
│   ├── auth/       sesión, modelos y guards por rol
│   ├── http/       ApiService, contratos e interceptores JWT
│   └── polling/    actualización periódica y refresh manual
├── features/
│   ├── login/
│   ├── usuarios/
│   ├── mesas-admin/
│   ├── catalogo/
│   ├── mozo/       mesas, comanda, seguimiento y cuenta
│   └── sector/     cocina y barra
└── layout/         navegación y sesión
```

Todas las peticiones funcionales se centralizan en `ApiService`. El interceptor agrega el JWT
almacenado en `sessionStorage`. Los guards controlan navegación, pero el backend sigue siendo la
fuente de verdad para los permisos.

## Ejecutar en desarrollo

Requiere Node.js compatible con Angular 20 y las dependencias instaladas:

```bash
npm ci
npm start
```

La aplicación queda disponible en <http://localhost:4200>.

`environment.ts` utiliza mocks para trabajar sin backend. Los usuarios disponibles son `admin`,
`mozo`, `cocina` y `barra`, todos con contraseña `1234`.

## Ejecutar conectado al backend

El entorno recomendado se levanta desde la raíz del repositorio:

```bash
cp .env.example .env
docker compose up --build
```

El build de producción reemplaza el environment, desactiva los mocks y usa `/api`. nginx sirve los
archivos estáticos y redirige esas peticiones al servicio `backend`.

## Tests y build

```bash
npm test -- --watch=false
npm run build
```

En entornos sin interfaz gráfica se usa:

```bash
npm test -- --watch=false --browsers=ChromeHeadless
```

El resultado del build se genera en `dist/frontend`.

## Rutas principales

| Ruta | Roles |
|---|---|
| `/login` | Pública |
| `/mozo` | MOZO, ADMIN |
| `/mozo/cuentas/:cuentaId/comanda` | MOZO |
| `/mozo/cuentas/:cuentaId/items` | MOZO, ADMIN |
| `/mozo/cuentas/:cuentaId/cuenta` | MOZO, ADMIN |
| `/cocina` | COCINA |
| `/barra` | BARRA |
| `/usuarios` | ADMIN |
| `/mesas-admin` | ADMIN |
| `/catalogo` | ADMIN |

## Documentación relacionada

- [README principal](../README.md)
- [Backend](../backend/README.md)
- [Arquitectura](../docs/arquitectura.md)
- [Módulos funcionales](../docs/modulos.md)
