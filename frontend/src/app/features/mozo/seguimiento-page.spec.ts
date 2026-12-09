import { HttpErrorResponse } from '@angular/common/http';
import { discardPeriodicTasks, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { ApiService } from '../../core/http/api.service';
import { ItemSeguimiento } from '../../core/http/api.models';
import { SeguimientoPage } from './seguimiento-page';

describe('SeguimientoPage', () => {
  let api: jasmine.SpyObj<ApiService>;

  const item = (id: number, comandaId: number, estado: ItemSeguimiento['estado']): ItemSeguimiento => ({
    id, cuentaId: 101, comandaId, numeroComanda: comandaId, mesaNumero: 2,
    nombreProducto: `Producto ${id}`, cantidad: 1, observacion: null, estado, destino: 'COCINA',
    fechaEnvio: `2026-12-05T12:0${comandaId}:00-03:00`, fechaPreparacion: null, preparadoPorNombre: null,
    fechaListo: estado === 'LISTO' ? '2026-12-05T12:05:00-03:00' : null, listoPorNombre: null,
    fechaEntrega: null, entregadoPorNombre: null, fechaAnulacion: null, anuladoPorNombre: null, motivoAnulacion: null, merma: false,
  });

  beforeEach(() => {
    sessionStorage.setItem('platoya_usuario', JSON.stringify({ id: 2, nombre: 'Martín Mozo', usuario: 'mozo', rol: 'MOZO' }));
    api = jasmine.createSpyObj<ApiService>('ApiService', ['obtenerItemsCuenta', 'entregarItem', 'anularItem']);
    TestBed.configureTestingModule({
      imports: [SeguimientoPage],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: ApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: {
          paramMap: { get: () => '101' }, queryParamMap: { get: () => null },
        } } },
      ],
    });
  });

  afterEach(() => sessionStorage.removeItem('platoya_usuario'));

  interface PaginaConAnulacion {
    abrirAnulacion(item: ItemSeguimiento): void;
    confirmarAnulacion(): void;
    motivo: { set(valor: string): void };
    puedeConfirmar(): boolean;
  }

  const enPreparacion = (id: number): ItemSeguimiento => ({
    ...item(id, 1, 'EN_PREPARACION'), fechaPreparacion: '2026-12-05T12:03:00-03:00',
  });

  const accionesPorFila = (fixture: { nativeElement: HTMLElement }): string[][] =>
    [...fixture.nativeElement.querySelectorAll('.item-row')].map((fila) =>
      [...fila.querySelectorAll('button')].map((button) => button.textContent?.trim() ?? ''));

  const todosLosEstados = (): ItemSeguimiento[] => [
    item(1, 1, 'PENDIENTE'), enPreparacion(2), item(3, 1, 'LISTO'),
    { ...item(4, 2, 'ENTREGADO'), fechaPreparacion: '2026-12-05T12:03:00-03:00', fechaListo: '2026-12-05T12:05:00-03:00', fechaEntrega: '2026-12-05T12:06:00-03:00' },
    { ...item(5, 2, 'ANULADO'), fechaAnulacion: '2026-12-05T12:07:00-03:00', anuladoPorNombre: 'Martín Mozo', motivoAnulacion: null, merma: false },
  ];

  const crearConError = (status: number, error: unknown) => {
    const pendiente = item(1, 1, 'PENDIENTE');
    api.obtenerItemsCuenta.and.returnValue(of([pendiente]));
    api.anularItem.and.returnValue(throwError(() => new HttpErrorResponse({ status, error })));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);
    const pagina = fixture.componentInstance as unknown as PaginaConAnulacion;
    pagina.abrirAnulacion(pendiente);
    pagina.confirmarAnulacion();
    tick(0);
    fixture.detectChanges();
    return fixture;
  };

  it('agrupa por comanda y muestra Entregar solamente para LISTO', fakeAsync(() => {
    api.obtenerItemsCuenta.and.returnValue(of([
      item(1, 1, 'PENDIENTE'), item(2, 1, 'LISTO'), item(3, 2, 'ENTREGADO'),
    ]));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelectorAll('.command-card').length).toBe(2);
    expect(fixture.nativeElement.querySelectorAll('.item-row').length).toBe(3);
    const acciones = [...fixture.nativeElement.querySelectorAll('.item-row button')]
      .map((button: Element) => button.textContent?.trim());
    expect(acciones).toEqual(['Anular', 'Entregar']);
    expect(fixture.nativeElement.querySelector('h1').textContent).toContain('Mesa 2');
    discardPeriodicTasks();
  }));

  it('conserva el aviso de conflicto después de refrescar', fakeAsync(() => {
    const listo = item(2, 1, 'LISTO');
    api.obtenerItemsCuenta.and.returnValue(of([listo]));
    api.entregarItem.and.returnValue(throwError(() => new HttpErrorResponse({ status: 409 })));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);

    (fixture.componentInstance as unknown as { entregar(item: ItemSeguimiento): void }).entregar(listo);
    tick(0);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.action-error').textContent)
      .toContain('El ítem ya no está listo; puede que otro mozo lo haya entregado.');
    expect(api.obtenerItemsCuenta).toHaveBeenCalledTimes(2);
    discardPeriodicTasks();
  }));

  it('muestra Anular al mozo solamente en ítems pendientes o en preparación', fakeAsync(() => {
    api.obtenerItemsCuenta.and.returnValue(of(todosLosEstados()));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);
    fixture.detectChanges();

    expect(accionesPorFila(fixture)).toEqual([['Anular'], ['Anular'], ['Entregar'], [], []]);
    expect(fixture.nativeElement.querySelector('.cancel-info').textContent).toContain('Anulado por Martín Mozo');
    expect(fixture.nativeElement.querySelector('.cancel-info').textContent).toContain('Sin motivo');
    discardPeriodicTasks();
  }));

  it('muestra Anular al admin en los ítems no anulados ni entregados, sin Entregar ni Nueva comanda', fakeAsync(() => {
    sessionStorage.setItem('platoya_usuario', JSON.stringify({ id: 1, nombre: 'Ana Administración', usuario: 'admin', rol: 'ADMIN' }));
    api.obtenerItemsCuenta.and.returnValue(of(todosLosEstados()));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);
    fixture.detectChanges();

    expect(accionesPorFila(fixture)).toEqual([['Anular'], ['Anular'], ['Anular'], [], []]);
    expect(fixture.nativeElement.textContent).not.toContain('Entregar');
    expect(fixture.nativeElement.textContent).not.toContain('Nueva comanda');
    discardPeriodicTasks();
  }));

  it('exige el motivo si la preparación comenzó y envía null si el motivo de un pendiente está en blanco', fakeAsync(() => {
    const pendiente = item(1, 1, 'PENDIENTE');
    const preparando = enPreparacion(2);
    api.obtenerItemsCuenta.and.returnValue(of([pendiente, preparando]));
    api.anularItem.and.returnValue(of({ ...pendiente, estado: 'ANULADO' }));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);
    const pagina = fixture.componentInstance as unknown as PaginaConAnulacion;

    pagina.abrirAnulacion(preparando);
    fixture.detectChanges();
    expect(document.body.textContent).toContain('La preparación ya comenzó: el motivo es obligatorio y se registrará como merma.');
    expect(pagina.puedeConfirmar()).toBeFalse();
    pagina.motivo.set('   ');
    expect(pagina.puedeConfirmar()).toBeFalse();
    pagina.confirmarAnulacion();
    expect(api.anularItem).not.toHaveBeenCalled();
    pagina.motivo.set('cliente desiste');
    expect(pagina.puedeConfirmar()).toBeTrue();

    pagina.abrirAnulacion(pendiente);
    pagina.motivo.set('   ');
    expect(pagina.puedeConfirmar()).toBeTrue();
    pagina.confirmarAnulacion();
    tick(0);
    expect(api.anularItem).toHaveBeenCalledOnceWith(1, null);
    expect(api.obtenerItemsCuenta).toHaveBeenCalledTimes(2);
    discardPeriodicTasks();
  }));

  it('conserva el aviso del 409 de anular después de refrescar', fakeAsync(() => {
    const fixture = crearConError(409, { mensaje: 'El ítem ya está anulado.' });

    expect(fixture.nativeElement.querySelector('.action-error').textContent).toContain('El ítem ya está anulado.');
    expect(api.obtenerItemsCuenta).toHaveBeenCalledTimes(2);
    tick(5000);
    fixture.detectChanges();
    expect(api.obtenerItemsCuenta).toHaveBeenCalledTimes(3);
    expect(fixture.nativeElement.querySelector('.action-error').textContent).toContain('El ítem ya está anulado.');
    discardPeriodicTasks();
  }));

  it('deja el diálogo abierto con el aviso del 409 RN-17 y se actualiza con el refresh', fakeAsync(() => {
    const pendiente = item(1, 1, 'PENDIENTE');
    api.obtenerItemsCuenta.and.returnValue(of([pendiente]));
    api.anularItem.and.returnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { mensaje: 'El motivo es obligatorio porque la preparación ya comenzó.', codigo: 'RN-17' },
    })));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);
    api.obtenerItemsCuenta.and.returnValue(of([enPreparacion(1)]));
    const pagina = fixture.componentInstance as unknown as PaginaConAnulacion;
    pagina.abrirAnulacion(pendiente);
    pagina.confirmarAnulacion();
    tick(0);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.action-error')).toBeNull();
    expect(document.body.querySelector('.dialog-error')?.textContent).toContain('La preparación ya comenzó: indicá el motivo para anular el ítem.');
    expect(document.body.textContent).toContain('se registrará como merma');
    expect(pagina.puedeConfirmar()).toBeFalse();
    discardPeriodicTasks();
  }));

  it('muestra un texto propio para el 403 de anular', fakeAsync(() => {
    const fixture = crearConError(403, { mensaje: 'No tenés permiso para realizar esta operación.' });

    expect(fixture.nativeElement.querySelector('.action-error').textContent).toContain(
      'Solo un administrador puede anular un ítem listo o entregado. Puede que el ítem haya cambiado de estado.');
    discardPeriodicTasks();
  }));

  it('muestra cuenta inexistente y deja de llamar al backend después de un 404', fakeAsync(() => {
    api.obtenerItemsCuenta.and.returnValue(throwError(() => new HttpErrorResponse({ status: 404 })));
    const fixture = TestBed.createComponent(SeguimientoPage);
    tick(0);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Cuenta no encontrada');
    tick(5000);
    expect(api.obtenerItemsCuenta).toHaveBeenCalledTimes(1);
    discardPeriodicTasks();
  }));
});
