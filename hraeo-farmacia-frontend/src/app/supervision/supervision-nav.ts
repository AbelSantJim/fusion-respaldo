import { ItemMenu } from '../shared/sidebar/sidebar';

// Menú de Supervisión compartido por todas sus pantallas. Todo es de solo lectura:
// Supervisión consulta, no registra movimientos.
export const SUPERVISION_MENU: ItemMenu[] = [
  { etiqueta: 'Inicio', routerLink: '/supervision', icono: 'inicio' },
  { etiqueta: 'Alertas de stock', routerLink: '/supervision/alertas', icono: 'alertas' },
  { etiqueta: 'CPM por clave', routerLink: '/supervision/cpm', icono: 'grafica' },
  {
    etiqueta: 'Consultas',
    icono: 'consultas',
    routerLink: '/supervision/consultas',
    hijos: [
      { etiqueta: 'Existencias', routerLink: '/supervision/consultas/existencias' },
      { etiqueta: 'Salidas registradas', routerLink: '/supervision/consultas/salidas' },
      { etiqueta: 'Préstamos y transferencias', routerLink: '/supervision/consultas/prestamos' },
      { etiqueta: 'SICOMED contra Intelisis', routerLink: '/supervision/consultas/intelisis' },
    ],
  },
  {
    // HU57: lo de Farmacia, de solo consulta.
    // shortcut: Transparencia y Contabilidad ven aquí Surtidos y Trazabilidad aunque el servidor les niega los pacientes (403); ocultarlos si estorba.
    etiqueta: 'Farmacia',
    icono: 'ventanilla',
    routerLink: '/supervision/farmacia',
    hijos: [
      { etiqueta: 'Existencias de Farmacia', routerLink: '/supervision/farmacia/existencias' },
      { etiqueta: 'Surtidos y hojas de baja', routerLink: '/supervision/farmacia/hojas-baja' },
      { etiqueta: 'Trazabilidad', routerLink: '/supervision/farmacia/trazabilidad' },
      { etiqueta: 'Responsables por clave', routerLink: '/supervision/farmacia/responsables' },
    ],
  },
  // Proveedores de medicinas: contratos, pedidos y sanciones por atraso (módulo de SIGEPA).
  { etiqueta: 'Proveedores', routerLink: '/supervision/proveedores', icono: 'abasto' },
  {
    // Contratos de SIGEPA: partidas, contratos (con condiciones de sanción) y consumo.
    etiqueta: 'Contratos',
    icono: 'reportes',
    routerLink: '/supervision/contratos',
    hijos: [
      { etiqueta: 'Partidas de contrato', routerLink: '/supervision/contratos/partidas' },
      { etiqueta: 'Contratos', routerLink: '/supervision/contratos/lista' },
      { etiqueta: 'Consumo de contratos', routerLink: '/supervision/contratos/consumo' },
    ],
  },
  {
    // HU62–HU69: reportes de auditoría.
    etiqueta: 'Auditoría',
    icono: 'grafica',
    routerLink: '/supervision/auditoria',
    hijos: [
      { etiqueta: 'Consumo por fuente', routerLink: '/supervision/auditoria/consumo-fuente' },
      { etiqueta: 'Entradas y salidas', routerLink: '/supervision/auditoria/entradas-salidas' },
      { etiqueta: 'Recetas surtidas', routerLink: '/supervision/auditoria/recetas' },
    ],
  },
  {
    etiqueta: 'Reportes',
    icono: 'reportes',
    routerLink: '/supervision/reportes',
    hijos: [
      { etiqueta: 'Mermas por caducidad', routerLink: '/supervision/reportes/mermas' },
      { etiqueta: 'Trazabilidad de canjes', routerLink: '/supervision/reportes/canjes' },
      { etiqueta: 'Otras instituciones', routerLink: '/supervision/reportes/instituciones' },
      { etiqueta: 'Documentos firmados', routerLink: '/supervision/reportes/documentos' },
    ],
  },
];
