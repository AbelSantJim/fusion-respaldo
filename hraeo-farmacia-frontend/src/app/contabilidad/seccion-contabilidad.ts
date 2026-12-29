import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { ROL_ETIQUETA, Session } from '../auth/session';
import { Topbar } from '../shared/topbar/topbar';
import { Sidebar } from '../shared/sidebar/sidebar';
import { FARMACIA_MENU } from '../farmacia/farmacia-nav';
import { ALMACEN_MENU } from '../almacen/almacen-nav';

// Contenedor de Contabilidad (módulos de SIGEPA): barra superior + el menú del área de quien entra (Farmacia o
// Almacén); cada pantalla es una página hija.
@Component({
  selector: 'app-seccion-contabilidad',
  imports: [RouterOutlet, Topbar, Sidebar],
  template: `
    <div class="panel">
      <app-topbar
        [nombreCompleto]="session.usuarioActual()?.nombreCompleto ?? ''"
        [rol]="rolEtiqueta[session.usuarioActual()!.rol]"
      />
      <div class="shell">
        <app-sidebar [items]="items" />
        <main class="main">
          <div class="reception-page">
            <router-outlet />
          </div>
        </main>
      </div>
    </div>
  `,
  styleUrl: '../almacen/recepcion-almacen/recepcion-almacen.css',
})
export class SeccionContabilidad {
  protected readonly session = inject(Session);
  protected readonly rolEtiqueta = ROL_ETIQUETA;
  readonly items = this.session.usuarioActual()?.rol === 'ALMACEN' ? ALMACEN_MENU : FARMACIA_MENU;
}
