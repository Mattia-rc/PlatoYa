package com.platoya.catalogo;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.common.error.NegocioException;
import com.platoya.common.error.RecursoNoEncontradoException;

@Service
@Transactional
public class ProductoService {
    private final ProductoRepository productos;
    private final CategoriaRepository categorias;

    public ProductoService(ProductoRepository productos, CategoriaRepository categorias) {
        this.productos = productos;
        this.categorias = categorias;
    }

    @Transactional(readOnly = true)
    public List<ProductoResponse> listar(boolean incluirBajas, boolean esAdmin) {
        return (incluirBajas && esAdmin ? productos.findTodos() : productos.findDisponibles())
                .stream().map(ProductoResponse::de).toList();
    }

    public ProductoResponse crear(ProductoRequest request) {
        Categoria categoria = categoriaActiva(request.categoriaId());
        return ProductoResponse.de(productos.save(new Producto(categoria, request.nombre(), request.precio(), request.destino())));
    }

    public ProductoResponse modificar(Long id, ProductoRequest request) {
        Producto producto = buscar(id);
        producto.modificar(categoriaActiva(request.categoriaId()), request.nombre(), request.precio(), request.destino());
        return ProductoResponse.de(producto);
    }

    public void darDeBaja(Long id) { buscar(id).darDeBaja(ahora()); }

    public ProductoResponse reactivar(Long id) {
        Producto producto = buscar(id);
        if (!producto.getCategoria().estaActiva()) {
            throw new NegocioException("RN-23", "No se puede reactivar un producto de una categoría dada de baja.");
        }
        producto.reactivar();
        return ProductoResponse.de(producto);
    }

    private Categoria categoriaActiva(Long id) {
        Categoria categoria = categorias.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La categoría no existe."));
        if (!categoria.estaActiva()) throw new NegocioException("RN-23", "La categoría está dada de baja.");
        return categoria;
    }

    private Producto buscar(Long id) {
        return productos.findByIdParaActualizar(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("El producto no existe."));
    }

    private static OffsetDateTime ahora() { return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS); }
}
