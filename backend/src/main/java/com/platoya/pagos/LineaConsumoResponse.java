package com.platoya.pagos;

import java.math.BigDecimal;

import com.platoya.comandas.EstadoItem;
import com.platoya.comandas.ItemComanda;

public record LineaConsumoResponse(Long itemId, Integer numeroComanda, String nombreProducto, Integer cantidad,
        String observacion, BigDecimal precioUnitario, BigDecimal subtotal, EstadoItem estado, boolean merma) {

    public static LineaConsumoResponse de(ItemComanda item) {
        return new LineaConsumoResponse(item.getId(), item.getComanda().getNumero(), item.getNombreProducto(),
                item.getCantidad(), item.getObservacion(), item.getPrecioUnitario(), Consumo.subtotal(item),
                item.getEstado(), item.isMerma());
    }
}
