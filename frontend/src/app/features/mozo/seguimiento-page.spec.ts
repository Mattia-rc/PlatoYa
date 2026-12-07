import { HttpErrorResponse } from '@angular/common/http';
import { discardPeriodicTasks, fakeAsync, TestBed, tick } from '@angular/core/testing';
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
    fechaEnvio: `2026-12-05T12:0${comandaId}:00-03:00`, fechaPreparacion: null,
    fechaListo: estado === 'LISTO' ? '2026-12-05T12:05:00-03:00' : null, fechaEntrega: null,
    fechaAnulacion: null, anuladoPorNombre: null, motivoAnulacion: null, merma: false,
  });

  beforeEach(() => {
    sessionStorage.setItem('platoya_usuario', JSON.stringify({ id: 2, nombre: 'Martín Mozo', usuario: 'mozo', rol: 'MOZO' }));
    api = jasmine.createSpyObj<ApiService>('ApiService', ['obtenerItemsCuenta', 'entregarItem']);
    TestBed.configureTestingModule({
      imports: [SeguimientoPage],
      providers: [
        provideRouter([]),
        { provide: ApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: {
          paramMap: { get: () => '101' }, queryParamMap: { get: () => null },
        } } },
      ],
    });
  });

  afterEach(() => sessionStorage.removeItem('platoya_usuario'));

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
    expect(acciones).toEqual(['Entregar']);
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
