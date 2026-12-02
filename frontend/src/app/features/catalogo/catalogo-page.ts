import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ConfirmationService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { ConfirmDialogModule } from 'primeng/confirmdialog';
import { DialogModule } from 'primeng/dialog';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { ProgressSpinnerModule } from 'primeng/progressspinner';
import { SelectModule } from 'primeng/select';
import { SelectButtonModule } from 'primeng/selectbutton';
import { TableModule } from 'primeng/table';
import { TagModule } from 'primeng/tag';
import { forkJoin, Observable } from 'rxjs';
import { ApiError, Categoria, CategoriaRequest, Destino, Producto, ProductoRequest } from '../../core/http/api.models';
import { CatalogoService } from './catalogo.service';

type Filtro = 'activos' | 'todos';
type TipoDialogo = 'categoria' | 'producto' | null;
interface ErrorApi { status: number; error?: ApiError; }

@Component({
  selector: 'app-catalogo-page', standalone: true,
  imports: [CurrencyPipe, DatePipe, FormsModule, ReactiveFormsModule, ButtonModule, ConfirmDialogModule, DialogModule, InputNumberModule, InputTextModule, ProgressSpinnerModule, SelectModule, SelectButtonModule, TableModule, TagModule],
  providers: [ConfirmationService], templateUrl: './catalogo-page.html', styleUrl: './catalogo-page.css',
})
export class CatalogoPage {
  private readonly servicio = inject(CatalogoService);
  private readonly confirmacion = inject(ConfirmationService);
  private readonly fb = inject(FormBuilder);
  protected readonly destinos: Destino[] = ['COCINA', 'BARRA'];
  protected readonly destinosProducto = [{ label: 'Heredar de categoría', value: null }, { label: 'Cocina', value: 'COCINA' }, { label: 'Barra', value: 'BARRA' }];
  protected readonly opcionesFiltro = [{ label: 'Activos', value: 'activos' }, { label: 'Todos', value: 'todos' }];
  protected readonly categorias = signal<Categoria[]>([]);
  protected readonly productos = signal<Producto[]>([]);
  protected readonly filtro = signal<Filtro>('activos');
  protected readonly cargando = signal(true);
  protected readonly procesando = signal(false);
  protected readonly error = signal('');
  protected readonly errorDialogo = signal('');
  protected readonly dialogo = signal<TipoDialogo>(null);
  protected readonly categoriaEditando = signal<Categoria | null>(null);
  protected readonly productoEditando = signal<Producto | null>(null);
  protected readonly categoriasActivas = computed(() => this.categorias().filter((c) => !c.fechaBaja));
  protected readonly categoriasVisibles = computed(() => this.filtro() === 'activos' ? this.categoriasActivas() : this.categorias());
  protected readonly productosVisibles = computed(() => this.filtro() === 'activos'
    ? this.productos().filter((producto) => !producto.fechaBaja && this.categoriaActiva(producto))
    : this.productos());
  protected readonly formCategoria = this.fb.nonNullable.group({ nombre: ['', [Validators.required, Validators.maxLength(80)]], destino: [null as Destino | null, Validators.required] });
  protected readonly formProducto = this.fb.group({ categoriaId: [null as number | null, Validators.required], nombre: ['', [Validators.required, Validators.maxLength(120)]], precio: [0, [Validators.required, Validators.min(0)]], destino: [null as Destino | null] });

  constructor() { this.cargar(); }

  protected nuevaCategoria(): void { this.categoriaEditando.set(null); this.formCategoria.reset(); this.abrir('categoria'); }
  protected editarCategoria(c: Categoria): void { this.categoriaEditando.set(c); this.formCategoria.setValue({ nombre: c.nombre, destino: c.destino }); this.abrir('categoria'); }
  protected nuevoProducto(): void { this.productoEditando.set(null); this.formProducto.reset({ precio: 0, destino: null }); this.abrir('producto'); }
  protected editarProducto(p: Producto): void { this.productoEditando.set(p); this.formProducto.setValue({ categoriaId: p.categoriaId, nombre: p.nombre, precio: p.precio, destino: p.destinoPropio }); this.abrir('producto'); }

  protected guardarCategoria(): void {
    this.formCategoria.markAllAsTouched(); if (this.formCategoria.invalid) return;
    const valor = this.formCategoria.getRawValue();
    const request: CategoriaRequest = { nombre: valor.nombre.trim(), destino: valor.destino as Destino };
    const actual = this.categoriaEditando();
    this.guardar(actual ? this.servicio.modificarCategoria(actual.id, request) : this.servicio.crearCategoria(request));
  }
  protected guardarProducto(): void {
    this.formProducto.markAllAsTouched(); if (this.formProducto.invalid) return;
    const valor = this.formProducto.getRawValue();
    const request: ProductoRequest = { categoriaId: valor.categoriaId!, nombre: valor.nombre!.trim(), precio: valor.precio!, destino: valor.destino };
    const actual = this.productoEditando();
    this.guardar(actual ? this.servicio.modificarProducto(actual.id, request) : this.servicio.crearProducto(request));
  }

  protected confirmarBaja(tipo: 'categoría' | 'producto', item: Categoria | Producto): void {
    this.confirmacion.confirm({ header: 'Dar de baja', message: `¿Dar de baja ${tipo === 'categoría' ? 'la categoría' : 'el producto'} “${item.nombre}”?`, icon: 'pi pi-exclamation-triangle', acceptLabel: 'Aceptar', rejectLabel: 'Cancelar', rejectButtonProps: { severity: 'secondary', outlined: true }, acceptButtonProps: { severity: 'danger' }, accept: () => this.ejecutar(tipo === 'categoría' ? this.servicio.bajaCategoria(item.id) : this.servicio.bajaProducto(item.id)) });
  }
  protected reactivar(tipo: 'categoría' | 'producto', id: number): void { this.ejecutar(tipo === 'categoría' ? this.servicio.reactivarCategoria(id) : this.servicio.reactivarProducto(id)); }

  protected categoriaActiva(producto: Producto): boolean {
    return this.categorias().some((categoria) => categoria.id === producto.categoriaId && !categoria.fechaBaja);
  }

  protected estadoProducto(producto: Producto): string {
    if (producto.fechaBaja) return 'Dado de baja';
    return this.categoriaActiva(producto) ? 'Activo' : 'Categoría dada de baja';
  }

  private abrir(tipo: TipoDialogo): void { this.errorDialogo.set(''); this.dialogo.set(tipo); }
  private guardar(operacion: Observable<unknown>): void {
    this.procesando.set(true); this.errorDialogo.set('');
    operacion.subscribe({ next: () => { this.procesando.set(false); this.dialogo.set(null); this.cargar(); }, error: (e: ErrorApi) => { this.procesando.set(false); this.errorDialogo.set(e.error?.mensaje ?? 'No se pudo guardar.'); } });
  }
  private ejecutar(operacion: Observable<unknown>): void {
    this.procesando.set(true); this.error.set('');
    operacion.subscribe({ next: () => { this.procesando.set(false); this.cargar(); }, error: (e: ErrorApi) => { this.procesando.set(false); this.error.set(e.error?.mensaje ?? 'No se pudo completar la operación.'); } });
  }
  private cargar(): void {
    this.cargando.set(true);
    forkJoin({ categorias: this.servicio.listarCategorias(), productos: this.servicio.listarProductos() }).subscribe({ next: ({ categorias, productos }) => { this.categorias.set(categorias); this.productos.set(productos); this.cargando.set(false); }, error: () => { this.error.set('No se pudo cargar el catálogo.'); this.cargando.set(false); } });
  }
}
