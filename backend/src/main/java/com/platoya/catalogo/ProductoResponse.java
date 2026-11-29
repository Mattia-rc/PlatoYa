package com.platoya.catalogo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record ProductoResponse(Long id, String nombre, BigDecimal precio, Destino destino, Destino destinoPropio,
        Long categoriaId, String categoriaNombre, OffsetDateTime fechaBaja) {
    public static ProductoResponse de(Producto producto) {
        return new ProductoResponse(producto.getId(), producto.getNombre(), producto.getPrecio(),
                producto.getDestinoEfectivo(), producto.getDestino(), producto.getCategoria().getId(),
                producto.getCategoria().getNombre(), producto.getFechaBaja());
    }
}
