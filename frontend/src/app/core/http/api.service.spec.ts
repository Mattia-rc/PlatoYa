import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { ApiService } from './api.service';

describe('ApiService en modo mock', () => {
  let service: ApiService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient()] });
    service = TestBed.inject(ApiService);
  });

  afterEach(() => sessionStorage.removeItem('platoya_usuario'));

  const iniciarSesion = (rol: 'MOZO' | 'ADMIN') => sessionStorage.setItem('platoya_usuario', JSON.stringify(rol === 'MOZO'
    ? { id: 2, nombre: 'Martín Mozo', usuario: 'mozo', rol }
    : { id: 1, nombre: 'Ana Administración', usuario: 'admin', rol }));

  it('permite ingresar como admin con la contraseña de demostración', async () => {
    const response = await firstValueFrom(service.login({ usuario: 'admin', contrasena: '1234' }));

    expect(response.usuario.rol).toBe('ADMIN');
    expect(response.token).toBe('mock-token-admin');
  });

  it('recorre apertura, pedido, anulación y liberación de una mesa en mocks', async () => {
    const abierta = await firstValueFrom(service.abrirMesa(1));
    expect(abierta.estado).toBe('OCUPADA');
    expect(abierta.estadoCuenta).toBe('ABIERTA');

    const pedida = await firstValueFrom(service.pedirCuenta(abierta.cuentaId!));
    expect(pedida.estadoCuenta).toBe('CUENTA_PEDIDA');

    const anulada = await firstValueFrom(service.anularCuenta(abierta.cuentaId!, 'Apertura por error'));
    expect(anulada.cuentaId).toBeNull();
    expect(anulada.estado).toBe('OCUPADA');

    const liberada = await firstValueFrom(service.liberarMesa(1));
    expect(liberada.estado).toBe('LIBRE');
  });

  it('respeta las transiciones de preparación y registra sus fechas en mocks', async () => {
    const iniciada = await firstValueFrom(service.cambiarEstadoItem(1, 'EN_PREPARACION'));
    expect(iniciada.estado).toBe('EN_PREPARACION');
    expect(iniciada.fechaPreparacion).not.toBeNull();

    const lista = await firstValueFrom(service.cambiarEstadoItem(1, 'LISTO'));
    expect(lista.estado).toBe('LISTO');
    expect(lista.fechaListo).not.toBeNull();
  });

  it('lista el pedido de una cuenta y entrega únicamente ítems listos en mocks', async () => {
    const items = await firstValueFrom(service.obtenerItemsCuenta(102));
    expect(items.length).toBe(2);
    expect(items[0].cuentaId).toBe(102);

    const entregado = await firstValueFrom(service.entregarItem(2));
    expect(entregado.estado).toBe('ENTREGADO');
    expect(entregado.fechaEntrega).not.toBeNull();

    const actualizados = await firstValueFrom(service.obtenerItemsCuenta(102));
    expect(actualizados.find((item) => item.id === 2)?.estado).toBe('ENTREGADO');
  });

  it('incorpora al seguimiento las comandas nuevas creadas en mocks', async () => {
    const anterior = await firstValueFrom(service.obtenerItemsCuenta(101));
    await firstValueFrom(service.enviarComanda(101, { items: [{ productoId: 2, cantidad: 2, observacion: 'Sin hielo' }] }));

    const actual = await firstValueFrom(service.obtenerItemsCuenta(101));
    expect(actual.length).toBe(anterior.length + 1);
    expect(actual.at(-1)?.observacion).toBe('Sin hielo');
  });

  it('anula un ítem pendiente sin merma y guarda null si el motivo es de solo espacios en mocks', async () => {
    iniciarSesion('MOZO');

    const anulado = await firstValueFrom(service.anularItem(1, '   '));

    expect(anulado.estado).toBe('ANULADO');
    expect(anulado.merma).toBeFalse();
    expect(anulado.motivoAnulacion).toBeNull();
    expect(anulado.anuladoPorNombre).toBe('Martín Mozo');
    expect(anulado.fechaAnulacion).not.toBeNull();
    const items = await firstValueFrom(service.obtenerItemsCuenta(101));
    expect(items.find((item) => item.id === 1)?.estado).toBe('ANULADO');
    expect(items.find((item) => item.id === 4)?.merma).toBeFalse();
  });

  it('anula con merma un ítem en preparación y recorta el motivo en mocks', async () => {
    iniciarSesion('MOZO');

    const anulado = await firstValueFrom(service.anularItem(5, '  cliente desiste  '));

    expect(anulado.estado).toBe('ANULADO');
    expect(anulado.merma).toBeTrue();
    expect(anulado.motivoAnulacion).toBe('cliente desiste');
    expect(anulado.fechaPreparacion).not.toBeNull();
  });

  it('rechaza con 403 que el mozo anule un ítem listo y permite que lo anule el admin en mocks', async () => {
    iniciarSesion('MOZO');
    await expectAsync(firstValueFrom(service.anularItem(2, 'plato devuelto'))).toBeRejectedWith(jasmine.objectContaining({
      status: 403, error: { mensaje: 'No tenés permiso para realizar esta operación.' },
    }));

    iniciarSesion('ADMIN');
    const anulado = await firstValueFrom(service.anularItem(2, 'plato devuelto'));
    expect(anulado.merma).toBeTrue();
    expect(anulado.anuladoPorNombre).toBe('Ana Administración');
  });

  it('rechaza con 409 sin código un ítem ya anulado en mocks', async () => {
    iniciarSesion('MOZO');
    await firstValueFrom(service.anularItem(1, null));

    await expectAsync(firstValueFrom(service.anularItem(1, 'otra vez'))).toBeRejectedWith(jasmine.objectContaining({
      status: 409, error: { mensaje: 'El ítem ya está anulado.' },
    }));
  });

  it('exige el motivo con 409 RN-17 si la preparación ya comenzó en mocks', async () => {
    iniciarSesion('MOZO');

    await expectAsync(firstValueFrom(service.anularItem(5, '  '))).toBeRejectedWith(jasmine.objectContaining({
      status: 409, error: { mensaje: 'El motivo es obligatorio porque la preparación ya comenzó.', codigo: 'RN-17' },
    }));
    const items = await firstValueFrom(service.obtenerItemsCuenta(102));
    expect(items.find((item) => item.id === 5)?.estado).toBe('EN_PREPARACION');
  });
});
