import { Type } from '@angular/core';
import { Routes } from '@angular/router';
import { roleGuard } from '../auth/role-guard';
import { contabilidadGuard, ROLES_CONTABILIDAD } from './contabilidad';
import { SeccionContabilidad } from './seccion-contabilidad';
import { ModuloSigepa } from '../supervision/seguimiento/modulo-sigepa';
import { ProveedoresReporte } from '../supervision/proveedores/proveedores-reporte';
import { ProveedoresPropiosComponent } from '../supervision/gestion/proveedores-propios/proveedores-propios.component';
import { PartidasContrato } from '../supervision/contratos/partidas-contrato';
import { ContratosLista } from '../supervision/contratos/contratos-lista';
import { ConsumoContratos } from '../supervision/contratos/consumo-contratos';
import { ContratosGestionComponent } from '../supervision/gestion/contratos-gestion/contratos-gestion.component';
import { PedidosSupervision } from '../supervision/pedidos/pedidos';
import { PedidoEditorComponent } from '../supervision/gestion/pedido-editor/pedido-editor.component';
import { SeguimientoSancionesComponent } from '../supervision/seguimiento/seguimiento-sanciones.component';
import { RescisionContratosComponent } from '../supervision/rescisiones/rescision-contratos.component';

// Contabilidad (módulos de SIGEPA; antes en Supervisión): puesto AUXILIAR_CONTABILIDAD de Farmacia o de Almacén.
const CONTABILIDAD = { component: SeccionContabilidad, canActivate: [roleGuard, contabilidadGuard], data: { roles: ROLES_CONTABILIDAD } };
const sigepa = (component: Type<unknown>) => ({ component: ModuloSigepa, children: [{ path: '', component }] });

export const CONTABILIDAD_ROUTES: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'pedidos' },
  {
    path: 'proveedores', ...CONTABILIDAD,
    children: [
      { path: '', component: ProveedoresReporte },
      // Alta, cambio y baja de proveedores propios (los que no están en el ERP).
      { path: 'propios', ...sigepa(ProveedoresPropiosComponent) },
    ],
  },
  {
    path: 'contratos', ...CONTABILIDAD,
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'partidas' },
      { path: 'partidas', component: PartidasContrato },
      { path: 'lista', component: ContratosLista },
      { path: 'consumo', component: ConsumoContratos },
      // Contratos propios: alta, cambio y baja completos (los del ERP quedan de solo lectura).
      { path: 'gestion', ...sigepa(ContratosGestionComponent) },
    ],
  },
  {
    path: 'pedidos', ...CONTABILIDAD,
    children: [
      { path: '', component: PedidosSupervision },
      // Pedidos propios: alta y cambio (los del ERP se ven de solo lectura).
      { path: 'nuevo', ...sigepa(PedidoEditorComponent) },
      { path: ':id/editar', ...sigepa(PedidoEditorComponent) },
    ],
  },
  // Seguimiento de sanciones: oficios y el expediente de cada sanción hasta el pago.
  { path: 'seguimiento', ...CONTABILIDAD, children: [{ path: '', ...sigepa(SeguimientoSancionesComponent) }] },
  // Rescisión de contratos: faltas por contrato, su evidencia y el trámite que inicia Farmacia.
  { path: 'rescisiones', ...CONTABILIDAD, children: [{ path: '', ...sigepa(RescisionContratosComponent) }] },
];
