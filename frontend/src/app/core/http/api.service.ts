import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { delay, of, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { LoginRequest, LoginResponse, SessionUser } from '../auth/auth.models';
import { AbrirMesaRequest, AnularCuentaRequest, AnularItemRequest, CambiarEstadoItemRequest, ComandaResponse, CrearComandaRequest, Destino, ItemPreparacion, ItemSeguimiento, KpiMesas, KpiPreparacion, MesaResumen, Producto } from './api.models';
import { CuentaConsumo, LineaConsumo, PagoResumen, RegistrarPagoRequest } from './api.models';

interface CuentaPagadaMock { mesaId: number; mesaNumero: number; fechaApertura: string; fechaCuentaPedida: string | null; fechaCierre: string; pago: PagoResumen; lineas: LineaConsumo[]; }

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiUrl;
  private readonly mockDelayMs = 350;
  private readonly mockUsers: LoginResponse['usuario'][] = [
    { id: 1, nombre: 'Ana Administración', usuario: 'admin', rol: 'ADMIN' },
    { id: 2, nombre: 'Martín Mozo', usuario: 'mozo', rol: 'MOZO' },
    { id: 3, nombre: 'Carla Cocina', usuario: 'cocina', rol: 'COCINA' },
    { id: 4, nombre: 'Bruno Barra', usuario: 'barra', rol: 'BARRA' },
  ];
  private mockMesas: MesaResumen[] = [
    { id: 1, numero: 1, capacidad: 2, estado: 'LIBRE', fechaBaja: null, cuentaId: null, estadoCuenta: null },
    { id: 2, numero: 2, capacidad: 4, estado: 'OCUPADA', fechaBaja: null, cuentaId: 101, estadoCuenta: 'ABIERTA' },
    { id: 3, numero: 3, capacidad: 4, estado: 'LIBRE', fechaBaja: null, cuentaId: null, estadoCuenta: null },
    { id: 4, numero: 4, capacidad: 6, estado: 'OCUPADA', fechaBaja: null, cuentaId: 102, estadoCuenta: 'ABIERTA' },
    { id: 5, numero: 5, capacidad: 2, estado: 'LIBRE', fechaBaja: null, cuentaId: null, estadoCuenta: null },
    { id: 6, numero: 6, capacidad: 8, estado: 'LIBRE', fechaBaja: null, cuentaId: null, estadoCuenta: null },
    { id: 7, numero: 7, capacidad: 4, estado: 'OCUPADA', fechaBaja: null, cuentaId: 103, estadoCuenta: 'CUENTA_PEDIDA' },
    { id: 8, numero: 8, capacidad: 4, estado: 'OCUPADA', fechaBaja: null, cuentaId: null, estadoCuenta: null },
  ];
  private readonly mockProductos: Producto[] = [
    { id: 1, nombre: 'Cerveza (pinta)', precio: 6500, destino: 'BARRA', destinoPropio: null, categoriaId: 1, categoriaNombre: 'Bebidas', fechaBaja: null },
    { id: 2, nombre: 'Gaseosa', precio: 3500, destino: 'BARRA', destinoPropio: null, categoriaId: 1, categoriaNombre: 'Bebidas', fechaBaja: null },
    { id: 3, nombre: 'Hamburguesa completa', precio: 14000, destino: 'COCINA', destinoPropio: null, categoriaId: 2, categoriaNombre: 'Comidas', fechaBaja: null },
    { id: 4, nombre: 'Porción de papas', precio: 7000, destino: 'COCINA', destinoPropio: null, categoriaId: 2, categoriaNombre: 'Comidas', fechaBaja: null },
  ];
  private readonly mockNumeroComanda = new Map<number, number>();
  private readonly mockFechasEntrega = new Map<number, string>();
  private readonly mockAnulaciones = new Map<number, Pick<ItemSeguimiento, 'fechaAnulacion' | 'anuladoPorNombre' | 'motivoAnulacion' | 'merma'>>();
  private readonly mockResponsables = new Map<number, Pick<ItemSeguimiento, 'preparadoPorNombre' | 'listoPorNombre' | 'entregadoPorNombre'>>();
  private readonly mockCuentaPorItem = new Map<number, number>([[1, 101], [2, 102], [3, 103], [4, 101], [5, 102]]);
  // mockMesas solo guarda las cuentas activas: las pagadas se consultan desde acá.
  private readonly mockCuentasPagadas = new Map<number, CuentaPagadaMock>();
  private mockItems: ItemPreparacion[] = [
    { id: 1, comandaId: 201, numeroComanda: 1, mesaNumero: 2, nombreProducto: 'Hamburguesa completa', precioUnitario: 14000, cantidad: 2, observacion: 'Una sin cebolla', estado: 'PENDIENTE', destino: 'COCINA', fechaEnvio: new Date(Date.now() - 9 * 60000).toISOString(), fechaPreparacion: null, fechaListo: null },
    { id: 2, comandaId: 202, numeroComanda: 1, mesaNumero: 4, nombreProducto: 'Porción de papas', precioUnitario: 7000, cantidad: 1, observacion: null, estado: 'LISTO', destino: 'COCINA', fechaEnvio: new Date(Date.now() - 6 * 60000).toISOString(), fechaPreparacion: new Date(Date.now() - 4 * 60000).toISOString(), fechaListo: new Date(Date.now() - 60000).toISOString() },
    { id: 3, comandaId: 203, numeroComanda: 2, mesaNumero: 7, nombreProducto: 'Pizza especial', precioUnitario: 12500, cantidad: 1, observacion: 'Masa bien cocida', estado: 'PENDIENTE', destino: 'COCINA', fechaEnvio: new Date(Date.now() - 3 * 60000).toISOString(), fechaPreparacion: null, fechaListo: null },
    { id: 4, comandaId: 201, numeroComanda: 1, mesaNumero: 2, nombreProducto: 'Cerveza pinta', precioUnitario: 6500, cantidad: 2, observacion: null, estado: 'PENDIENTE', destino: 'BARRA', fechaEnvio: new Date(Date.now() - 9 * 60000).toISOString(), fechaPreparacion: null, fechaListo: null },
    { id: 5, comandaId: 202, numeroComanda: 1, mesaNumero: 4, nombreProducto: 'Gaseosa', precioUnitario: 3500, cantidad: 3, observacion: 'Dos sin hielo', estado: 'EN_PREPARACION', destino: 'BARRA', fechaEnvio: new Date(Date.now() - 5 * 60000).toISOString(), fechaPreparacion: new Date(Date.now() - 3 * 60000).toISOString(), fechaListo: null },
  ];

  get<T>(endpoint: string, params?: Record<string, string | number | boolean>): Observable<T> {
    let httpParams = new HttpParams();
    Object.entries(params ?? {}).forEach(([key, value]) => httpParams = httpParams.set(key, String(value)));
    return this.http.get<T>(this.url(endpoint), { params: httpParams });
  }

  post<TResponse, TBody = unknown>(endpoint: string, body: TBody): Observable<TResponse> {
    return this.http.post<TResponse>(this.url(endpoint), body);
  }

  put<TResponse, TBody = unknown>(endpoint: string, body: TBody): Observable<TResponse> {
    return this.http.put<TResponse>(this.url(endpoint), body);
  }

  patch<TResponse, TBody = unknown>(endpoint: string, body: TBody): Observable<TResponse> {
    return this.http.patch<TResponse>(this.url(endpoint), body);
  }

  delete<T>(endpoint: string): Observable<T> {
    return this.http.delete<T>(this.url(endpoint));
  }

  login(credentials: LoginRequest): Observable<LoginResponse> {
    if (environment.useMocks) {
      const usuario = this.mockUsers.find((item) => item.usuario === credentials.usuario);
      if (!usuario || credentials.contrasena !== '1234') {
        return throwError(() => ({ status: 401, error: { mensaje: 'Usuario o contraseña incorrectos.' } }));
      }
      return of({ token: `mock-token-${usuario.rol.toLowerCase()}`, usuario }).pipe(delay(this.mockDelayMs));
    }
    return this.post<LoginResponse, LoginRequest>('auth/login', credentials);
  }

  obtenerMesas(): Observable<MesaResumen[]> {
    if (environment.useMocks) return of(structuredClone(this.mockMesas)).pipe(delay(this.mockDelayMs));
    return this.get<MesaResumen[]>('mesas');
  }

  obtenerKpisMesas(): Observable<KpiMesas> {
    if (environment.useMocks) {
      const mesasLibres = this.mockMesas.filter((mesa) => mesa.estado === 'LIBRE').length;
      const mesasOcupadas = this.mockMesas.filter((mesa) => mesa.estado === 'OCUPADA').length;
      const cuentasAbiertas = this.mockMesas.filter((mesa) => mesa.estadoCuenta === 'ABIERTA').length;
      const cuentasPedidas = this.mockMesas.filter((mesa) => mesa.estadoCuenta === 'CUENTA_PEDIDA').length;
      return of({
        totalMesas: this.mockMesas.length,
        mesasLibres,
        mesasOcupadas,
        cuentasAbiertas,
        cuentasPedidas,
        ocupacionPorcentaje: this.mockMesas.length ? Math.round((mesasOcupadas / this.mockMesas.length) * 100) : 0,
      }).pipe(delay(this.mockDelayMs));
    }
    return this.get<KpiMesas>('mesas/resumen');
  }

  abrirMesa(mesaId: number): Observable<MesaResumen> {
    if (environment.useMocks) {
      const mesa = this.mockMesas.find((item) => item.id === mesaId);
      if (!mesa || mesa.cuentaId) return throwError(() => ({ status: 409, error: { mensaje: 'La mesa ya tiene una cuenta activa.', codigo: 'RN-01' } }));
      const actualizada: MesaResumen = { ...mesa, estado: 'OCUPADA', cuentaId: 100 + mesaId, estadoCuenta: 'ABIERTA' };
      this.mockMesas = this.mockMesas.map((item) => item.id === mesaId ? actualizada : item);
      return of(structuredClone(actualizada)).pipe(delay(this.mockDelayMs));
    }
    return this.post<MesaResumen, AbrirMesaRequest>('cuentas', { mesaId });
  }

  pedirCuenta(cuentaId: number): Observable<MesaResumen> {
    if (environment.useMocks) {
      const mesa = this.mockMesas.find((item) => item.cuentaId === cuentaId);
      if (!mesa || mesa.estadoCuenta !== 'ABIERTA') return throwError(() => ({ status: 409, error: { mensaje: 'Solo se puede solicitar una cuenta abierta.' } }));
      const actualizada: MesaResumen = { ...mesa, estadoCuenta: 'CUENTA_PEDIDA' };
      this.actualizarMesaMock(actualizada);
      return of(structuredClone(actualizada)).pipe(delay(this.mockDelayMs));
    }
    return this.post<MesaResumen>(`cuentas/${cuentaId}/pedir`, {});
  }

  anularCuenta(cuentaId: number, motivo: string): Observable<MesaResumen> {
    if (environment.useMocks) {
      const mesa = this.mockMesas.find((item) => item.cuentaId === cuentaId);
      if (!mesa) return throwError(() => ({ status: 404, error: { mensaje: 'La cuenta no existe.' } }));
      const actualizada: MesaResumen = { ...mesa, cuentaId: null, estadoCuenta: null };
      this.actualizarMesaMock(actualizada);
      return of(structuredClone(actualizada)).pipe(delay(this.mockDelayMs));
    }
    return this.post<MesaResumen, AnularCuentaRequest>(`cuentas/${cuentaId}/anular`, { motivo });
  }

  liberarMesa(mesaId: number): Observable<MesaResumen> {
    if (environment.useMocks) {
      const mesa = this.mockMesas.find((item) => item.id === mesaId);
      if (!mesa || mesa.cuentaId) return throwError(() => ({ status: 409, error: { mensaje: 'La mesa no se puede liberar.' } }));
      const actualizada: MesaResumen = { ...mesa, estado: 'LIBRE' };
      this.actualizarMesaMock(actualizada);
      return of(structuredClone(actualizada)).pipe(delay(this.mockDelayMs));
    }
    return this.post<MesaResumen>(`mesas/${mesaId}/liberar`, {});
  }

  obtenerProductos(): Observable<Producto[]> {
    if (environment.useMocks) return of(structuredClone(this.mockProductos)).pipe(delay(this.mockDelayMs));
    return this.get<Producto[]>('productos');
  }

  enviarComanda(cuentaId: number, request: CrearComandaRequest): Observable<ComandaResponse> {
    if (environment.useMocks) {
      const mesa = this.mockMesas.find((item) => item.cuentaId === cuentaId);
      if (!mesa) return throwError(() => ({ status: 404, error: { mensaje: 'La cuenta no existe.' } }));
      const productos = request.items.map((linea) => this.mockProductos.find((producto) => producto.id === linea.productoId));
      if (productos.some((producto) => !producto)) {
        return throwError(() => ({ status: 409, error: { mensaje: 'Uno o más productos ya no están disponibles. Revisá la comanda y volvé a enviarla.', codigo: 'RN-23' } }));
      }
      const numero = (this.mockNumeroComanda.get(cuentaId) ?? 0) + 1;
      this.mockNumeroComanda.set(cuentaId, numero);
      this.actualizarMesaMock({ ...mesa, estadoCuenta: 'ABIERTA' });
      const comandaId = Date.now();
      const fechaEnvio = new Date().toISOString();
      const respuesta: ComandaResponse = {
        id: comandaId,
        cuentaId,
        estadoCuenta: 'ABIERTA',
        numero,
        fechaEnvio,
        items: request.items.map((linea, indice) => {
          const producto = productos[indice]!;
          return {
            id: Date.now() + indice,
            productoId: producto.id,
            nombreProducto: producto.nombre,
            precioUnitario: producto.precio,
            destino: producto.destino,
            cantidad: linea.cantidad,
            observacion: linea.observacion?.trim() || null,
            estado: 'PENDIENTE',
          };
        }),
      };
      this.mockItems = [
        ...this.mockItems,
        ...respuesta.items.map((item) => ({
          id: item.id,
          comandaId,
          numeroComanda: numero,
          mesaNumero: mesa.numero,
          nombreProducto: item.nombreProducto,
          precioUnitario: item.precioUnitario,
          cantidad: item.cantidad,
          observacion: item.observacion,
          estado: item.estado,
          destino: item.destino,
          fechaEnvio,
          fechaPreparacion: null,
          fechaListo: null,
        })),
      ];
      respuesta.items.forEach((item) => this.mockCuentaPorItem.set(item.id, cuentaId));
      return of(respuesta).pipe(delay(this.mockDelayMs));
    }
    return this.post<ComandaResponse, CrearComandaRequest>(`cuentas/${cuentaId}/comandas`, request);
  }

  obtenerItemsPorSector(destino: Destino): Observable<ItemPreparacion[]> {
    if (environment.useMocks) {
      const items = this.mockItems.filter((item) => item.destino === destino).sort((a, b) => a.fechaEnvio.localeCompare(b.fechaEnvio));
      return of(structuredClone(items)).pipe(delay(this.mockDelayMs));
    }
    return this.get<ItemPreparacion[]>('preparacion/items', { destino });
  }

  obtenerKpisPreparacion(destino: Destino): Observable<KpiPreparacion> {
    if (environment.useMocks) {
      const items = this.mockItems.filter((item) => item.destino === destino);
      const duraciones = items
        .filter((item) => item.fechaPreparacion && item.fechaListo)
        .map((item) => (new Date(item.fechaListo!).getTime() - new Date(item.fechaPreparacion!).getTime()) / 60000);
      return of({
        totalItems: items.filter((item) => item.estado !== 'ANULADO').length,
        pendientes: items.filter((item) => item.estado === 'PENDIENTE').length,
        enPreparacion: items.filter((item) => item.estado === 'EN_PREPARACION').length,
        listos: items.filter((item) => item.estado === 'LISTO').length,
        anulados: items.filter((item) => item.estado === 'ANULADO').length,
        tiempoPromedioMinutos: duraciones.length ? Math.round(duraciones.reduce((total, minutos) => total + minutos, 0) / duraciones.length) : 0,
      }).pipe(delay(this.mockDelayMs));
    }
    return this.get<KpiPreparacion>('preparacion/resumen', { destino });
  }

  cambiarEstadoItem(itemId: number, estado: CambiarEstadoItemRequest['estado']): Observable<ItemPreparacion> {
    if (environment.useMocks) {
      const item = this.mockItems.find((actual) => actual.id === itemId);
      if (!item) return throwError(() => ({ status: 404, error: { mensaje: 'No se encontró el ítem.' } }));
      const transicionValida = (item.estado === 'PENDIENTE' && estado === 'EN_PREPARACION')
        || (item.estado === 'EN_PREPARACION' && estado === 'LISTO');
      if (!transicionValida) return throwError(() => ({ status: 409, error: { mensaje: 'El cambio de estado no está permitido.' } }));
      const fecha = new Date().toISOString();
      const actualizado: ItemPreparacion = {
        ...item,
        estado,
        fechaPreparacion: estado === 'EN_PREPARACION' ? fecha : item.fechaPreparacion,
        fechaListo: estado === 'LISTO' ? fecha : item.fechaListo,
      };
      this.mockItems = this.mockItems.map((actual) => actual.id === itemId ? actualizado : actual);
      this.registrarResponsableMock(itemId, estado === 'EN_PREPARACION' ? 'preparadoPorNombre' : 'listoPorNombre');
      return of(structuredClone(actualizado)).pipe(delay(this.mockDelayMs));
    }
    return this.patch<ItemPreparacion, CambiarEstadoItemRequest>(`preparacion/items/${itemId}/estado`, { estado });
  }

  obtenerItemsCuenta(cuentaId: number): Observable<ItemSeguimiento[]> {
    if (environment.useMocks) {
      const mesa = this.mockMesas.find((actual) => actual.cuentaId === cuentaId);
      if (!mesa) return throwError(() => ({ status: 404, error: { mensaje: 'La cuenta no existe.' } }));
      const items = this.mockItems
        .filter((item) => this.mockCuentaPorItem.get(item.id) === cuentaId)
        .sort((a, b) => a.fechaEnvio.localeCompare(b.fechaEnvio) || a.comandaId - b.comandaId || a.id - b.id)
        .map((item) => this.aItemSeguimiento(item, cuentaId));
      return of(structuredClone(items)).pipe(delay(this.mockDelayMs));
    }
    return this.get<ItemSeguimiento[]>(`cuentas/${cuentaId}/items`);
  }

  entregarItem(itemId: number): Observable<ItemSeguimiento> {
    if (environment.useMocks) {
      const item = this.mockItems.find((actual) => actual.id === itemId);
      if (!item) return throwError(() => ({ status: 404, error: { mensaje: 'No se encontró el ítem.' } }));
      if (item.estado !== 'LISTO') return throwError(() => ({ status: 409, error: { mensaje: 'Solo se puede entregar un ítem listo.' } }));
      const cuentaId = this.mockCuentaPorItem.get(itemId);
      if (!cuentaId) return throwError(() => ({ status: 404, error: { mensaje: 'La cuenta no existe.' } }));
      const fechaEntrega = new Date().toISOString();
      const actualizado: ItemPreparacion = { ...item, estado: 'ENTREGADO' };
      this.mockItems = this.mockItems.map((actual) => actual.id === itemId ? actualizado : actual);
      this.mockFechasEntrega.set(itemId, fechaEntrega);
      this.registrarResponsableMock(itemId, 'entregadoPorNombre');
      return of(this.aItemSeguimiento(actualizado, cuentaId)).pipe(delay(this.mockDelayMs));
    }
    return this.post<ItemSeguimiento>(`items/${itemId}/entregar`, {});
  }

  anularItem(itemId: number, motivo: string | null): Observable<ItemSeguimiento> {
    if (environment.useMocks) {
      const usuario = this.usuarioMock();
      if (!usuario) return throwError(() => ({ status: 401, error: { mensaje: 'Tenés que iniciar sesión.' } }));
      const item = this.mockItems.find((actual) => actual.id === itemId);
      const cuentaId = this.mockCuentaPorItem.get(itemId);
      if (!item || !cuentaId) return throwError(() => ({ status: 404, error: { mensaje: 'El ítem no existe.' } }));
      if (usuario.rol === 'MOZO' && item.estado === 'LISTO') {
        return throwError(() => ({ status: 403, error: { mensaje: 'No tenés permiso para realizar esta operación.' } }));
      }
      if (item.estado === 'ANULADO') return throwError(() => ({ status: 409, error: { mensaje: 'El ítem ya está anulado.' } }));
      if (item.estado === 'ENTREGADO') {
        return throwError(() => ({ status: 409, error: { codigo: 'RN-20', mensaje: 'Un ítem entregado no se puede anular.' } }));
      }
      const motivoNormalizado = motivo?.trim() || null;
      const comenzado = item.fechaPreparacion !== null;
      if (comenzado && !motivoNormalizado) {
        return throwError(() => ({ status: 409, error: { mensaje: 'El motivo es obligatorio porque la preparación ya comenzó.', codigo: 'RN-17' } }));
      }
      const actualizado: ItemPreparacion = { ...item, estado: 'ANULADO' };
      this.mockItems = this.mockItems.map((actual) => actual.id === itemId ? actualizado : actual);
      this.mockAnulaciones.set(itemId, {
        fechaAnulacion: new Date().toISOString(),
        anuladoPorNombre: usuario.nombre,
        motivoAnulacion: motivoNormalizado,
        merma: comenzado,
      });
      return of(this.aItemSeguimiento(actualizado, cuentaId)).pipe(delay(this.mockDelayMs));
    }
    return this.post<ItemSeguimiento, AnularItemRequest>(`items/${itemId}/anular`, { motivo });
  }

  obtenerConsumoCuenta(cuentaId: number): Observable<CuentaConsumo> {
    if (environment.useMocks) {
      const usuario = this.usuarioMock();
      if (!usuario) return throwError(() => ({ status: 401, error: { mensaje: 'Tenés que iniciar sesión.' } }));
      if (usuario.rol === 'COCINA' || usuario.rol === 'BARRA') {
        return throwError(() => ({ status: 403, error: { mensaje: 'No tenés permiso para realizar esta operación.' } }));
      }
      const consumo = this.consumoMock(cuentaId);
      if (!consumo) return throwError(() => ({ status: 404, error: { mensaje: 'La cuenta no existe.' } }));
      return of(consumo).pipe(delay(this.mockDelayMs));
    }
    return this.get<CuentaConsumo>(`cuentas/${cuentaId}/consumo`);
  }

  registrarPago(cuentaId: number, request: RegistrarPagoRequest): Observable<CuentaConsumo> {
    if (environment.useMocks) {
      const usuario = this.usuarioMock();
      if (!usuario) return throwError(() => ({ status: 401, error: { mensaje: 'Tenés que iniciar sesión.' } }));
      if (usuario.rol !== 'ADMIN') {
        return throwError(() => ({ status: 403, error: { mensaje: 'No tenés permiso para realizar esta operación.' } }));
      }
      const consumo = this.consumoMock(cuentaId);
      if (!consumo) return throwError(() => ({ status: 404, error: { mensaje: 'La cuenta no existe.' } }));
      if (consumo.estado === 'PAGADA') {
        return throwError(() => ({ status: 409, error: { mensaje: 'La cuenta ya tiene un pago registrado.', codigo: 'RN-26' } }));
      }
      if (consumo.estado === 'ABIERTA') {
        return throwError(() => ({ status: 409, error: { mensaje: 'Solo se puede registrar el pago de una cuenta pedida.' } }));
      }
      if (!consumo.lineas.some((linea) => linea.estado !== 'ANULADO')) {
        return throwError(() => ({ status: 409, error: { mensaje: 'La cuenta no tiene consumos para cobrar. Si corresponde, anulala.' } }));
      }
      const pendientes = consumo.itemsPendientes;
      if (pendientes > 0) {
        const faltan = pendientes === 1 ? 'queda 1 ítem' : `quedan ${pendientes} ítems`;
        return throwError(() => ({ status: 409, error: { mensaje: `No se puede registrar el pago: ${faltan} sin entregar ni anular.`, codigo: 'RN-25' } }));
      }
      if (Math.round(request.monto * 100) !== Math.round(consumo.total * 100)) {
        return throwError(() => ({ status: 409, error: { mensaje: 'El monto no coincide con el total actual de la cuenta. Revisá el total y volvé a confirmar.', codigo: 'RN-26' } }));
      }
      const fecha = new Date().toISOString();
      this.mockCuentasPagadas.set(cuentaId, {
        mesaId: consumo.mesaId,
        mesaNumero: consumo.mesaNumero,
        fechaApertura: consumo.fechaApertura,
        fechaCuentaPedida: consumo.fechaCuentaPedida,
        fechaCierre: fecha,
        pago: { monto: consumo.total, medioPago: request.medioPago, fechaPago: fecha, registradoPorNombre: usuario.nombre },
        lineas: consumo.lineas,
      });
      const mesa = this.mockMesas.find((item) => item.cuentaId === cuentaId)!;
      this.actualizarMesaMock({ ...mesa, estado: 'OCUPADA', cuentaId: null, estadoCuenta: null });
      return of(this.consumoMock(cuentaId)!).pipe(delay(this.mockDelayMs));
    }
    return this.post<CuentaConsumo, RegistrarPagoRequest>(`cuentas/${cuentaId}/pago`, request);
  }

  private url(endpoint: string): string {
    const cleanEndpoint = endpoint.replace(/^\/+/, '');
    return `${this.baseUrl}/${cleanEndpoint}`;
  }

  // No se usa AuthService porque inyecta ApiService y la dependencia sería circular.
  private usuarioMock(): SessionUser | null {
    try { return JSON.parse(sessionStorage.getItem('platoya_usuario') ?? 'null') as SessionUser | null; }
    catch { return null; }
  }

  private registrarResponsableMock(itemId: number, campo: 'preparadoPorNombre' | 'listoPorNombre' | 'entregadoPorNombre'): void {
    const actuales = this.mockResponsables.get(itemId) ?? { preparadoPorNombre: null, listoPorNombre: null, entregadoPorNombre: null };
    this.mockResponsables.set(itemId, { ...actuales, [campo]: this.usuarioMock()?.nombre ?? null });
  }

  private actualizarMesaMock(actualizada: MesaResumen): void {
    this.mockMesas = this.mockMesas.map((mesa) => mesa.id === actualizada.id ? actualizada : mesa);
  }

  private aItemSeguimiento(item: ItemPreparacion, cuentaId: number): ItemSeguimiento {
    return {
      id: item.id,
      cuentaId,
      comandaId: item.comandaId,
      numeroComanda: item.numeroComanda,
      mesaNumero: item.mesaNumero,
      nombreProducto: item.nombreProducto,
      cantidad: item.cantidad,
      observacion: item.observacion,
      estado: item.estado,
      destino: item.destino,
      fechaEnvio: item.fechaEnvio,
      fechaPreparacion: item.fechaPreparacion,
      preparadoPorNombre: null,
      fechaListo: item.fechaListo,
      listoPorNombre: null,
      fechaEntrega: this.mockFechasEntrega.get(item.id) ?? null,
      entregadoPorNombre: null,
      fechaAnulacion: null,
      anuladoPorNombre: null,
      motivoAnulacion: null,
      merma: false,
      ...this.mockResponsables.get(item.id),
      ...this.mockAnulaciones.get(item.id),
    };
  }

  // abrirMesa del mock reutiliza el id 100 + mesaId: una cuenta activa tiene prioridad sobre una pagada con ese id.
  private consumoMock(cuentaId: number): CuentaConsumo | null {
    const mesa = this.mockMesas.find((item) => item.cuentaId === cuentaId);
    const pagada = this.mockCuentasPagadas.get(cuentaId);
    if (!mesa?.estadoCuenta && pagada) {
      const consumo: CuentaConsumo = {
        cuentaId,
        mesaId: pagada.mesaId,
        mesaNumero: pagada.mesaNumero,
        estado: 'PAGADA',
        fechaApertura: pagada.fechaApertura,
        fechaCuentaPedida: pagada.fechaCuentaPedida,
        fechaCierre: pagada.fechaCierre,
        lineas: pagada.lineas,
        total: pagada.pago.monto,
        itemsPendientes: 0,
        pago: pagada.pago,
      };
      return structuredClone(consumo);
    }
    if (!mesa || !mesa.estadoCuenta) return null;
    const items = this.mockItems
      .filter((item) => this.mockCuentaPorItem.get(item.id) === cuentaId)
      .sort((a, b) => a.fechaEnvio.localeCompare(b.fechaEnvio) || a.comandaId - b.comandaId || a.id - b.id);
    const lineas: LineaConsumo[] = items.map((item) => ({
      itemId: item.id,
      numeroComanda: item.numeroComanda,
      nombreProducto: item.nombreProducto,
      cantidad: item.cantidad,
      observacion: item.observacion,
      precioUnitario: item.precioUnitario,
      subtotal: item.estado === 'ANULADO' ? 0 : item.precioUnitario * item.cantidad,
      estado: item.estado,
      merma: this.mockAnulaciones.get(item.id)?.merma ?? false,
    }));
    const ahora = new Date().toISOString();
    return {
      cuentaId,
      mesaId: mesa.id,
      mesaNumero: mesa.numero,
      estado: mesa.estadoCuenta,
      fechaApertura: items[0]?.fechaEnvio ?? ahora,
      fechaCuentaPedida: mesa.estadoCuenta === 'CUENTA_PEDIDA' ? ahora : null,
      fechaCierre: null,
      lineas,
      total: lineas.reduce((total, linea) => total + linea.subtotal, 0),
      itemsPendientes: items.filter((item) => item.estado === 'PENDIENTE' || item.estado === 'EN_PREPARACION' || item.estado === 'LISTO').length,
      pago: null,
    };
  }
}
