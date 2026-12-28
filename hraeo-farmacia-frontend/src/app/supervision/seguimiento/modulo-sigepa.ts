import { Component, ViewEncapsulation } from '@angular/core';
import { RouterOutlet } from '@angular/router';

/**
 * Contenedor de las pantallas que vienen de SIGEPA tal cual (Seguimiento de sanciones y Recursos Materiales): carga sus
 * estilos globales, anidados bajo .mod-sigepa, sin encapsulación para que lleguen a los componentes hijos.
 */
@Component({
  selector: 'app-modulo-sigepa',
  imports: [RouterOutlet],
  template: `<div class="mod-sigepa"><router-outlet /></div>`,
  styleUrl: './sigepa-comun.scss',
  encapsulation: ViewEncapsulation.None,
})
export class ModuloSigepa {}
