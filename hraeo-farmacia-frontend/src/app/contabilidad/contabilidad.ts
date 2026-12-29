import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Session } from '../auth/session';
import { ItemMenu } from '../shared/sidebar/sidebar';

/**
 * Contabilidad (módulos de SIGEPA): proveedores, contratos, pedidos, seguimiento de sanciones y rescisión de contratos,
 * con sus altas y cambios. Los lleva el puesto AUXILIAR_CONTABILIDAD de Farmacia y de Almacén (28/12/2026); Supervisión
 * ya no. Las pantallas viven en /contabilidad/... y cada quien las ve con el menú de su área.
 */
export const PUESTOS_CONTABILIDAD = ['AUXILIAR_CONTABILIDAD'];
export const ROLES_CONTABILIDAD = ['FARMACIA', 'ALMACEN'];

/**
 * Va después de roleGuard (que ya revisó sesión, contraseña, políticas y que el rol sea Farmacia o Almacén): solo deja
 * pasar al puesto de Contabilidad. Igual que roleGuard, es para la experiencia; el backend lo vuelve a revisar
 * (ServicioPermisos.RUTAS_CONTABILIDAD).
 */
export const contabilidadGuard: CanActivateFn = () => {
  const puesto = inject(Session).usuarioActual()?.puesto ?? '';
  return PUESTOS_CONTABILIDAD.includes(puesto) ? true : inject(Router).parseUrl('/sin-acceso');
};

/** Grupos de Contabilidad al final del menú de Farmacia y del de Almacén; solo los ve el puesto de Contabilidad. */
export const MENU_CONTABILIDAD: ItemMenu[] = [
  {
    etiqueta: 'Proveedores',
    routerLink: '/contabilidad/proveedores',
    icono: 'abasto',
    puestos: PUESTOS_CONTABILIDAD,
    hijos: [
      { etiqueta: 'Proveedores', routerLink: '/contabilidad/proveedores' },
      { etiqueta: 'Proveedores propios', routerLink: '/contabilidad/proveedores/propios' },
    ],
  },
  {
    etiqueta: 'Contratos',
    routerLink: '/contabilidad/contratos',
    icono: 'reportes',
    puestos: PUESTOS_CONTABILIDAD,
    hijos: [
      { etiqueta: 'Partidas de contrato', routerLink: '/contabilidad/contratos/partidas' },
      { etiqueta: 'Contratos', routerLink: '/contabilidad/contratos/lista' },
      { etiqueta: 'Consumo de contratos', routerLink: '/contabilidad/contratos/consumo' },
      { etiqueta: 'Gestión de contratos', routerLink: '/contabilidad/contratos/gestion' },
    ],
  },
  {
    etiqueta: 'Pedidos',
    routerLink: '/contabilidad/pedidos',
    icono: 'recepcion',
    puestos: PUESTOS_CONTABILIDAD,
    hijos: [
      { etiqueta: 'Pedidos', routerLink: '/contabilidad/pedidos' },
      { etiqueta: 'Nuevo pedido', routerLink: '/contabilidad/pedidos/nuevo' },
    ],
  },
  {
    etiqueta: 'Sanciones',
    icono: 'alertas',
    puestos: PUESTOS_CONTABILIDAD,
    hijos: [
      { etiqueta: 'Seguimiento de sanciones', routerLink: '/contabilidad/seguimiento' },
      { etiqueta: 'Rescisión de contratos', routerLink: '/contabilidad/rescisiones' },
    ],
  },
];
