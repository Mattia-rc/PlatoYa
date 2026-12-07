import { Routes } from '@angular/router';
import { authGuard, guestGuard, roleGuard } from './core/auth/auth.guard';

export const routes: Routes = [
  { path: 'login', canActivate: [guestGuard], loadComponent: () => import('./features/login/login').then((m) => m.Login) },
  {
    path: '', canActivate: [authGuard], loadComponent: () => import('./layout/app-layout').then((m) => m.AppLayout),
    children: [
      { path: 'mozo', canActivate: [roleGuard(['MOZO', 'ADMIN'])], loadComponent: () => import('./features/mozo/mozo-dashboard').then((m) => m.MozoDashboard) },
      { path: 'cocina', canActivate: [roleGuard(['COCINA'])], loadComponent: () => import('./features/sector/sector-dashboard').then((m) => m.SectorDashboard), data: { sector: 'COCINA' } },
      { path: 'barra', canActivate: [roleGuard(['BARRA'])], loadComponent: () => import('./features/sector/sector-dashboard').then((m) => m.SectorDashboard), data: { sector: 'BARRA' } },
      { path: 'usuarios', canActivate: [roleGuard(['ADMIN'])], loadComponent: () => import('./features/usuarios/usuarios-page').then((m) => m.UsuariosPage) },
      { path: 'mesas-admin', canActivate: [roleGuard(['ADMIN'])], loadComponent: () => import('./features/mesas-admin/mesas-admin-page').then((m) => m.MesasAdminPage) },
      { path: 'catalogo', canActivate: [roleGuard(['ADMIN'])], loadComponent: () => import('./features/catalogo/catalogo-page').then((m) => m.CatalogoPage) },
      { path: 'mozo/cuentas/:cuentaId/comanda', canActivate: [roleGuard(['MOZO'])], loadComponent: () => import('./features/mozo/comanda-page').then((m) => m.ComandaPage) },
      { path: 'mozo/cuentas/:cuentaId/items', canActivate: [roleGuard(['MOZO', 'ADMIN'])], loadComponent: () => import('./features/mozo/seguimiento-page').then((m) => m.SeguimientoPage) },
      { path: 'mozo/cuentas/:cuentaId/cuenta', canActivate: [roleGuard(['MOZO', 'ADMIN'])], loadComponent: () => import('./features/mozo/cuenta-page').then((m) => m.CuentaPage) },
      { path: '', pathMatch: 'full', redirectTo: 'mozo' },
    ],
  },
  { path: '**', redirectTo: '' },
];
