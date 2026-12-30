import { API_POR_NGINX } from './shared/despliegue';

// Dirección del backend.
// - Desde la misma computadora (localhost) se llama directo a http://localhost:8080,
//   como siempre; funciona con cualquier `ng serve`.
// - Desde otro dispositivo (por ejemplo un celular en la misma red) se usa /api, que
//   `ng serve` reenvía al backend de la computadora (ver proxy.conf.json). Para eso
//   el servidor se arranca con `npm run start:red`.
// - La compilación del 8091 (API_POR_NGINX) siempre usa /api (su nginx lo reenvía a su backend): en el servidor del
//   hospital el localhost:8080 es el backend de SICOMED, y abrir la página ahí mismo no debe llegar a él.
const enEstaComputadora = ['localhost', '127.0.0.1'].includes(globalThis.location?.hostname ?? 'localhost');

export const API_BASE_URL = enEstaComputadora && !API_POR_NGINX ? 'http://localhost:8080/api' : '/api';
