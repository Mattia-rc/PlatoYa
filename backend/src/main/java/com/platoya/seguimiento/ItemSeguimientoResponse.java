package com.platoya.seguimiento;

import java.time.OffsetDateTime;

import com.platoya.catalogo.Destino;
import com.platoya.comandas.EstadoItem;
import com.platoya.comandas.ItemComanda;

public record ItemSeguimientoResponse(Long id, Long cuentaId, Long comandaId, Integer numeroComanda,
        Integer mesaNumero, String nombreProducto, Integer cantidad, String observacion, EstadoItem estado,
        Destino destino, OffsetDateTime fechaEnvio, OffsetDateTime fechaPreparacion, OffsetDateTime fechaListo,
        OffsetDateTime fechaEntrega, OffsetDateTime fechaAnulacion, String anuladoPorNombre, String motivoAnulacion,
        boolean merma) {

    public static ItemSeguimientoResponse de(ItemComanda item) {
        return new ItemSeguimientoResponse(item.getId(), item.getComanda().getCuenta().getId(),
                item.getComanda().getId(), item.getComanda().getNumero(),
                item.getComanda().getCuenta().getMesa().getNumero(), item.getNombreProducto(), item.getCantidad(),
                item.getObservacion(), item.getEstado(), item.getDestino(), item.getComanda().getFechaEnvio(),
                item.getFechaPreparacion(), item.getFechaListo(), item.getFechaEntrega(), item.getFechaAnulacion(),
                item.getAnuladoPor() == null ? null : item.getAnuladoPor().getNombre(), item.getMotivoAnulacion(),
                item.isMerma());
    }
}
