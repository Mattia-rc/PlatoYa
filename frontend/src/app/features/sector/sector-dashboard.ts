import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { TagModule } from 'primeng/tag';
import { ApiService } from '../../core/http/api.service';
import { CambiarEstadoItemRequest, Destino, EstadoItem, ItemPreparacion, KpiPreparacion } from '../../core/http/api.models';
import { PollingService } from '../../core/polling/polling.service';
import { forkJoin, Subject } from 'rxjs';

@Component({ selector: 'app-sector-dashboard', standalone: true, imports: [DatePipe, ButtonModule, ProgressSpinnerModule, TagModule], templateUrl: './sector-dashboard.html', styleUrl: './sector-dashboard.css' })
export class SectorDashboard {
  private readonly api = inject(ApiService);
  private readonly polling = inject(PollingService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly sector = inject(ActivatedRoute).snapshot.data['sector'] as Destino;
  protected readonly items = signal<ItemPreparacion[]>([]);
  protected readonly kpis = signal<KpiPreparacion | null>(null);
  protected readonly cargando = signal(true);
  protected readonly procesando = signal<Set<number>>(new Set());
  protected readonly error = signal('');
  private readonly refrescar = new Subject<void>();
  protected readonly comandas = computed(() => {
    const grupos = new Map<number, { comandaId: number; numero: number; mesa: number; fechaEnvio: string; items: ItemPreparacion[] }>();
    for (const item of this.items()) {
      const grupo = grupos.get(item.comandaId);
      if (grupo) grupo.items.push(item);
      else grupos.set(item.comandaId, { comandaId: item.comandaId, numero: item.numeroComanda, mesa: item.mesaNumero, fechaEnvio: item.fechaEnvio, items: [item] });
    }
    return [...grupos.values()];
  });

  constructor() { this.iniciarPolling(); }

  protected cambiarEstado(item: ItemPreparacion, estado: CambiarEstadoItemRequest['estado']): void {
    if (this.procesando().has(item.id)) return;
    this.procesando.update((ids) => new Set(ids).add(item.id));
    this.api.cambiarEstadoItem(item.id, estado).subscribe({
      next: (actualizado) => {
        this.items.update((items) => items.map((actual) => actual.id === actualizado.id ? actualizado : actual));
        this.quitarProcesando(item.id);
        this.refrescar.next();
      },
      error: (error: HttpErrorResponse) => {
        this.error.set(error.error?.mensaje ?? 'No se pudo actualizar el estado del ítem.');
        this.quitarProcesando(item.id);
        this.refrescar.next();
      },
    });
  }

  protected estaProcesando(itemId: number): boolean { return this.procesando().has(itemId); }

  protected severity(estado: EstadoItem): 'secondary' | 'info' | 'success' | 'danger' {
    return estado === 'PENDIENTE' ? 'secondary' : estado === 'EN_PREPARACION' ? 'info' : estado === 'ANULADO' ? 'danger' : 'success';
  }

  protected etiquetaEstado(estado: EstadoItem): string {
    return estado === 'EN_PREPARACION' ? 'EN PREPARACIÓN' : estado;
  }

  private iniciarPolling(): void {
    this.polling.poll(
      () => forkJoin({ items: this.api.obtenerItemsPorSector(this.sector), kpis: this.api.obtenerKpisPreparacion(this.sector) }),
      this.destroyRef,
      () => { this.cargando.set(false); this.error.set(`No se pudo cargar la pantalla de ${this.sector.toLowerCase()}. Se reintentará automáticamente.`); },
      this.refrescar,
    ).subscribe({
      next: ({ items, kpis }) => { this.items.set(items); this.kpis.set(kpis); this.cargando.set(false); this.error.set(''); },
    });
  }

  private quitarProcesando(itemId: number): void {
    this.procesando.update((ids) => {
      const siguientes = new Set(ids);
      siguientes.delete(itemId);
      return siguientes;
    });
  }
}
