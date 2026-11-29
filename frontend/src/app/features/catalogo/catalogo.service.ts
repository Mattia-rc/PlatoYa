import { inject, Injectable } from '@angular/core';
import { delay, Observable, of, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApiService } from '../../core/http/api.service';
import { Categoria, CategoriaRequest, Producto, ProductoRequest } from '../../core/http/api.models';

@Injectable({ providedIn: 'root' })
export class CatalogoService {
  private readonly api = inject(ApiService);
  private readonly demora = 250;
  private categorias: Categoria[] = [
    { id: 1, nombre: 'Bebidas', destino: 'BARRA', fechaBaja: null },
    { id: 2, nombre: 'Comidas', destino: 'COCINA', fechaBaja: null },
  ];
  private productos: Producto[] = [
    { id: 1, nombre: 'Cerveza (pinta)', precio: 6500, destino: 'BARRA', destinoPropio: null, categoriaId: 1, categoriaNombre: 'Bebidas', fechaBaja: null },
    { id: 2, nombre: 'Gaseosa', precio: 3500, destino: 'BARRA', destinoPropio: null, categoriaId: 1, categoriaNombre: 'Bebidas', fechaBaja: null },
    { id: 3, nombre: 'Hamburguesa completa', precio: 14000, destino: 'COCINA', destinoPropio: null, categoriaId: 2, categoriaNombre: 'Comidas', fechaBaja: null },
    { id: 4, nombre: 'Porción de papas', precio: 7000, destino: 'COCINA', destinoPropio: null, categoriaId: 2, categoriaNombre: 'Comidas', fechaBaja: null },
  ];

  listarCategorias(): Observable<Categoria[]> {
    if (environment.useMocks) return of(structuredClone(this.categorias)).pipe(delay(this.demora));
    return this.api.get<Categoria[]>('categorias', { incluirBajas: true });
  }
  crearCategoria(request: CategoriaRequest): Observable<Categoria> {
    if (!environment.useMocks) return this.api.post<Categoria, CategoriaRequest>('categorias', request);
    if (this.categorias.some((c) => c.nombre.toLowerCase() === request.nombre.toLowerCase())) return this.duplicada('categoría');
    const creada = { id: this.siguienteId(this.categorias), ...request, fechaBaja: null };
    this.categorias = [...this.categorias, creada];
    return of(structuredClone(creada)).pipe(delay(this.demora));
  }
  modificarCategoria(id: number, request: CategoriaRequest): Observable<Categoria> {
    if (!environment.useMocks) return this.api.put<Categoria, CategoriaRequest>(`categorias/${id}`, request);
    const categoria = this.categorias.find((c) => c.id === id);
    if (!categoria) return this.noExiste('La categoría');
    const actualizada = { ...categoria, ...request };
    this.categorias = this.categorias.map((c) => c.id === id ? actualizada : c);
    this.productos = this.productos.map((p) => p.categoriaId === id ? { ...p, categoriaNombre: request.nombre, destino: p.destinoPropio ?? request.destino } : p);
    return of(structuredClone(actualizada)).pipe(delay(this.demora));
  }
  bajaCategoria(id: number): Observable<unknown> { return this.estadoCategoria(id, new Date().toISOString()); }
  reactivarCategoria(id: number): Observable<Categoria> { return this.estadoCategoria(id, null) as Observable<Categoria>; }

  listarProductos(): Observable<Producto[]> {
    if (environment.useMocks) return of(structuredClone(this.productos)).pipe(delay(this.demora));
    return this.api.get<Producto[]>('productos', { incluirBajas: true });
  }
  crearProducto(request: ProductoRequest): Observable<Producto> {
    if (!environment.useMocks) return this.api.post<Producto, ProductoRequest>('productos', request);
    const categoria = this.categorias.find((c) => c.id === request.categoriaId && !c.fechaBaja);
    if (!categoria) return this.noExiste('La categoría');
    const creado: Producto = { id: this.siguienteId(this.productos), ...request, destino: request.destino ?? categoria.destino, destinoPropio: request.destino, categoriaNombre: categoria.nombre, fechaBaja: null };
    this.productos = [...this.productos, creado];
    return of(structuredClone(creado)).pipe(delay(this.demora));
  }
  modificarProducto(id: number, request: ProductoRequest): Observable<Producto> {
    if (!environment.useMocks) return this.api.put<Producto, ProductoRequest>(`productos/${id}`, request);
    const producto = this.productos.find((p) => p.id === id);
    const categoria = this.categorias.find((c) => c.id === request.categoriaId && !c.fechaBaja);
    if (!producto || !categoria) return this.noExiste(!producto ? 'El producto' : 'La categoría');
    const actualizado: Producto = { ...producto, ...request, destino: request.destino ?? categoria.destino, destinoPropio: request.destino, categoriaNombre: categoria.nombre };
    this.productos = this.productos.map((p) => p.id === id ? actualizado : p);
    return of(structuredClone(actualizado)).pipe(delay(this.demora));
  }
  bajaProducto(id: number): Observable<unknown> { return this.estadoProducto(id, new Date().toISOString()); }
  reactivarProducto(id: number): Observable<Producto> { return this.estadoProducto(id, null); }

  private estadoCategoria(id: number, fechaBaja: string | null): Observable<void | Categoria> {
    if (!environment.useMocks) return fechaBaja ? this.api.delete<void>(`categorias/${id}`) : this.api.post<Categoria>(`categorias/${id}/reactivar`, {});
    const categoria = this.categorias.find((c) => c.id === id);
    if (!categoria) return this.noExiste('La categoría');
    const actualizada = { ...categoria, fechaBaja };
    this.categorias = this.categorias.map((c) => c.id === id ? actualizada : c);
    return of(fechaBaja ? undefined : structuredClone(actualizada)).pipe(delay(this.demora));
  }
  private estadoProducto(id: number, fechaBaja: string | null): Observable<Producto> {
    if (!environment.useMocks) return fechaBaja ? this.api.delete<void>(`productos/${id}`) as unknown as Observable<Producto> : this.api.post<Producto>(`productos/${id}/reactivar`, {});
    const producto = this.productos.find((p) => p.id === id);
    if (!producto) return this.noExiste('El producto');
    const actualizado = { ...producto, fechaBaja };
    this.productos = this.productos.map((p) => p.id === id ? actualizado : p);
    return of(structuredClone(actualizado)).pipe(delay(this.demora));
  }
  private siguienteId(items: { id: number }[]): number { return Math.max(0, ...items.map((item) => item.id)) + 1; }
  private duplicada(tipo: string): Observable<never> { return throwError(() => ({ status: 409, error: { mensaje: `Ya existe una ${tipo} con ese nombre.` } })); }
  private noExiste(nombre: string): Observable<never> { return throwError(() => ({ status: 404, error: { mensaje: `${nombre} no existe.` } })); }
}
