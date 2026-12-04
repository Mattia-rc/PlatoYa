import { CurrencyPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { TagModule } from 'primeng/tag';
import { ApiError, Producto } from '../../core/http/api.models';
import { ApiService } from '../../core/http/api.service';

interface Linea { clave: number; producto: Producto; cantidad: number | null; observacion: string; }
interface ErrorEnvio { mensaje: string; detalles: string[]; }
interface ErrorApi { status: number; error?: ApiError; }

// El back responde 409 sin código tanto para la cuenta anulada como para el choque de numeración: solo el texto
// los distingue. Tiene que coincidir con el de Cuenta.registrarConsumo().
const MENSAJE_CUENTA_ANULADA ='No se pueden cargar comandas en una cuenta anulada.';

@Component({
  selector: 'app-comanda-page', standalone: true,
  imports: [CurrencyPipe, FormsModule, RouterLink, ButtonModule, InputNumberModule, InputTextModule, ProgressSpinnerModule, TagModule],
  templateUrl: './comanda-page.html', styleUrl: './comanda-page.css',
})
export class ComandaPage {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly cuentaId = Number(this.route.snapshot.paramMap.get('cuentaId'));
  protected readonly mesaNumero = this.leerMesa();
  protected readonly productos = signal<Producto[]>([]);
  protected readonly lineas = signal<Linea[]>([]);
  protected readonly cargando = signal(true);
  protected readonly errorCarga = signal(false);
  protected readonly enviando = signal(false);
  protected readonly error = signal<ErrorEnvio | null>(null);
  protected readonly cuentaCerrada = signal(false);
  protected readonly noDisponibles = signal<Set<number>>(new Set());

  protected readonly categorias = computed(() => {
    const grupos = new Map<string, Producto[]>();
    for (const producto of this.productos()) {
      grupos.set(producto.categoriaNombre, [...(grupos.get(producto.categoriaNombre) ?? []), producto]);
    }
    return [...grupos].map(([nombre, productos]) => ({ nombre, productos }));
  });
  protected readonly total = computed(() =>
    this.lineas().reduce((suma, linea) => suma + linea.producto.precio * (linea.cantidad ?? 0), 0));
  protected readonly puedeEnviar = computed(() =>
    this.lineas().length > 0
    && this.lineas().every((linea) => this.cantidadValida(linea.cantidad) && !this.noDisponibles().has(linea.producto.id))
    && !this.enviando());

  private siguienteClave = 1;

  constructor() {
    if (!Number.isInteger(this.cuentaId) || this.cuentaId < 1) {
      this.router.navigate(['/mozo']);
      return;
    }
    this.cargarProductos();
  }

  protected cargarProductos(): void {
    this.cargando.set(true);
    this.errorCarga.set(false);
    this.api.obtenerProductos().subscribe({
      next: (productos) => { this.productos.set(productos); this.cargando.set(false); },
      error: () => { this.errorCarga.set(true); this.cargando.set(false); },
    });
  }

  protected agregar(producto: Producto): void {
    this.lineas.update((lineas) => [...lineas, { clave: this.siguienteClave++, producto, cantidad: 1, observacion: '' }]);
  }

  protected quitar(linea: Linea): void {
    this.lineas.update((lineas) => lineas.filter((actual) => actual.clave !== linea.clave));
  }

  protected cambiar(linea: Linea, cambios: Partial<Linea>): void {
    this.lineas.update((lineas) => lineas.map((actual) => actual.clave === linea.clave ? { ...actual, ...cambios } : actual));
  }

  protected subtotal(linea: Linea): number {
    return linea.producto.precio * (linea.cantidad ?? 0);
  }

  protected enviar(): void {
    if (!this.puedeEnviar()) return;
    this.enviando.set(true);
    this.error.set(null);
    const items = this.lineas().map((linea) => ({
      productoId: linea.producto.id,
      cantidad: linea.cantidad!,
      observacion: linea.observacion.trim() || null,
    }));
    this.api.enviarComanda(this.cuentaId, { items }).subscribe({
      next: (comanda) => this.router.navigate(['/mozo'], {
        state: { comandaEnviada: { numero: comanda.numero, mesaNumero: this.mesaNumero } },
      }),
      error: (error: ErrorApi) => { this.enviando.set(false); this.manejarError(error); },
    });
  }

  private manejarError(error: ErrorApi): void {
    const mensaje = error.error?.mensaje ?? 'No se pudo enviar la comanda. Intentá de nuevo.';
    this.error.set({ mensaje, detalles: error.status === 400 ? Object.values(error.error?.detalles ?? {}) : [] });
    if (error.status === 409 && error.error?.codigo === 'RN-23') {
      this.marcarNoDisponibles();
    } else if (error.status === 404 || (error.status === 409 && error.error?.codigo === 'RN-04')
      || (error.status === 409 && mensaje === MENSAJE_CUENTA_ANULADA)) {
      this.cuentaCerrada.set(true);
    }
  }

  private marcarNoDisponibles(): void {
    this.api.obtenerProductos().subscribe({
      next: (productos) => {
        const vigentes = new Set(productos.map((producto) => producto.id));
        this.productos.set(productos);
        this.noDisponibles.set(new Set(this.lineas().map((linea) => linea.producto.id).filter((id) => !vigentes.has(id))));
      },
      error: () => this.error.update((actual) => actual && {
        ...actual,
        detalles: [...actual.detalles, 'No se pudo actualizar la carta para marcar los productos no disponibles. Recargá la pantalla.'],
      }),
    });
  }

  private cantidadValida(cantidad: number | null): boolean {
    return cantidad !== null && Number.isInteger(cantidad) && cantidad >= 1;
  }

  private leerMesa(): number | null {
    const mesa = Number(this.route.snapshot.queryParamMap.get('mesa'));
    return Number.isInteger(mesa) && mesa > 0 ? mesa : null;
  }
}
