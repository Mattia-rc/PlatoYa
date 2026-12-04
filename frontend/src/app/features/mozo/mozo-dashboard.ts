import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { TagModule } from 'primeng/tag';
import { TextareaModule } from 'primeng/textarea';
import { AuthService } from '../../core/auth/auth.service';
import { ApiService } from '../../core/http/api.service';
import { MesaResumen } from '../../core/http/api.models';
import { PollingService } from '../../core/polling/polling.service';
import { forkJoin, Observable } from 'rxjs';
import { KpiMesas } from '../../core/http/api.models';

interface ComandaEnviada { numero: number; mesaNumero: number | null; }

@Component({ selector: 'app-mozo-dashboard', standalone: true, imports: [FormsModule, RouterLink, ButtonModule, DialogModule, ProgressSpinnerModule, TagModule, TextareaModule], templateUrl: './mozo-dashboard.html', styleUrl: './mozo-dashboard.css' })
export class MozoDashboard {
  private readonly api = inject(ApiService);
  protected readonly auth = inject(AuthService);
  private readonly polling = inject(PollingService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly mesas = signal<MesaResumen[]>([]);
  protected readonly kpis = signal<KpiMesas | null>(null);
  protected readonly cargando = signal(true);
  protected readonly error = signal('');
  protected readonly mesaProcesando = signal<number | null>(null);
  protected readonly dialogoAnulacion = signal(false);
  protected readonly cuentaAAnular = signal<MesaResumen | null>(null);
  protected motivoAnulacion = '';
  protected readonly aviso = signal<ComandaEnviada | null>(
    inject(Router).getCurrentNavigation()?.extras.state?.['comandaEnviada'] ?? null);

  constructor() {
    // El Router restaura el state del historial con F5 y con Atrás: se borra para que el aviso no reaparezca.
    if (this.aviso()) history.replaceState({ ...history.state, comandaEnviada: null }, '');
    this.iniciarPolling();
  }

  protected abrirMesa(mesa: MesaResumen): void {
    this.mesaProcesando.set(mesa.id);
    this.api.abrirMesa(mesa.id).subscribe({
      next: (actualizada) => { this.mesas.update((mesas) => mesas.map((item) => item.id === actualizada.id ? actualizada : item)); this.mesaProcesando.set(null); },
      error: (error: HttpErrorResponse) => { this.error.set(error.error?.mensaje ?? `No se pudo abrir la mesa ${mesa.numero}.`); this.mesaProcesando.set(null); },
    });
  }

  protected pedirCuenta(mesa: MesaResumen): void {
    if (!mesa.cuentaId) return;
    this.ejecutar(mesa, this.api.pedirCuenta(mesa.cuentaId), `No se pudo solicitar la cuenta de la mesa ${mesa.numero}.`);
  }

  protected liberarMesa(mesa: MesaResumen): void {
    this.ejecutar(mesa, this.api.liberarMesa(mesa.id), `No se pudo liberar la mesa ${mesa.numero}.`);
  }

  protected abrirAnulacion(mesa: MesaResumen): void {
    this.cuentaAAnular.set(mesa);
    this.motivoAnulacion = '';
    this.dialogoAnulacion.set(true);
  }

  protected confirmarAnulacion(): void {
    const mesa = this.cuentaAAnular();
    const motivo = this.motivoAnulacion.trim();
    if (!mesa?.cuentaId || !motivo) { this.error.set('Ingresá el motivo de la anulación.'); return; }
    this.dialogoAnulacion.set(false);
    this.ejecutar(mesa, this.api.anularCuenta(mesa.cuentaId, motivo), `No se pudo anular la cuenta de la mesa ${mesa.numero}.`);
  }

  private ejecutar(mesa: MesaResumen, operacion: Observable<MesaResumen>, mensaje: string): void {
    this.mesaProcesando.set(mesa.id);
    this.error.set('');
    operacion.subscribe({
      next: (actualizada) => { this.actualizar(actualizada); this.mesaProcesando.set(null); },
      error: (error: HttpErrorResponse) => { this.error.set(error.error?.mensaje ?? mensaje); this.mesaProcesando.set(null); },
    });
  }

  private actualizar(actualizada: MesaResumen): void {
    this.mesas.update((mesas) => mesas.map((mesa) => mesa.id === actualizada.id ? actualizada : mesa));
  }

  private iniciarPolling(): void {
    this.polling.poll(
      () => forkJoin({ mesas: this.api.obtenerMesas(), kpis: this.api.obtenerKpisMesas() }),
      this.destroyRef,
      () => { this.cargando.set(false); this.error.set('No se pudieron cargar las mesas. Se reintentará automáticamente.'); },
    ).subscribe({
      next: ({ mesas, kpis }) => { this.mesas.set(mesas); this.kpis.set(kpis); this.cargando.set(false); this.error.set(''); },
    });
  }
}
