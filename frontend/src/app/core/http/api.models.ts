import { UserRole } from '../auth/auth.models';

export interface ApiError { mensaje: string; codigo?: string; detalles?: Record<string, string>; }
export type EstadoMesa = 'LIBRE' | 'OCUPADA';
export type EstadoItem = 'PENDIENTE' | 'EN_PREPARACION' | 'LISTO' | 'ENTREGADO' | 'ANULADO';
export type Destino = 'COCINA' | 'BARRA';

export interface MesaAdministracion { id: number; numero: number; capacidad: number; estado: EstadoMesa; fechaBaja: string | null; }
export interface MesaResumen extends MesaAdministracion {
  cuentaId: number | null;
  estadoCuenta: 'ABIERTA' | 'CUENTA_PEDIDA' | null;
}
export interface MesaRequest { numero: number; capacidad: number; }

export interface Categoria { id: number; nombre: string; destino: Destino; fechaBaja: string | null; }
export interface CategoriaRequest { nombre: string; destino: Destino; }
export interface Producto {
  id: number;
  nombre: string;
  precio: number;
  destino: Destino;
  destinoPropio: Destino | null;
  categoriaId: number;
  categoriaNombre: string;
  fechaBaja: string | null;
}
export interface ProductoRequest { categoriaId: number; nombre: string; precio: number; destino: Destino | null; }

export interface KpiMesas {
  totalMesas: number;
  mesasLibres: number;
  mesasOcupadas: number;
  cuentasAbiertas: number;
  cuentasPedidas: number;
  ocupacionPorcentaje: number;
}

export interface ItemPreparacion {
  id: number;
  comandaId: number;
  numeroComanda: number;
  mesaNumero: number;
  nombreProducto: string;
  precioUnitario: number;
  cantidad: number;
  observacion: string | null;
  estado: EstadoItem;
  destino: Destino;
  fechaEnvio: string;
  fechaPreparacion: string | null;
  fechaListo: string | null;
}

export interface ItemSeguimiento {
  id: number;
  cuentaId: number;
  comandaId: number;
  numeroComanda: number;
  mesaNumero: number;
  nombreProducto: string;
  cantidad: number;
  observacion: string | null;
  estado: EstadoItem;
  destino: Destino;
  fechaEnvio: string;
  fechaPreparacion: string | null;
  preparadoPorNombre: string | null;
  fechaListo: string | null;
  listoPorNombre: string | null;
  fechaEntrega: string | null;
  entregadoPorNombre: string | null;
  fechaAnulacion: string | null;
  anuladoPorNombre: string | null;
  motivoAnulacion: string | null;
  merma: boolean;
}
export interface AnularItemRequest { motivo: string | null; }

export interface KpiPreparacion {
  totalItems: number;
  pendientes: number;
  enPreparacion: number;
  listos: number;
  anulados: number;
  tiempoPromedioMinutos: number;
}

export type EstadoCuenta = 'ABIERTA' | 'CUENTA_PEDIDA' | 'PAGADA' | 'ANULADA';
export interface CrearItemComandaRequest { productoId: number; cantidad: number; observacion?: string | null; }
export interface CrearComandaRequest { items: CrearItemComandaRequest[]; }
export interface ItemComandaResponse {
  id: number;
  productoId: number;
  nombreProducto: string;
  precioUnitario: number;
  destino: Destino;
  cantidad: number;
  observacion: string | null;
  estado: EstadoItem;
}
export interface ComandaResponse {
  id: number;
  cuentaId: number;
  estadoCuenta: EstadoCuenta;
  numero: number;
  fechaEnvio: string;
  items: ItemComandaResponse[];
}

export interface AbrirMesaRequest { mesaId: number; }
export interface AnularCuentaRequest { motivo: string; }
export interface CambiarEstadoItemRequest { estado: 'EN_PREPARACION' | 'LISTO'; }
export interface Usuario { id: number; nombre: string; usuario: string; rol: UserRole; fechaBaja: string | null; }
export interface UsuarioAltaRequest { nombre: string; usuario: string; contrasena: string; rol: UserRole; }
export interface UsuarioModificacionRequest { nombre: string; rol: UserRole; contrasena?: string; }

export type MedioPago = 'EFECTIVO' | 'DEBITO' | 'CREDITO' | 'TRANSFERENCIA' | 'QR';
export interface LineaConsumo {
  itemId: number;
  numeroComanda: number;
  nombreProducto: string;
  cantidad: number;
  observacion: string | null;
  precioUnitario: number;
  subtotal: number;
  estado: EstadoItem;
  merma: boolean;
}
export interface PagoResumen { monto: number; medioPago: MedioPago; fechaPago: string; registradoPorNombre: string; }
export interface CuentaConsumo {
  cuentaId: number;
  mesaId: number;
  mesaNumero: number;
  estado: EstadoCuenta;
  fechaApertura: string;
  fechaCuentaPedida: string | null;
  fechaCierre: string | null;
  lineas: LineaConsumo[];
  total: number;
  itemsPendientes: number;
  pago: PagoResumen | null;
}
export interface RegistrarPagoRequest { medioPago: MedioPago; monto: number; }
