import { CartaCanje } from './reportes/carta-canje';
import { Routes } from '@angular/router';
import { PanelSupervision } from './panel-supervision/panel-supervision';
import { AlertasSupervision } from './alertas/alertas-supervision';
import { CpmSupervision } from './cpm/cpm-supervision';
import { SeccionSupervision } from './seccion-supervision';
import { Existencias } from '../almacen/existencias/existencias';
import { SalidasRegistradas } from '../almacen/despacho/salidas-registradas/salidas-registradas';
import { MovimientosExternos } from '../almacen/movimientos-especiales/externos/movimientos-externos';
import { ReporteMermas } from './reportes/mermas/reporte-mermas';
import { ReporteCanjes } from './reportes/canjes/reporte-canjes';
import { ReporteExternos } from './reportes/externos/reporte-externos';
import { ComparacionIntelisis } from '../almacen/recepcion-almacen/intelisis/comparacion-intelisis';
import { roleGuard } from '../auth/role-guard';
import { DocumentosFirmados } from './documentos/documentos-firmados';
import { ExistenciasFarmacia } from '../farmacia/inventario/existencias/existencias-farmacia';
import { HojasBaja } from '../farmacia/hojas-baja/hojas-baja';
import { Trazabilidad } from '../farmacia/trazabilidad/trazabilidad';
import { Responsables } from '../farmacia/responsables/responsables';
import { ConsumoFuenteReporte } from './reportes/consumo-fuente';
import { EntradasSalidasReporte } from './reportes/entradas-salidas';
import { RecetasReporte } from './reportes/recetas-reporte';
import { ProveedoresReporte } from './proveedores/proveedores-reporte';
import { PartidasContrato } from './contratos/partidas-contrato';
import { ContratosLista } from './contratos/contratos-lista';
import { ConsumoContratos } from './contratos/consumo-contratos';
import { PedidosSupervision } from './pedidos/pedidos';
import { ModuloSigepa } from './seguimiento/modulo-sigepa';
import { SeguimientoSancionesComponent } from './seguimiento/seguimiento-sanciones.component';
import { BandejaRmComponent } from './recursos-materiales/bandeja/bandeja-rm.component';
import { ExpedienteRmComponent } from './recursos-materiales/expediente/expediente-rm.component';
import { RescisionContratosComponent } from './rescisiones/rescision-contratos.component';
import { BandejaRescisionesComponent } from './rescisiones/bandeja-rescisiones/bandeja-rescisiones.component';
import { ContratosGestionComponent } from './gestion/contratos-gestion/contratos-gestion.component';
import { PedidoEditorComponent } from './gestion/pedido-editor/pedido-editor.component';
import { CorreosComponent } from './correos/correos.component';
import { ProveedoresPropiosComponent } from './gestion/proveedores-propios/proveedores-propios.component';
import { AbastoReporte } from './reportes/abasto-reporte';
import { CaducadosReporte } from './reportes/caducados-reporte';
import { Bitacora } from './reportes/bitacora';
import { AlertasAuditoria } from './reportes/alertas-auditoria';
import { ErroresQuimicos } from './reportes/errores-quimicos';
import { FichaQuimico } from './reportes/ficha-quimico';
import { InventarioAuditoria } from './reportes/inventario-auditoria';
import { ResponsablesAuditoria } from './reportes/responsables-auditoria';
import { DatosCompra } from './reportes/datos-compra';
import { ReportesInstituto } from './reportes/reportes-instituto';
import { InventarioGenerico } from './reportes/inventario-generico';
import { RecetasClaveReporte } from './reportes/recetas-clave';

