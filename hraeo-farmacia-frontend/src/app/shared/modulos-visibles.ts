import { inject } from '@angular/core';
import { CanActivateChildFn, Router } from '@angular/router';
import { Rol, Session } from '../auth/session';
import { PUESTOS_CONTABILIDAD } from '../contabilidad/contabilidad';
import { SOLO_SIGEPA } from './despliegue';

/**
 * Pantallas que se ven en el despliegue de solo SIGEPA (SOLO_SIGEPA): los módulos de SIGEPA y, de Administración, lo
 * indispensable para dar de alta a las personas (Usuarios y su Bitácora) y los Correos. Todo lo demás de SICOMED sigue
 * en el código, pero no sale en el menú y sus rutas llevan a la pantalla de inicio de quien entra.
 */
export const RUTAS_SIGEPA: readonly string[] = [
  '/contabilidad',
  '/supervision/recursos-materiales',
  '/supervision/recursos-financieros',
  '/supervision/juridico',
  '/admin/usuarios',
  '/admin/bitacora',
  '/admin/correos',
];

/** La ruta se muestra en esta compilación (sin SOLO_SIGEPA, todas). */
export function rutaVisible(url: string): boolean {
  if (!SOLO_SIGEPA) return true;
  const ruta = url.split(/[?#]/)[0];
  return RUTAS_SIGEPA.some((prefijo) => ruta === prefijo || ruta.startsWith(`${prefijo}/`));
}

/**
 * Pantalla de inicio en el despliegue de solo SIGEPA (el Inicio de cada área es de SICOMED y queda oculto). Quien no
 * tiene ningún módulo de SIGEPA (p. ej. un puesto de Farmacia que no es de Contabilidad) va a «Sin acceso».
 */
export function inicioSigepa(rol: Rol, puesto: string): string {
  switch (rol) {
    case 'FARMACIA':
    case 'ALMACEN':
      return PUESTOS_CONTABILIDAD.includes(puesto) ? '/contabilidad/seguimiento' : '/sin-acceso';
    case 'SUPERVISION':
      return '/supervision/recursos-materiales';
    case 'ADMIN':
      return '/admin/usuarios';
    default:
      return '/sin-acceso';
  }
}

/**
 * En el despliegue de solo SIGEPA, una ruta oculta (escrita a mano, una liga vieja o el Inicio al entrar) lleva a la
 * pantalla de inicio de quien entra. Sin SOLO_SIGEPA no hace nada. Va en las secciones de app.routes.ts; la sesión y
 * el rol los siguen revisando los guards de cada sección.
 */
export const moduloVisibleGuard: CanActivateChildFn = (_ruta, estado) => {
  if (rutaVisible(estado.url)) return true;
  const usuario = inject(Session).usuarioActual();
  if (!usuario) return true;
  return inject(Router).parseUrl(inicioSigepa(usuario.rol, usuario.puesto ?? ''));
};
