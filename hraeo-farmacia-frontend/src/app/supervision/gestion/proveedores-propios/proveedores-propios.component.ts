import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ProveedoresGestionService } from '../gestion.service';
import { DatosProveedor, ProveedorPropio } from '../proveedores-gestion.models';

const RFC = /^[A-ZÑ&]{3,4}\d{6}[A-Z0-9]{3}$/;
const CORREO = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

interface Editor extends DatosProveedor { id: number | null; }

/**
 * Proveedores propios (capturados en la plataforma, clave SIS-00001): los que aún no existen en el ERP. Con su clave se
 * ligan a los contratos y pedidos propios. Los del ERP no se tocan aquí.
 */
@Component({
  selector: 'app-proveedores-propios',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './proveedores-propios.component.html',
  styleUrl: '../contratos-gestion/contratos-gestion.component.scss'
})
export class ProveedoresPropiosComponent implements OnInit, OnDestroy {
  proveedores: ProveedorPropio[] = [];
  busqueda = '';
  cargando = false;
  error: string | null = null;
  aviso: string | null = null;
  editor: Editor | null = null;
  guardando = false;

  private readonly api = inject(ProveedoresGestionService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly subs = new Subscription();

  ngOnInit(): void { this.consultar(); }
  ngOnDestroy(): void { this.subs.unsubscribe(); }

  consultar(): void {
    this.cargando = true;
    this.error = null;
    this.subs.add(this.api.listar(this.busqueda).subscribe({
      next: p => { this.proveedores = p; this.cargando = false; this.cdr.markForCheck(); },
      error: e => { this.error = this.mensaje(e, 'No fue posible consultar los proveedores.'); this.cargando = false; this.cdr.markForCheck(); }
    }));
  }

  nuevo(): void {
    this.editor = { id: null, nombre: '', rfc: '', contacto: '', correo: '', telefono: '', domicilio: '', notas: '' };
    this.error = null;
  }

  editar(p: ProveedorPropio): void {
    this.editor = { id: p.id, nombre: p.nombre, rfc: p.rfc ?? '', contacto: p.contacto ?? '', correo: p.correo ?? '',
      telefono: p.telefono ?? '', domicilio: p.domicilio ?? '', notas: p.notas ?? '' };
    this.error = null;
  }

  cancelar(): void { this.editor = null; this.error = null; }

  guardar(): void {
    const e = this.editor;
    if (!e || this.guardando) return;
    const limpio = (v: string | null) => (v ?? '').trim() || null;
    const datos: DatosProveedor = {
      nombre: e.nombre.trim(), rfc: limpio(e.rfc)?.toUpperCase() ?? null, contacto: limpio(e.contacto), correo: limpio(e.correo),
      telefono: limpio(e.telefono), domicilio: limpio(e.domicilio), notas: limpio(e.notas)
    };
    if (!datos.nombre) { this.error = 'Escribe el nombre del proveedor.'; return; }
    if (datos.rfc && !RFC.test(datos.rfc)) { this.error = 'El RFC no tiene el formato correcto (12 o 13 caracteres).'; return; }
    if (datos.correo && !CORREO.test(datos.correo)) { this.error = 'El correo no es válido.'; return; }
    this.guardando = true;
    this.error = null;
    const peticion = e.id === null ? this.api.crear(datos) : this.api.actualizar(e.id, datos);
    this.subs.add(peticion.subscribe({
      next: p => {
        this.guardando = false;
        this.editor = null;
        this.aviso = e.id === null ? `Proveedor ${p.clave} creado.` : `Proveedor ${p.clave} actualizado.`;
        this.consultar();
      },
      error: err => { this.guardando = false; this.error = this.mensaje(err, 'No fue posible guardar el proveedor.'); this.cdr.markForCheck(); }
    }));
  }

  baja(p: ProveedorPropio): void {
    if (!confirm(`¿Dar de baja al proveedor ${p.clave} · ${p.nombre}?`)) return;
    this.subs.add(this.api.baja(p.id).subscribe({
      next: () => { this.aviso = `Proveedor ${p.clave} dado de baja.`; this.consultar(); },
      error: e => { this.error = this.mensaje(e, 'No fue posible dar de baja al proveedor.'); this.cdr.markForCheck(); }
    }));
  }

  private mensaje(e: { error?: { mensaje?: string } }, porOmision: string): string {
    return e?.error?.mensaje || porOmision;
  }
}
