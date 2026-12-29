import { Routes } from '@angular/router';
import { PanelAdmin } from './panel-admin/panel-admin';
import { GestionUsuarios } from './gestion-usuarios/gestion-usuarios';
import { FormularioUsuario } from './formulario-usuario/formulario-usuario';
import { RestablecerContrasena } from './restablecer-contrasena/restablecer-contrasena';
import { BitacoraUsuarios } from './bitacora/bitacora-usuarios';
import { roleGuard } from '../auth/role-guard';
import { SeccionAdmin } from './seccion-admin';
import { ModuloSigepa } from '../supervision/seguimiento/modulo-sigepa';
import { CorreosComponent } from '../supervision/correos/correos.component';

export const ADMIN_ROUTES: Routes = [
  { path: '', component: PanelAdmin, canActivate: [roleGuard], data: { roles: ['ADMIN'] } },
  { path: 'usuarios', component: GestionUsuarios, canActivate: [roleGuard], data: { roles: ['ADMIN'] } },
  { path: 'usuarios/nuevo', component: FormularioUsuario, canActivate: [roleGuard], data: { roles: ['ADMIN'] } },
  { path: 'usuarios/:id/editar', component: FormularioUsuario, canActivate: [roleGuard], data: { roles: ['ADMIN'] } },
  { path: 'bitacora', component: BitacoraUsuarios, canActivate: [roleGuard], data: { roles: ['ADMIN'] } },
  // Correos de SIGEPA (antes en Supervisión): quién recibe cada aviso, envíos a demanda, vista previa y bitácora.
  {
    path: 'correos',
    component: SeccionAdmin,
    canActivate: [roleGuard],
    data: { roles: ['ADMIN'] },
    children: [{ path: '', component: ModuloSigepa, children: [{ path: '', component: CorreosComponent }] }],
  },
  {
    path: 'usuarios/:id/restablecer-contrasena',
    component: RestablecerContrasena,
    canActivate: [roleGuard],
    data: { roles: ['ADMIN'] },
  },
];
