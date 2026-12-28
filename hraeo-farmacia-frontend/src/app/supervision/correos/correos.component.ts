import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import {
  CategoriaCorreo, ConfiguracionCorreos, CorreosService, PaginaEnvios, ResultadoEnvio, UsuarioCorreos
} from './correos.service';

/**
 * Correos de SIGEPA: qué correos recibe cada usuario de SICOMED (con el correo de su cuenta), vista previa, envíos a
 * demanda y bitácora de envíos.
 */
@Component({
  selector: 'app-correos',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './correos.component.html',
  styleUrl: '../gestion/contratos-gestion/contratos-gestion.component.scss'
})
export class CorreosComponent implements OnInit, OnDestroy {
  config: ConfiguracionCorreos | null = null;
  usuarios: UsuarioCorreos[] = [];
  bitacora: PaginaEnvios | null = null;
  busqueda = '';
  error: string | null = null;
  aviso: string | null = null;
  ocupado = false;
  /** Destinatario elegido para «Enviarme una prueba» por categoría. */
  pruebaA: Record<string, number | null> = {};

  private readonly api = inject(CorreosService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly subs = new Subscription();

  ngOnInit(): void {
    this.subs.add(this.api.configuracion().subscribe({
      next: c => { this.config = c; this.cdr.markForCheck(); },
      error: e => this.fallo(e, 'No fue posible leer la configuración de correos.')
    }));
    this.cargarUsuarios();
    this.cargarBitacora(0);
  }

  ngOnDestroy(): void { this.subs.unsubscribe(); }

  get categorias(): CategoriaCorreo[] { return this.config?.categorias ?? []; }

  get filtrados(): UsuarioCorreos[] {
    const q = this.busqueda.trim().toLowerCase();
    return q ? this.usuarios.filter(u => `${u.nombre} ${u.nombreUsuario} ${u.correo} ${u.rol}`.toLowerCase().includes(q))
      : this.usuarios;
  }

  suscritos(codigo: string): UsuarioCorreos[] { return this.usuarios.filter(u => u.categorias.includes(codigo)); }

  cargarUsuarios(): void {
    this.subs.add(this.api.usuarios().subscribe({
      next: u => { this.usuarios = u; this.cdr.markForCheck(); },
      error: e => this.fallo(e, 'No fue posible consultar los usuarios.')
    }));
  }

  cargarBitacora(pagina: number): void {
    this.subs.add(this.api.envios(pagina).subscribe({
      next: b => { this.bitacora = b; this.cdr.markForCheck(); },
      error: e => this.fallo(e, 'No fue posible consultar la bitácora.')
    }));
  }

  cambiar(u: UsuarioCorreos, codigo: string, activo: boolean): void {
    const nuevas = activo ? [...u.categorias, codigo] : u.categorias.filter(c => c !== codigo);
    this.subs.add(this.api.asignar(u.id, nuevas).subscribe({
      next: r => { Object.assign(u, r); this.aviso = `Correos de ${u.nombre} actualizados.`; this.cdr.markForCheck(); },
      error: e => { this.fallo(e, 'No fue posible guardar.'); this.cargarUsuarios(); }
    }));
  }

  vistaPrevia(c: CategoriaCorreo): void {
    const ventana = window.open('', '_blank');
    this.subs.add(this.api.vistaPrevia(c.codigo).subscribe({
      next: html => {
        if (!ventana) { this.error = 'El navegador bloqueó la ventana de la vista previa.'; this.cdr.markForCheck(); return; }
        ventana.document.open();
        ventana.document.write(html);
        ventana.document.close();
      },
      error: e => { ventana?.close(); this.fallo(e, 'No fue posible armar la vista previa.'); }
    }));
  }

  prueba(c: CategoriaCorreo): void {
    const id = this.pruebaA[c.codigo];
    if (!id) { this.error = 'Elige a quién mandarle la prueba.'; return; }
    this.correr(this.api.prueba(c.codigo, id), c);
  }

  programado(c: CategoriaCorreo): void {
    if (!confirm(`¿Correr ahora el envío de «${c.etiqueta}»? Solo les llega a quienes aún no lo reciben en este periodo.`)) return;
    this.correr(this.api.programado(c.codigo), c);
  }

  todos(c: CategoriaCorreo): void {
    if (!confirm(`¿Mandar «${c.etiqueta}» ahora a todos los asignados, aunque ya lo hayan recibido?`)) return;
    this.correr(this.api.todos(c.codigo), c);
  }

  private correr(peticion: ReturnType<CorreosService['todos']>, c: CategoriaCorreo): void {
    this.ocupado = true;
    this.error = null;
    this.subs.add(peticion.subscribe({
      next: (r: ResultadoEnvio) => {
        this.ocupado = false;
        this.aviso = r.mensaje ?? `«${c.etiqueta}»: ${r.enviados} enviados, ${r.errores} con error, ${r.omitidos} omitidos `
          + `(${r.elementos} elementos en el correo).`;
        this.cargarBitacora(0);
      },
      error: e => { this.ocupado = false; this.fallo(e, 'No fue posible enviar.'); }
    }));
  }

  etiqueta(codigo: string): string { return this.categorias.find(c => c.codigo === codigo)?.etiqueta ?? codigo; }

  private fallo(e: { error?: { mensaje?: string } }, porOmision: string): void {
    this.error = e?.error?.mensaje || porOmision;
    this.cdr.markForCheck();
  }
}
