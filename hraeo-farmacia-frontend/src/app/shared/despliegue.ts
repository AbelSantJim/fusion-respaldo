/**
 * Compilación para un servidor con su propio nginx (el despliegue del 8091).
 *
 * false (normal): desde la misma computadora el frontend llama directo a http://localhost:8080 (ver api-config.ts).
 * true (`npm run build:sigepa`): siempre llama a /api, que su nginx reenvía a su backend. En el servidor del hospital
 * localhost:8080 es el backend de producción de SICOMED, y abrir la página ahí mismo no debe llegar a él.
 *
 * Las dos compilaciones muestran todos los módulos. No se cambia a mano: la configuración «sigepa» de angular.json
 * reemplaza este archivo por despliegue.sigepa.ts.
 */
export const API_POR_NGINX: boolean = false;
