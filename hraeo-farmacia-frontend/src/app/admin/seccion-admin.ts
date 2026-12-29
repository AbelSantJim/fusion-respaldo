import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { ROL_ETIQUETA, Session } from '../auth/session';
import { Topbar } from '../shared/topbar/topbar';
import { Sidebar } from '../shared/sidebar/sidebar';
import { ADMIN_MENU } from './admin-nav';

// Contenedor de las pantallas de Administración que no traen su propia barra (Correos, de SIGEPA): barra superior +
// menú del Administrador; la pantalla es una página hija.
@Component({
  selector: 'app-seccion-admin',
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
export class SeccionAdmin {
  protected readonly session = inject(Session);
  protected readonly rolEtiqueta = ROL_ETIQUETA;
  readonly items = ADMIN_MENU;
}
