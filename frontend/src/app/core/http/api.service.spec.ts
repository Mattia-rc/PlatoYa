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
});
