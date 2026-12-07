import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { TagModule } from 'primeng/tag';
import { EMPTY, Subject } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ApiService } from '../../core/http/api.service';
import { EstadoItem, ItemSeguimiento } from '../../core/http/api.models';
import { PollingService } from '../../core/polling/polling.service';

interface GrupoComanda { id: number; numero: number; fechaEnvio: string; items: ItemSeguimiento[]; }

@Component({
  selector: 'app-seguimiento-page',
  standalone: true,
  imports: [DatePipe, RouterLink, ButtonModule, ProgressSpinnerModule, TagModule],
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

  protected etiqueta(estado: EstadoItem): string {
    return ({ PENDIENTE: 'Pendiente', EN_PREPARACION: 'En preparación', LISTO: 'Listo', ENTREGADO: 'Entregado', ANULADO: 'Anulado' })[estado];
  }

  protected severidad(estado: EstadoItem): 'secondary' | 'info' | 'success' | 'warn' | 'danger' {
    return ({ PENDIENTE: 'warn', EN_PREPARACION: 'info', LISTO: 'success', ENTREGADO: 'secondary', ANULADO: 'danger' } as const)[estado];
  }

  private quitarProcesando(itemId: number): void {
    this.procesando.update((actuales) => {
      const siguientes = new Set(actuales);
      siguientes.delete(itemId);
      return siguientes;
    });
  }
}
