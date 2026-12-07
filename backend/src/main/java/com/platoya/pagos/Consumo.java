package com.platoya.pagos;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.platoya.comandas.EstadoItem;
import com.platoya.comandas.ItemComanda;

/** Cálculos del consumo de una cuenta (RN-24, RN-25), siempre con escala 2 para que el JSON muestre 0.00. */
final class Consumo {

    private static final BigDecimal CERO = BigDecimal.ZERO.setScale(2);
    private static final Set<EstadoItem> EN_CURSO = EnumSet.of(EstadoItem.PENDIENTE, EstadoItem.EN_PREPARACION,
            EstadoItem.LISTO);

    private Consumo() {
    }

    static BigDecimal subtotal(ItemComanda item) {
        if (item.getEstado() == EstadoItem.ANULADO) {
            return CERO;
        }
        return item.getPrecioUnitario().multiply(BigDecimal.valueOf(item.getCantidad()));
    }

    static BigDecimal total(List<ItemComanda> items) {
        return items.stream().map(Consumo::subtotal).reduce(CERO, BigDecimal::add);
    }

    static int pendientes(List<ItemComanda> items) {
        return (int) items.stream().filter(item -> EN_CURSO.contains(item.getEstado())).count();
    }

    static boolean tieneCobrables(List<ItemComanda> items) {
        return items.stream().anyMatch(item -> item.getEstado() != EstadoItem.ANULADO);
    }
}
