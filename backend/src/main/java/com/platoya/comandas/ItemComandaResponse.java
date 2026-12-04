package com.platoya.comandas;

import java.math.BigDecimal;

import com.platoya.catalogo.Destino;

public record ItemComandaResponse(Long id, Long productoId, String nombreProducto, BigDecimal precioUnitario,
        Destino destino, Integer cantidad, String observacion, EstadoItem estado) {
    public static ItemComandaResponse de(ItemComanda item) {
        return new ItemComandaResponse(item.getId(), item.getProducto().getId(), item.getNombreProducto(),
                item.getPrecioUnitario(), item.getDestino(), item.getCantidad(), item.getObservacion(),
                item.getEstado());
    }
}
