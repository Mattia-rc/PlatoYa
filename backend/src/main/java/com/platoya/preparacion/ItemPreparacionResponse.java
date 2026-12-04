package com.platoya.preparacion;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.platoya.catalogo.Destino;
import com.platoya.comandas.EstadoItem;
import com.platoya.comandas.ItemComanda;

public record ItemPreparacionResponse(Long id, Long comandaId, Integer numeroComanda, Integer mesaNumero,
        String nombreProducto, BigDecimal precioUnitario, Integer cantidad, String observacion, EstadoItem estado,
        Destino destino, OffsetDateTime fechaEnvio, OffsetDateTime fechaPreparacion, OffsetDateTime fechaListo) {

    public static ItemPreparacionResponse de(ItemComanda item) {
        return new ItemPreparacionResponse(item.getId(), item.getComanda().getId(), item.getComanda().getNumero(),
                item.getComanda().getCuenta().getMesa().getNumero(), item.getNombreProducto(),
                item.getPrecioUnitario(), item.getCantidad(), item.getObservacion(), item.getEstado(),
                item.getDestino(), item.getComanda().getFechaEnvio(), item.getFechaPreparacion(), item.getFechaListo());
    }
}
