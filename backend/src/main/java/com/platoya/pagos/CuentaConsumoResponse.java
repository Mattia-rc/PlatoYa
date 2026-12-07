package com.platoya.pagos;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.platoya.comandas.ItemComanda;
import com.platoya.cuentas.Cuenta;
import com.platoya.cuentas.EstadoCuenta;

public record CuentaConsumoResponse(Long cuentaId, Long mesaId, Integer mesaNumero, EstadoCuenta estado,
        OffsetDateTime fechaApertura, OffsetDateTime fechaCuentaPedida, OffsetDateTime fechaCierre,
        List<LineaConsumoResponse> lineas, BigDecimal total, int itemsPendientes, PagoResumenResponse pago) {

    public static CuentaConsumoResponse de(Cuenta cuenta, List<ItemComanda> items, Pago pago) {
        return new CuentaConsumoResponse(cuenta.getId(), cuenta.getMesa().getId(), cuenta.getMesa().getNumero(),
                cuenta.getEstado(), cuenta.getFechaApertura(), cuenta.getFechaCuentaPedida(), cuenta.getFechaCierre(),
                items.stream().map(LineaConsumoResponse::de).toList(), Consumo.total(items),
                Consumo.pendientes(items), pago == null ? null : PagoResumenResponse.de(pago));
    }
}
