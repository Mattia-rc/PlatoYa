import { registerLocaleData } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import localeEsAr from '@angular/common/locales/es-AR';
import { DEFAULT_CURRENCY_CODE, LOCALE_ID } from '@angular/core';
import { ComponentFixture, discardPeriodicTasks, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { ApiService } from '../../core/http/api.service';
import { CuentaConsumo, EstadoItem, LineaConsumo, MedioPago } from '../../core/http/api.models';
import { CuentaPage } from './cuenta-page';

registerLocaleData(localeEsAr);

interface PaginaConPago {
  abrirPago(): void;
  confirmarPago(): void;
  medioPago: { set(valor: MedioPago | null): void };
  puedeConfirmar(): boolean;
  cambioDetectado(): boolean;
}

describe('CuentaPage', () => {
  let api: jasmine.SpyObj<ApiService>;

  const linea = (itemId: number, nombreProducto: string, cantidad: number, precioUnitario: number, estado: EstadoItem = 'ENTREGADO',
    numeroComanda = 1): LineaConsumo => ({
    itemId, numeroComanda, nombreProducto, cantidad, observacion: null, precioUnitario,
    subtotal: estado === 'ANULADO' ? 0 : cantidad * precioUnitario, estado, merma: estado === 'ANULADO',
  });

  const casoAnalisis = (): LineaConsumo[] => [
    linea(1, 'Cerveza (pinta)', 2, 6500), linea(2, 'Gaseosa', 1, 3500), linea(3, 'Hamburguesa completa', 2, 14000),
    { ...linea(4, 'Hamburguesa completa', 1, 14000), observacion: 'sin cebolla' },
    linea(5, 'Cerveza (pinta)', 1, 6500, 'ENTREGADO', 2), linea(6, 'Porción de papas', 1, 7000, 'ANULADO', 2),
  ];

  const consumo = (parcial: Partial<CuentaConsumo> = {}): CuentaConsumo => ({
    cuentaId: 8, mesaId: 7, mesaNumero: 7, estado: 'CUENTA_PEDIDA', fechaApertura: '2026-12-08T21:28:00-03:00',
    fechaCuentaPedida: '2026-12-08T22:30:00-03:00', fechaCierre: null, lineas: casoAnalisis(), total: 65000,
    itemsPendientes: 0, pago: null, ...parcial,
  });

  const pagada = (): CuentaConsumo => consumo({
    estado: 'PAGADA', fechaCierre: '2026-12-08T22:33:00-03:00',
    pago: { monto: 65000, medioPago: 'QR', fechaPago: '2026-12-08T22:33:00-03:00', registradoPorNombre: 'Ana Administración' },
  });

  const iniciarSesion = (rol: 'MOZO' | 'ADMIN') => sessionStorage.setItem('platoya_usuario', JSON.stringify(rol === 'MOZO'
    ? { id: 2, nombre: 'Martín Mozo', usuario: 'mozo', rol }
    : { id: 1, nombre: 'Ana Administración', usuario: 'admin', rol }));

  const crear = (): ComponentFixture<CuentaPage> => {
    const fixture = TestBed.createComponent(CuentaPage);
    tick(0);
    fixture.detectChanges();
    return fixture;
  };

  const pagina = (fixture: ComponentFixture<CuentaPage>) => fixture.componentInstance as unknown as PaginaConPago;

  const botonPago = (fixture: ComponentFixture<CuentaPage>): HTMLButtonElement | undefined =>
    [...fixture.nativeElement.querySelectorAll('.acciones button')]
      .find((button: HTMLButtonElement) => button.textContent?.includes('Registrar pago')) as HTMLButtonElement | undefined;

  const texto = (fixture: ComponentFixture<CuentaPage>, selector: string): string =>
    fixture.nativeElement.querySelector(selector)?.textContent ?? '';

  const pagarConError = (error: unknown): ComponentFixture<CuentaPage> => {
    iniciarSesion('ADMIN');
    api.obtenerConsumoCuenta.and.returnValue(of(consumo()));
    api.registrarPago.and.returnValue(throwError(() => error));
    const fixture = crear();
    pagina(fixture).abrirPago();
    pagina(fixture).medioPago.set('QR');
    pagina(fixture).confirmarPago();
    tick(0);
    fixture.detectChanges();
    return fixture;
  };

  beforeEach(() => {
    iniciarSesion('MOZO');
    api = jasmine.createSpyObj<ApiService>('ApiService', ['obtenerConsumoCuenta', 'registrarPago']);
    TestBed.configureTestingModule({
      imports: [CuentaPage],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: LOCALE_ID, useValue: 'es-AR' },
        { provide: DEFAULT_CURRENCY_CODE, useValue: 'ARS' },
        { provide: ApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: {
          paramMap: { get: () => '8' }, queryParamMap: { get: () => '7' },
        } } },
      ],
    });
  });

  afterEach(() => sessionStorage.removeItem('platoya_usuario'));

  it('muestra las líneas, tacha el anulado con Merma y destaca el total', fakeAsync(() => {
    api.obtenerConsumoCuenta.and.returnValue(of(consumo()));
    const fixture = crear();

    const filas = fixture.nativeElement.querySelectorAll('tbody tr');
    expect(filas.length).toBe(6);
    expect(filas[5].classList).toContain('anulado');
    expect(filas[5].textContent).toContain('Porción de papas');
    expect(filas[5].textContent).toContain('Merma');
    expect(filas[3].textContent).toContain('sin cebolla');
    expect(fixture.nativeElement.querySelectorAll('tr.anulado').length).toBe(1);
    expect(texto(fixture, '.total strong')).toContain('65.000,00');
    expect(texto(fixture, 'h1')).toContain('Mesa 7');
    discardPeriodicTasks();
  }));

  it('no muestra Registrar pago al mozo', fakeAsync(() => {
    api.obtenerConsumoCuenta.and.returnValue(of(consumo()));
    const fixture = crear();

    expect(fixture.nativeElement.textContent).not.toContain('Registrar pago');
    expect(texto(fixture, '.total strong')).toContain('65.000,00');
    discardPeriodicTasks();
  }));

  it('muestra al admin el botón deshabilitado con el motivo y habilitado cuando se puede pagar', fakeAsync(() => {
    iniciarSesion('ADMIN');
    const pendientes = (n: number) => consumo({ itemsPendientes: n });
    const todasAnuladas = consumo({ lineas: [linea(1, 'Gaseosa', 1, 3500, 'ANULADO')], total: 0 });
    const casos: [CuentaConsumo, string | null][] = [
      [consumo({ estado: 'ABIERTA' }), 'La cuenta todavía no fue pedida.'],
      [pendientes(2), 'Quedan 2 ítems sin entregar ni anular'],
      [pendientes(1), 'Queda 1 ítem sin entregar ni anular'],
      [todasAnuladas, 'No hay consumos para cobrar. Si corresponde, anulá la cuenta desde Mesas.'],
      [consumo(), null],
    ];
    for (const [cuenta, motivo] of casos) {
      api.obtenerConsumoCuenta.and.returnValue(of(cuenta));
      const fixture = crear();

      expect(botonPago(fixture)?.disabled).toBe(motivo !== null);
      expect(texto(fixture, '.motivo').trim()).toBe(motivo ?? '');
      fixture.destroy();
    }
  }));

  it('congela el total al abrir el diálogo, exige el medio y envía ese total', fakeAsync(() => {
    iniciarSesion('ADMIN');
    api.obtenerConsumoCuenta.and.returnValue(of(consumo()));
    api.registrarPago.and.returnValue(of(pagada()));
    const fixture = crear();

    pagina(fixture).abrirPago();
    fixture.detectChanges();
    expect(document.body.textContent).toContain('Total a cobrar');
    expect(document.body.textContent).toContain('65.000,00');
    expect(pagina(fixture).puedeConfirmar()).toBeFalse();

    pagina(fixture).medioPago.set('QR');
    expect(pagina(fixture).puedeConfirmar()).toBeTrue();
    pagina(fixture).confirmarPago();
    tick(0);

    expect(api.registrarPago).toHaveBeenCalledOnceWith(8, { medioPago: 'QR', monto: 65000 });
    discardPeriodicTasks();
  }));

  it('avisa y no deja confirmar si el refresh trae otro total con el diálogo abierto', fakeAsync(() => {
    iniciarSesion('ADMIN');
    api.obtenerConsumoCuenta.and.returnValue(of(consumo()));
    const fixture = crear();
    pagina(fixture).abrirPago();
    pagina(fixture).medioPago.set('QR');
    expect(pagina(fixture).puedeConfirmar()).toBeTrue();

    const lineas = casoAnalisis();
    lineas[4] = { ...lineas[4], estado: 'ANULADO', subtotal: 0, merma: true };
    api.obtenerConsumoCuenta.and.returnValue(of(consumo({ lineas, total: 58500 })));
    tick(5000);
    fixture.detectChanges();

    expect(pagina(fixture).cambioDetectado()).toBeTrue();
    expect(pagina(fixture).puedeConfirmar()).toBeFalse();
    expect(document.body.textContent).toContain('El total de la cuenta cambió. Cerrá este diálogo y volvé a abrirlo para cobrar el total actualizado.');
    expect(document.body.textContent).toContain('65.000,00');
    discardPeriodicTasks();
  }));

  it('muestra la cuenta pagada con el pago y la mesa ocupada, y deja de consultar', fakeAsync(() => {
    iniciarSesion('ADMIN');
    api.obtenerConsumoCuenta.and.returnValue(of(consumo()));
    api.registrarPago.and.returnValue(of(pagada()));
    const fixture = crear();
    const enCurso = new Subject<CuentaConsumo>();
    api.obtenerConsumoCuenta.and.returnValue(enCurso);
    tick(5000);

    pagina(fixture).abrirPago();
    pagina(fixture).medioPago.set('QR');
    pagina(fixture).confirmarPago();
    tick(0);
    enCurso.next(consumo());
    fixture.detectChanges();

    expect(texto(fixture, '.banner.success')).toContain('Pago registrado.');
    const recuadro = texto(fixture, '.pago');
    expect(recuadro).toContain('65.000,00');
    expect(recuadro).toContain('QR');
    expect(recuadro).toContain('Ana Administración');
    expect(recuadro).toContain('El pago no libera la mesa: liberala desde Mesas cuando se retiren los clientes.');
    expect(texto(fixture, 'p-tag')).toContain('Pagada');
    expect(botonPago(fixture)).toBeUndefined();

    const llamadas = api.obtenerConsumoCuenta.calls.count();
    tick(15000);
    expect(api.obtenerConsumoCuenta.calls.count()).toBe(llamadas);
    discardPeriodicTasks();
  }));

  it('conserva el 409 RN-26 después del refresh y muestra el texto propio del 403', fakeAsync(() => {
    const mensaje = 'El monto no coincide con el total actual de la cuenta. Revisá el total y volvé a confirmar.';
    const fixture = pagarConError(new HttpErrorResponse({ status: 409, error: { mensaje, codigo: 'RN-26' } }));

    expect(api.obtenerConsumoCuenta).toHaveBeenCalledTimes(2);
    tick(5000);
    fixture.detectChanges();
    expect(texto(fixture, '.action-error')).toContain(mensaje);
    discardPeriodicTasks();
    fixture.destroy();

    const prohibido = pagarConError({ status: 403, error: { mensaje: 'No tenés permiso para realizar esta operación.' } });
    expect(texto(prohibido, '.action-error')).toContain('Solo un administrador puede registrar el pago.');
    discardPeriodicTasks();
  }));

  it('muestra Cuenta no encontrada con un 404 plano y deja de consultar', fakeAsync(() => {
    api.obtenerConsumoCuenta.and.returnValue(throwError(() => ({ status: 404, error: { mensaje: 'La cuenta no existe.' } })));
    const fixture = crear();

    expect(fixture.nativeElement.textContent).toContain('Cuenta no encontrada');
    expect(fixture.nativeElement.textContent).toContain('La cuenta no existe. Volvé al listado de mesas para seleccionar una cuenta activa.');
    tick(15000);
    expect(api.obtenerConsumoCuenta).toHaveBeenCalledTimes(1);
    discardPeriodicTasks();
  }));

  it('muestra el estado vacío con total $0 en una cuenta sin líneas', fakeAsync(() => {
    api.obtenerConsumoCuenta.and.returnValue(of(consumo({ estado: 'ABIERTA', lineas: [], total: 0 })));
    const fixture = crear();

    expect(fixture.nativeElement.textContent).toContain('Todavía no hay consumos');
    expect(fixture.nativeElement.querySelector('table')).toBeNull();
    expect(texto(fixture, '.total strong')).toContain('0,00');
    discardPeriodicTasks();
  }));
});
