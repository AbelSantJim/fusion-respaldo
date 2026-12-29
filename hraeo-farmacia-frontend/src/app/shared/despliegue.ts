/**
 * Qué módulos muestra esta compilación.
 *
 * false (SICOMED completo): todo como siempre.
 * true (despliegue de solo SIGEPA): el menú y las rutas se limitan a los módulos de SIGEPA y a lo indispensable de
 * Administración (ver modulos-visibles.ts). Lo demás no se borra: solo se oculta.
 *
 * No se cambia a mano: `npm run build:sigepa` (configuración «sigepa» de angular.json) reemplaza este archivo por
 * despliegue.sigepa.ts.
 */
export const SOLO_SIGEPA: boolean = false;
