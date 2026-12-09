import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { TagModule } from 'primeng/tag';
import { TextareaModule } from 'primeng/textarea';
import { EMPTY, Subject } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ApiService } from '../../core/http/api.service';
import { EstadoItem, ItemSeguimiento } from '../../core/http/api.models';
import { PollingService } from '../../core/polling/polling.service';

interface GrupoComanda { id: number; numero: number; fechaEnvio: string; items: ItemSeguimiento[]; }

@Component({
  selector: 'app-seguimiento-page',
  standalone: true,
  imports: [DatePipe, FormsModule, RouterLink, ButtonModule, DialogModule, ProgressSpinnerModule, TagModule, TextareaModule],
  templateUrl: './seguimiento-page.html',
  styleUrl: './seguimiento-page.css',
})
export class SeguimientoPage {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly polling = inject(PollingService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly route = inject(ActivatedRoute);
  private readonly refrescar$ = new Subject<void>();
  protected readonly cuentaId = Number(this.route.snapshot.paramMap.get('cuentaId'));
  private readonly mesaQuery = Number(this.route.snapshot.queryParamMap.get('mesa')) || null;
  protected readonly items = signal<ItemSeguimiento[]>([]);
  protected readonly cargando = signal(true);
  protected readonly errorCarga = signal('');
  protected readonly errorAccion = signal('');
  protected readonly cuentaInexistente = signal(false);
  protected readonly procesando = signal<Set<number>>(new Set());
  protected readonly esAdmin = computed(() => this.auth.currentUser()?.rol === 'ADMIN');
  protected readonly itemAAnular = signal<ItemSeguimiento | null>(null);
  protected readonly motivo = signal('');
  protected readonly anulando = signal(false);
  protected readonly errorDialogo = signal('');
  // Se busca en items() para que un refresh con el diálogo abierto actualice el estado y la regla del motivo.
  protected readonly itemDialogo = computed(() => {
    const elegido = this.itemAAnular();
    return elegido ? (this.items().find((item) => item.id === elegido.id) ?? elegido) : null;
  });
  protected readonly motivoObligatorio = computed(() => this.itemDialogo()?.fechaPreparacion != null);
  protected readonly puedeConfirmar = computed(() =>
    !this.anulando() && !(this.motivoObligatorio() && this.motivo().trim() === ''));
  protected readonly mesaNumero = computed(() => this.mesaQuery ?? this.items()[0]?.mesaNumero ?? null);
  protected readonly grupos = computed<GrupoComanda[]>(() => {
    const grupos = new Map<number, GrupoComanda>();
    for (const item of this.items()) {
      const grupo = grupos.get(item.comandaId) ?? { id: item.comandaId, numero: item.numeroComanda, fechaEnvio: item.fechaEnvio, items: [] };
      grupo.items.push(item);
      grupos.set(item.comandaId, grupo);
    }
    return [...grupos.values()];
  });
  protected readonly resumen = computed(() => ({
    total: this.items().length,
    enCurso: this.items().filter((item) => item.estado === 'PENDIENTE' || item.estado === 'EN_PREPARACION').length,
    listos: this.items().filter((item) => item.estado === 'LISTO').length,
    entregados: this.items().filter((item) => item.estado === 'ENTREGADO').length,
    anulados: this.items().filter((item) => item.estado === 'ANULADO').length,
  }));

  constructor() {
    if (!Number.isInteger(this.cuentaId) || this.cuentaId <= 0) {
      void inject(Router).navigateByUrl('/mozo');
      return;
    }
    this.polling.poll(
      () => this.cuentaInexistente() ? EMPTY : this.api.obtenerItemsCuenta(this.cuentaId),
      this.destroyRef,
      (error: unknown) => {
        this.cargando.set(false);
        if (error instanceof HttpErrorResponse && error.status === 404) {
          this.cuentaInexistente.set(true);
          this.errorCarga.set('La cuenta no existe. Volvé al listado de mesas para seleccionar una cuenta activa.');
          return;
        }
        this.errorCarga.set('No se pudo actualizar el pedido. Se reintentará automáticamente.');
      },
      this.refrescar$,
    ).subscribe((items) => {
      this.items.set(items);
      this.cargando.set(false);
      this.errorCarga.set('');
    });
  }

  protected entregar(item: ItemSeguimiento): void {
    if (item.estado !== 'LISTO' || this.procesando().has(item.id)) return;
    this.errorAccion.set('');
    this.procesando.update((actuales) => new Set(actuales).add(item.id));
    this.api.entregarItem(item.id).subscribe({
      next: () => {
        this.quitarProcesando(item.id);
        this.refrescar$.next();
      },
      error: (error: HttpErrorResponse) => {
        this.errorAccion.set(error.status === 409
          ? 'El ítem ya no está listo; puede que otro mozo lo haya entregado.'
          : (error.error?.mensaje ?? `No se pudo entregar ${item.nombreProducto}.`));
        this.quitarProcesando(item.id);
        this.refrescar$.next();
      },
    });
  }

  protected puedeAnular(item: ItemSeguimiento): boolean {
    if (this.esAdmin()) return item.estado !== 'ANULADO' && item.estado !== 'ENTREGADO';
    return item.estado === 'PENDIENTE' || item.estado === 'EN_PREPARACION';
  }

  protected abrirAnulacion(item: ItemSeguimiento): void {
    this.motivo.set('');
    this.errorDialogo.set('');
    this.itemAAnular.set(item);
  }

  protected cambiarVisibilidadAnulacion(visible: boolean): void {
    if (!visible) this.itemAAnular.set(null);
  }

  protected confirmarAnulacion(): void {
    const item = this.itemDialogo();
    if (!item || !this.puedeConfirmar()) return;
    this.errorAccion.set('');
    this.errorDialogo.set('');
    this.anulando.set(true);
    this.procesando.update((actuales) => new Set(actuales).add(item.id));
    this.api.anularItem(item.id, this.motivo().trim() || null).subscribe({
      next: () => this.terminarAnulacion(item.id),
      error: (error: HttpErrorResponse) => {
        // Con RN-17 el ítem empezó a prepararse mientras el diálogo estaba abierto: se deja abierto para cargar el motivo.
        if (error.status === 409 && error.error?.codigo === 'RN-17') {
          this.errorDialogo.set('La preparación ya comenzó: indicá el motivo para anular el ítem.');
          this.terminarAnulacion(item.id, false);
          return;
        }
        this.errorAccion.set(this.mensajeErrorAnulacion(error, item));
        this.terminarAnulacion(item.id);
      },
    });
  }

  protected etiqueta(estado: EstadoItem): string {
    return ({ PENDIENTE: 'Pendiente', EN_PREPARACION: 'En preparación', LISTO: 'Listo', ENTREGADO: 'Entregado', ANULADO: 'Anulado' })[estado];
  }

  protected severidad(estado: EstadoItem): 'secondary' | 'info' | 'success' | 'warn' | 'danger' {
    return ({ PENDIENTE: 'warn', EN_PREPARACION: 'info', LISTO: 'success', ENTREGADO: 'secondary', ANULADO: 'danger' } as const)[estado];
  }

  private terminarAnulacion(itemId: number, cerrarDialogo = true): void {
    this.anulando.set(false);
    if (cerrarDialogo) this.itemAAnular.set(null);
    this.quitarProcesando(itemId);
    this.refrescar$.next();
  }

  private mensajeErrorAnulacion(error: HttpErrorResponse, item: ItemSeguimiento): string {
    if (error.status === 403) {
      return 'Solo un administrador puede anular un ítem listo o entregado. Puede que el ítem haya cambiado de estado.';
    }
    return error.error?.mensaje ?? `No se pudo anular ${item.nombreProducto}.`;
  }

  private quitarProcesando(itemId: number): void {
    this.procesando.update((actuales) => {
      const siguientes = new Set(actuales);
      siguientes.delete(itemId);
      return siguientes;
    });
  }
}
