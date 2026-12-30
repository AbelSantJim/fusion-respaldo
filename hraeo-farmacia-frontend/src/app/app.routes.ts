import { Routes } from '@angular/router';
import { puestoGuard } from './supervision/supervision-nav';
import { PaginaError } from './shared/pagina-error/pagina-error';
import { moduloVisibleGuard } from './shared/modulos-visibles';

// moduloVisibleGuard: en el despliegue de solo SIGEPA (shared/despliegue.ts) las pantallas de SICOMED se ocultan; sin
// él no hace nada.
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'login' },
  {
    path: '',
    loadChildren: () => import('./auth/auth.routes').then((m) => m.AUTH_ROUTES),
  },
  {
    path: 'almacen',
    canActivateChild: [moduloVisibleGuard],
    loadChildren: () => import('./almacen/almacen.routes').then((m) => m.ALMACEN_ROUTES),
  },
  {
    path: 'farmacia',
    canActivateChild: [moduloVisibleGuard],
    loadChildren: () => import('./farmacia/farmacia.routes').then((m) => m.FARMACIA_ROUTES),
  },
  {
    // Contabilidad (módulos de SIGEPA): puesto AUXILIAR_CONTABILIDAD de Farmacia o Almacén.
    path: 'contabilidad',
    canActivateChild: [moduloVisibleGuard],
    loadChildren: () => import('./contabilidad/contabilidad.routes').then((m) => m.CONTABILIDAD_ROUTES),
  },
  {
    path: 'supervision',
    canActivateChild: [moduloVisibleGuard, puestoGuard],
    loadChildren: () => import('./supervision/supervision.routes').then((m) => m.SUPERVISION_ROUTES),
  },
  {
    path: 'admin',
    canActivateChild: [moduloVisibleGuard],
    loadChildren: () => import('./admin/admin.routes').then((m) => m.ADMIN_ROUTES),
  },
  // Páginas de error de todo el sistema.
  { path: 'sin-acceso', component: PaginaError, data: { tipo: 'sin-acceso' } },
  { path: 'error-sistema', component: PaginaError, data: { tipo: 'error-sistema' } },
  { path: 'sin-conexion', component: PaginaError, data: { tipo: 'sin-conexion' } },
  { path: '**', component: PaginaError, data: { tipo: 'no-encontrada' } },
];
