import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { SelectModule } from 'primeng/select';
import { TagModule } from 'primeng/tag';
import { EMPTY, Subject } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ApiService } from '../../core/http/api.service';
import { CuentaConsumo, EstadoCuenta, EstadoItem, MedioPago } from '../../core/http/api.models';
import { PollingService } from '../../core/polling/polling.service';

@Component({
  selector: 'app-cuenta-page',
  standalone: true,
  imports: [CurrencyPipe, DatePipe, FormsModule, RouterLink, ButtonModule, DialogModule, ProgressSpinnerModule, SelectModule, TagModule],
  templateUrl: './cuenta-page.html',
  styleUrl: './cuenta-page.css',
})
export class CuentaPage {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly polling = inject(PollingService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly route = inject(ActivatedRoute);
  private readonly refrescar$ = new Subject<void>();
  protected readonly cuentaId = Number(this.route.snapshot.paramMap.get('cuentaId'));
  private readonly mesaQuery = Number(this.route.snapshot.queryParamMap.get('mesa')) || null;
  protected readonly mediosPago: { label: string; value: MedioPago }[] = [
    { label: 'Efectivo', value: 'EFECTIVO' },
    { label: 'Débito', value: 'DEBITO' },
    { label: 'Crédito', value: 'CREDITO' },
    { label: 'Transferencia', value: 'TRANSFERENCIA' },
    { label: 'QR', value: 'QR' },
  ];
  protected readonly consumo = signal<CuentaConsumo | null>(null);
  protected readonly cargando = signal(true);
  protected readonly errorCarga = signal('');
  protected readonly errorAccion = signal('');
  protected readonly avisoPago = signal(false);
  protected readonly cuentaInexistente = signal(false);
  protected readonly dialogoPago = signal(false);
  protected readonly totalDialogo = signal(0);
  protected readonly medioPago = signal<MedioPago | null>(null);
  protected readonly pagando = signal(false);
  protected readonly esAdmin = computed(() => this.auth.currentUser()?.rol === 'ADMIN');
  protected readonly mesaNumero = computed(() => this.mesaQuery ?? this.consumo()?.mesaNumero ?? null);
  protected readonly cerrada = computed(() => this.consumo()?.estado === 'PAGADA' || this.consumo()?.estado === 'ANULADA');
  // Mismo orden que las validaciones del backend.
  protected readonly motivoBloqueo = computed(() => {
    const consumo = this.consumo();
    if (!consumo) return null;
    if (consumo.estado === 'ABIERTA') return 'La cuenta todavía no fue pedida.';
    if (consumo.estado === 'PAGADA') return 'La cuenta ya tiene un pago registrado.';
    if (consumo.estado === 'ANULADA') return 'No se puede pagar una cuenta anulada.';
    if (!consumo.lineas.some((linea) => linea.estado !== 'ANULADO')) {
      return 'No hay consumos para cobrar. Si corresponde, anulá la cuenta desde Mesas.';
    }
    const pendientes = consumo.itemsPendientes;
    if (pendientes > 0) {
      return pendientes === 1 ? 'Queda 1 ítem sin entregar ni anular' : `Quedan ${pendientes} ítems sin entregar ni anular`;
    }
    return null;
  });
  protected readonly cambioDetectado = computed(() =>
    this.motivoBloqueo() !== null || this.consumo()?.total !== this.totalDialogo());
  protected readonly puedeConfirmar = computed(() => this.medioPago() !== null && !this.cambioDetectado() && !this.pagando());

  constructor() {
    if (!Number.isInteger(this.cuentaId) || this.cuentaId <= 0) {
      void inject(Router).navigateByUrl('/mozo');
      return;
    }
    this.polling.poll(
      () => this.cuentaInexistente() || this.cerrada() ? EMPTY : this.api.obtenerConsumoCuenta(this.cuentaId),
      this.destroyRef,
      (error: unknown) => {
        this.cargando.set(false);
        if (this.status(error) === 404) {
          this.cuentaInexistente.set(true);
          this.errorCarga.set('La cuenta no existe. Volvé al listado de mesas para seleccionar una cuenta activa.');
          return;
        }
        this.errorCarga.set('No se pudo actualizar la cuenta. Se reintentará automáticamente.');
      },
      this.refrescar$,
    ).subscribe((consumo) => {
      this.consumo.set(consumo);
      this.cargando.set(false);
      this.errorCarga.set('');
    });
  }

  protected abrirPago(): void {
    const consumo = this.consumo();
    if (!consumo || this.motivoBloqueo()) return;
    this.errorAccion.set('');
    this.totalDialogo.set(consumo.total);
    this.medioPago.set(null);
    this.dialogoPago.set(true);
  }

  protected cambiarVisibilidadPago(visible: boolean): void {
    if (visible || this.pagando()) return;
    this.dialogoPago.set(false);
    this.errorAccion.set('');
  }

  protected confirmarPago(): void {
    const medioPago = this.medioPago();
    if (!medioPago || !this.puedeConfirmar()) return;
    this.pagando.set(true);
    this.api.registrarPago(this.cuentaId, { medioPago, monto: this.totalDialogo() }).subscribe({
      next: (consumo) => {
        this.pagando.set(false);
        this.dialogoPago.set(false);
        this.consumo.set(consumo);
        this.avisoPago.set(true);
        // Cancela un GET en curso, que traería la cuenta todavía sin pagar; con la cuenta cerrada no se pide otro.
        this.refrescar$.next();
      },
      error: (error: unknown) => {
        this.pagando.set(false);
        this.dialogoPago.set(false);
        this.errorAccion.set(this.mensajeErrorPago(error));
        this.refrescar$.next();
      },
    });
  }

  protected etiquetaCuenta(estado: EstadoCuenta): string {
    return ({ ABIERTA: 'Abierta', CUENTA_PEDIDA: 'Cuenta pedida', PAGADA: 'Pagada', ANULADA: 'Anulada' })[estado];
  }

  protected severidadCuenta(estado: EstadoCuenta): 'info' | 'warn' | 'success' | 'danger' {
    return ({ ABIERTA: 'info', CUENTA_PEDIDA: 'warn', PAGADA: 'success', ANULADA: 'danger' } as const)[estado];
  }

  protected etiqueta(estado: EstadoItem): string {
    return ({ PENDIENTE: 'Pendiente', EN_PREPARACION: 'En preparación', LISTO: 'Listo', ENTREGADO: 'Entregado', ANULADO: 'Anulado' })[estado];
  }

  protected severidad(estado: EstadoItem): 'secondary' | 'info' | 'success' | 'warn' | 'danger' {
    return ({ PENDIENTE: 'warn', EN_PREPARACION: 'info', LISTO: 'success', ENTREGADO: 'secondary', ANULADO: 'danger' } as const)[estado];
  }

  protected etiquetaMedio(medio: MedioPago): string {
    return this.mediosPago.find((opcion) => opcion.value === medio)?.label ?? medio;
  }

  private mensajeErrorPago(error: unknown): string {
    if (this.status(error) === 403) return 'Solo un administrador puede registrar el pago.';
    return (error as { error?: { mensaje?: string } })?.error?.mensaje ?? 'No se pudo registrar el pago.';
  }

  // Los mocks lanzan objetos planos { status, error }, no HttpErrorResponse: se lee status en los dos casos.
  private status(error: unknown): number | undefined {
    return (error as { status?: number })?.status;
  }
}