export const SUPERVISION_ROUTES: Routes = [
  { path: '', component: PanelSupervision, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  { path: 'alertas', component: AlertasSupervision, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  { path: 'cpm', component: CpmSupervision, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  // Consultas de solo lectura: las mismas pantallas que usa Almacén, sin sus acciones.
  {
    path: 'consultas',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'existencias' },
      { path: 'existencias', component: Existencias },
      { path: 'salidas', component: SalidasRegistradas },
      { path: 'prestamos', component: MovimientosExternos, data: { soloLectura: true } },
      // SICOMED contra Intelisis: avisos y diferencias en cajas (solo consulta).
      { path: 'intelisis', component: ComparacionIntelisis },
    ],
  },
  // HU57: pantallas de Farmacia de solo consulta (traen su propio menú, el de Supervisión).
  { path: 'farmacia', pathMatch: 'full', redirectTo: 'farmacia/existencias' },
  { path: 'farmacia/existencias', component: ExistenciasFarmacia, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  { path: 'farmacia/hojas-baja', component: HojasBaja, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  { path: 'farmacia/trazabilidad', component: Trazabilidad, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  { path: 'farmacia/responsables', component: Responsables, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  // Reportes que el documento de la Iteración 2 deja anunciados (HU18, HU19, HU20).
  {
    path: 'reportes',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'mermas' },
      { path: 'mermas', component: ReporteMermas },
      { path: 'canjes', component: ReporteCanjes },
      { path: 'instituciones', component: ReporteExternos },
      { path: 'documentos', component: DocumentosFirmados },
    ],
  },
  // HU62–HU69: reportes de auditoría.
  { path: 'auditoria/trazabilidad', component: Trazabilidad, canActivate: [roleGuard], data: { roles: ['SUPERVISION'] } },
  {
    path: 'auditoria',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'consumo-fuente' },
      { path: 'consumo-fuente', component: ConsumoFuenteReporte },
      { path: 'entradas-salidas', component: EntradasSalidasReporte },
      { path: 'recetas', component: RecetasReporte },
      { path: 'abasto', component: AbastoReporte },
      { path: 'caducados', component: CaducadosReporte },
      { path: 'bitacora', component: Bitacora },
      { path: 'alertas', component: AlertasAuditoria },
      { path: 'errores', component: ErroresQuimicos },
      { path: 'ficha', component: FichaQuimico },
      { path: 'responsables', component: ResponsablesAuditoria },
      { path: 'inventario', component: InventarioAuditoria },
    ],
  },
  // HU67–HU71: Transparencia y carta canje.
  {
    path: 'transparencia',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'datos-compra' },
      { path: 'datos-compra', component: DatosCompra },
      { path: 'instituto', component: ReportesInstituto },
      { path: 'inventario', component: InventarioGenerico },
      { path: 'recetas', component: RecetasClaveReporte },
      { path: 'carta-canje', component: CartaCanje },
    ],
  },
  // Proveedores de medicinas con contratos y sanciones (módulo de SIGEPA).
  {
    path: 'proveedores',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [
      { path: '', component: ProveedoresReporte },
      // Alta, cambio y baja de proveedores propios (los que no están en el ERP).
      { path: 'propios', component: ModuloSigepa, children: [{ path: '', component: ProveedoresPropiosComponent }] },
    ],
  },
  // Pedidos a proveedor con semáforo de entrega, lotes y sanciones (módulo de SIGEPA).
  {
    path: 'pedidos',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [
      { path: '', component: PedidosSupervision },
      // Pedidos propios: alta y cambio (los del ERP se ven de solo lectura).
      { path: 'nuevo', component: ModuloSigepa, children: [{ path: '', component: PedidoEditorComponent }] },
      { path: ':id/editar', component: ModuloSigepa, children: [{ path: '', component: PedidoEditorComponent }] },
    ],
  },
  // Seguimiento de sanciones (módulo de SIGEPA): oficios de Farmacia y el expediente de cada sanción hasta el pago.
  {
    path: 'seguimiento',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [{ path: '', component: ModuloSigepa, children: [{ path: '', component: SeguimientoSancionesComponent }] }],
  },
  // Pantallas de Recursos Materiales para las sanciones (módulo de SIGEPA). Van en Supervisión mientras SICOMED no tenga
  // el rol de Recursos Materiales; lo que se confirma aquí queda a nombre de RM con el usuario de la sesión.
  {
    path: 'recursos-materiales',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [{
      path: '', component: ModuloSigepa,
      children: [
        { path: '', component: BandejaRmComponent },
        { path: 'rescisiones', component: BandejaRescisionesComponent, data: { area: 'RECURSOS_MATERIALES' } },
        { path: ':id', component: ExpedienteRmComponent },
      ],
    }],
  },
  // Rescisión de contratos (módulo de SIGEPA): faltas por contrato, su evidencia y el trámite que inicia Farmacia.
  {
    path: 'rescisiones',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [{ path: '', component: ModuloSigepa, children: [{ path: '', component: RescisionContratosComponent }] }],
  },
  // Pantalla de Jurídico para las rescisiones de contratos formalizados. Va en Supervisión mientras SICOMED no tenga el
  // rol de Jurídico; lo que se registra aquí queda a nombre de Jurídico con el usuario de la sesión.
  {
    path: 'juridico',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [{
      path: '', component: ModuloSigepa,
      children: [{ path: '', component: BandejaRescisionesComponent, data: { area: 'JURIDICO' } }],
    }],
  },
  // Correos de SIGEPA: quién recibe los avisos de sanciones, consumo y rescisiones, y la bitácora de envíos.
  {
    path: 'correos',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [{ path: '', component: ModuloSigepa, children: [{ path: '', component: CorreosComponent }] }],
  },
  // Contratos (módulo de SIGEPA): partidas, contratos con sus condiciones de sanción y consumo.
  {
    path: 'contratos',
    component: SeccionSupervision,
    canActivate: [roleGuard],
    data: { roles: ['SUPERVISION'] },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'partidas' },
      { path: 'partidas', component: PartidasContrato },
      { path: 'lista', component: ContratosLista },
      { path: 'consumo', component: ConsumoContratos },
      // Contratos propios: alta, cambio y baja completos (los del ERP quedan de solo lectura).
      { path: 'gestion', component: ModuloSigepa, children: [{ path: '', component: ContratosGestionComponent }] },
    ],
  },
];
